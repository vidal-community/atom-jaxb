# QA contract: atom-jaxb

atom-jaxb is a library: it has no API and no screen of its own. Its
observable surface is the XML it writes from the beans (marshalling) and
the beans it reads from XML (unmarshalling). The `demo/` module serves both
over HTTP on localhost, and QA works through it: the base and the
candidate run their own copy of the demo server, each built against its
worktree's library.

## Values

```bash
BASE_URL=http://localhost:8092
CANDIDATE_URL=http://localhost:8091
DIFF_URL=
```

No differential tool: compare by hand (Differential).

## Start

From each worktree root, build then run, candidate first:

```bash
cd "$QA_CANDIDATE"
./mvnw -q -Pdemo -pl demo -am package -DskipTests --no-transfer-progress
./mvnw -q dependency:get -Dartifact=org.jacoco:org.jacoco.agent:0.8.15:jar:runtime --no-transfer-progress
JACOCO_AGENT="$HOME/.m2/repository/org/jacoco/org.jacoco.agent/0.8.15/org.jacoco.agent-0.8.15-runtime.jar"
nohup java "-javaagent:$JACOCO_AGENT=destfile=$QA_DIR/jacoco-candidate.exec,includes=fr.vidal.oss.*" \
  -jar demo/target/atom-jaxb-demo.jar 8091 > "$QA_DIR/candidate.log" 2>&1 &
echo "candidate $!" >> "$QA_DIR/pids"
cd "$QA_BASE"
./mvnw -q -Pdemo -pl demo -am package -DskipTests --no-transfer-progress
nohup java -jar demo/target/atom-jaxb-demo.jar 8092 > "$QA_DIR/base.log" 2>&1 &
echo "base $!" >> "$QA_DIR/pids"
```

Always `-am`: without it the demo links the `atom-jaxb` snapshot of
`~/.m2`, and both sides serve the same, stale, library. Never
`./mvnw install` from a QA worktree: it would overwrite that snapshot for
the user.

The candidate runs under the JaCoCo agent, for the diff coverage of the
QA's requests (Differential). Keep the `-javaagent` option quoted: zsh
expands the `*` of `includes`. The agent's version is the one the root
`pom.xml` pins for `jacoco-maven-plugin`, which reads the file.

Errors: a `JAXBException` gives 400 with the cause's message, any other
exception 500 with its `toString()` and the stack trace in the log. There
is no production setting to hide them: the library has no deployment.

## Ready

The log holds `atom-jaxb demo ready on http://localhost:<port>`, and
`curl -s -o /dev/null -w '%{http_code}' http://localhost:<port>/sample`
gives 200. The build takes a few seconds once Maven dependencies are downloaded.

## Stop and restart

Stop: `arreter` on the PID of `$QA_DIR/pids` (`environment.md` of the
skill); the `java` process has no children. JaCoCo writes
`jacoco-candidate.exec` when the candidate stops, and a restart appends to
it. Restart: the same `java` line, no rebuild unless the code changed. Stopping one side never stops the
other.

## Ports

```bash
for p in 8091 8092; do lsof -nP -iTCP:$p -sTCP:LISTEN >/dev/null && echo "taken: $p"; done
```

8090, the server's default port, is left to the user.

## Witness

No data: the code is the only input. `GET /sample` answers 200 on both
sides. Its body differs only when the PR changes marshalling or the sample
itself, which is then the first gap the differential triages.

## Calling the API

- `GET /sample`: a fixed feed, built in `DemoServer.sampleFeed()`.
- `POST /roundtrip`: unmarshals the body (a `feed` or an `entry` in the
  Atom namespace) and marshals the result back. A body is read by the
  library, never by the server: what came back is what was read, so a
  dropped element or attribute shows in the response.
- `POST /roundtrip-stax`: the same, read through `AtomJaxb.unmarshal`
  (the JDK's `XMLInputFactory` with `SUPPORT_DTD=false`): the same body on both
  endpoints of one instance compares the two ways of reading.
- `POST /roundtrip-woodstox`: reads and writes the body with
  `atom-woodstox`, no JAXB. The same body on `/roundtrip-stax` of the
  same instance compares the two libraries (`/roundtrip` expands the entities
  a DTD declares, these two ignore the DTD and answer 400 to a reference to
  one). Compare the text for attribute
  order, `<x/>` or the place of `xmlns`: `xmllint --c14n` hides them. Beans
  that reading never gives (unsorted extension attributes, a simple
  element without text) need code: `jshell` on `demo/target/atom-jaxb-demo.jar`.

  ```bash
  rt() { curl -s --data-binary @"$1" "${URL:-$CANDIDATE_URL}/roundtrip"; }
  ```

- Ids of a response:
  `xmllint --xpath '//*[local-name()="id"]/text()' -`.
- A sane request, after each hostile input:

  ```bash
  sain() { curl -s -o /dev/null -w 'sain %{http_code} %{time_total}s\n' --max-time 10 http://localhost:8091/sample; }
  ```

- Profiler: `jcmd $(lsof -nP -iTCP:8091 -sTCP:LISTEN -t) JFR.start settings=profile`,
  then `jfr print`. The JMH benchmarks (`benchmark/`, README) measure the
  library alone, without HTTP: prefer them for a marshalling or
  unmarshalling time.

## Read at step 1

`README.md`, and the tests of the classes the diff touches
(`atom-jaxb/src/test/java`).

## Differential

By hand, the same request on both ports, normalized:

```bash
diff <(curl -s "$BASE_URL/sample" | xmllint --c14n - | xmllint --format -) \
     <(curl -s "$CANDIDATE_URL/sample" | xmllint --c14n - | xmllint --format -)
```

Same with `--data-binary @<file>` on `/roundtrip`. The interesting inputs
for a roundtrip are the XML strings of the library's tests
(`atom-jaxb/src/test/java`, e.g. `ExtensionElementReadingTest`) and
those the PR's tests add.

Unit test coverage: `./mvnw -q -pl atom-jaxb test jacoco:report` in a QA
worktree, then `atom-jaxb/target/site/jacoco/`.

Server-side coverage, what the QA's requests executed: stop the candidate
(JaCoCo writes the file on exit), then, in the candidate worktree, for each
module the diff touches (`atom-jaxb`, or a new library module):

```bash
./mvnw -q -pl <module> jacoco:report -Djacoco.dataFile="$QA_DIR/jacoco-candidate.exec" --no-transfer-progress
xmllint --xpath "//sourcefile[@name='<Class>.java']/line[@ci='0' and @mi>0]/@nr" <module>/target/site/jacoco/jacoco.xml
```

The report reads the classes of `<module>/target/classes`: run it before
anything rebuilds them: JaCoCo ignores a class whose bytecode changed. The second command lists the
lines never executed; cross them with the unit test coverage above.

## Guardrails

- The demo server binds to the loopback interface only. Never change that
  to reach it from elsewhere: QA sends it hostile XML (entities, deep
  nesting, huge bodies).
- No `./mvnw install` or `deploy` from a QA worktree.

## Before each commit

`./mvnw -q -Pdemo verify --no-transfer-progress`. Commit messages follow
`AGENTS.md` ("Commits").

## Teardown

Nothing beyond the skill's: stop the PIDs of `$QA_DIR/pids`. Builds live in
the worktrees' `target/`.

## Notes

None yet. Add one file per note in this folder, saying what triggers it and
who reads it.

## Pitfalls

- A base older than the `demo/` module cannot start: copy `demo/` and the
  `demo` profile of the root `pom.xml` from the candidate into the base
  worktree, list `pom.xml` in `$QA_DIR/patched`, and say so in the report.
- A base older than `/roundtrip-woodstox` answers it with `/roundtrip`,
  without an error: the server matches paths by prefix. The XML declaration
  tells them apart: atom-woodstox writes `version='1.0'`, JAXB
  `version="1.0"`.
- A PR that changes a builder `DemoServer` uses breaks the demo's build on
  one side: fix it in the QA worktree only, listed in `$QA_DIR/patched`.
- A roundtrip is not the identity: the namespace declarations in scope
  of an unmarshalled extension element are written back on it, so
  `xmlns:f` moves from `<feed>` to each element. Present on both sides,
  it is no gap. Before #206 they also gained
  `xmlns:null="http://www.w3.org/2000/xmlns/" null:xmlns="http://www.w3.org/2005/Atom"`:
  a base older than its fix shows it, which is no gap of the candidate.
- `/roundtrip` writes a simple extension element as a `JAXBElement`
  (no attribute, prefixed non-Atom namespace) only under a prefixed Atom
  root (`<atom:feed xmlns:atom="http://www.w3.org/2005/Atom">`): under a
  default Atom root, read elements carry the default namespace
  declaration as an attribute and are written as DOM (PR #210).

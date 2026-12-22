# atom-jaxb

Atom 1.0 beans and builders (`atom-model/`, Java 8), read and written
by JAXB (`atom-jaxb/`, Java 11) or by Woodstox (`atom-woodstox/`, Java 8),
round-trip fixtures both pass (`atom-tests/`, never released), a JMH
benchmark (`benchmark/`) and a local HTTP server over the library, for
demos and QA only (`demo/`, built with the `demo` Maven profile, never
released).

## Build and test

`./mvnw verify` builds and tests the library and the benchmark, as CI does.
`./mvnw -Pdemo verify` adds the demo module.
To skip the tests, use `-DskipTests`: `-Dmaven.test.skip=true` does not
build the `tests` jar of `atom-model`, which the other modules need.

## Release

`./mvnw -Pdemo release:prepare`, then `./mvnw release:perform`. Without
`-Pdemo`, `release:prepare` leaves `demo/pom.xml` on the old parent
version and the demo no longer builds against the worktree.

## Commits

Subjects in English, imperative, no trailing period, no conventional-commit
or ticket prefix, as in `git log`.

## Demo

How the `pr-demo` skill runs atom-jaxb for a PR. The library has no app of
its own: `demo/` serves it over HTTP, so a demo is an API capture.

- Start, from the worktree root: `./mvnw -q -Pdemo -pl demo -am package -DskipTests --no-transfer-progress`,
  then `java -jar demo/target/atom-jaxb-demo.jar 8091`. `-am` matters:
  without it, the demo links the `atom-jaxb` snapshot of `~/.m2`, not the
  worktree's code.
- URL: `http://localhost:8091`, bound to localhost only. The port is the
  only argument (default 8090).
  - `GET /sample` marshals a fixed feed (simple and structured extension
    elements, namespaces, an attribute).
  - `POST /roundtrip` unmarshals the request body (a feed or an entry) and
    marshals it back: the way to show a change in reading as well as in
    writing.
  - `POST /roundtrip-stax` does the same, reading through
    `AtomJaxb.unmarshal` (an `XMLStreamReader` without DTD support).
  - `POST /roundtrip-woodstox` reads and writes with `atom-woodstox`: the
    way to show a change in that module. Beans that reading never gives
    (unsorted extension attributes) still need code.
  - An unreadable body gives 400 with the parser's message, a wrong method 405.
- Data: none. A feed the PR is about goes in a file under the capture
  directory, sent with `curl --data-binary @feed.xml`.
- `--compare`: the base worktree builds the same way and runs on port 8092.
  No comparison tool: request both ports and compare with
  `diff <(curl -s … | xmllint --format -) <(curl -s … | xmllint --format -)`.
  A base older than the demo module has no `demo/`: say so and show the
  PR side only.
- Ready: the log line `atom-jaxb demo ready on http://localhost:<port>`, or
  `GET /sample` answers 200. A build error in the log means stop.
- Stop: kill the `java` process you started (find it with
  `lsof -nP -iTCP:<port> -sTCP:LISTEN`, check its cwd is your worktree).
- A change to the library's output that `/sample` does not exercise (a new
  element, an option of the builder): the scenario says so, and the PR must
  extend `DemoServer.sampleFeed()` first.

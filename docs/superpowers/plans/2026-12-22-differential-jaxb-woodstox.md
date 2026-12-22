# Differential tests atom-jaxb / atom-woodstox Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A non-published module that generates random Atom documents and fails when atom-jaxb and atom-woodstox read or write them differently, with every divergence found fixed in atom-woodstox.

**Architecture:** A seeded generator builds a tree of XML nodes and renders it. A harness reads each document with `AtomJaxb.unmarshal` and `AtomWoodstox.read`, compares the beans deeply, then writes the JAXB-read bean with both writers and compares what `AtomJaxb.unmarshal` reads back from the two documents, deeply (`Feed.equals` and `Entry.equals` only compare the id). On a divergence a greedy shrinker removes nodes while it persists.

**Tech Stack:** Java 11, JUnit 4.13.2, AssertJ 3.27.7, atom-tests (`XmlAssert`, fixtures), Woodstox 7.3.0, Glassfish jaxb-runtime. No new dependency.

**Spec:** `docs/superpowers/specs/2026-12-22-differential-jaxb-woodstox-design.md`

## Global Constraints

- Module `atom-differential`, artifactId `atom-differential`, `<java.version>11</java.version>`, listed in the root `<modules>` after `atom-woodstox` and before `benchmark`.
- Never published: `maven-deploy-plugin` `<skip>true</skip>` in its pom (as `benchmark/pom.xml`) and `<excludeArtifact>atom-differential</excludeArtifact>` in the root pom's `excludeArtifacts`.
- Package `fr.vidal.oss.atom.differential`, everything under `src/test/java` (the module ships no main code).
- No new dependency: no jqwik (its authors forbid use by AI agents), no junit-quickcheck.
- JAXB side reads with `XMLInputFactory.newDefaultFactory()` + `SUPPORT_DTD=false` + `AtomJaxb.unmarshal(AtomJaxb.newContext(), reader)`; writes with `Marshaller` `JAXB_FORMATTED_OUTPUT=true`, `JAXB_ENCODING="UTF-8"`.
- Woodstox side reads with `new WstxInputFactory()` + `SUPPORT_DTD=false` + `AtomWoodstox.read`; writes with `AtomWoodstox.write(bean, new WstxOutputFactory().createXMLStreamWriter(out))`.
- Comparison: beans are compared deeply (recursively, collections by content), never with `equals`, which is partial in `Feed` and `Entry`, and `atom-model` is not changed. Read property (same input, two readers): strict, prefixes, xmlns pseudo-attributes and attribute order included. Write property (both outputs read back by `AtomJaxb.unmarshal`): ignores `Namespace.prefix`, the order of attribute collections and `Attribute` entries in namespace `http://www.w3.org/2000/xmlns/`, nothing else. Both reads throwing is agreement. `XmlAssert` stays for the strict fixtures only.
- Default time zone `Europe/Paris` during every comparison, restored after (as `RoundtripContract`).
- System properties: `differential.seed` (long, default `20261222L`), `differential.tries` (int).
- atom-jaxb is the reference: divergences are fixed in `atom-woodstox`, never in `atom-jaxb` or `atom-model` behaviour seen by JAXB.
- Each fixed divergence becomes a fixture pair `<name>.xml` / `<name>.expected.xml` in `atom-tests/src/main/resources/fr/vidal/oss/atom/tests/fixtures/`, with `.expected.xml` captured from the JAXB StAX path output (what `StaxRoundtripTest` writes), and the name added to `RoundtripContract.fixtures()`.
- Commits: English imperative subject, no prefix, body explaining why, footer `Closes #223` then `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. The work lands on the branch of PR #223 (`woodstox-ou-jackson`), where another agent also pushes: before each push run `git pull --rebase origin woodstox-ou-jackson`, then push. Never force-push.

## Review Focus

- Both sides throw: counts as agreement, whatever the exception types; one side throws and not the other is a divergence, with the exception in the report.
- Woodstox write throws `XMLStreamException` for a prefix bound to two URIs on one start tag while JAXB writes: intentional, not a divergence (spec non-goal).
- Collection equality: a bean's `equals` may compare collections of different concrete types (`List` vs `Set`); a harness false positive here must be fixed in the comparison or the reader, not hidden.
- Determinism: the same seed gives the same documents on every JDK and run (no `HashMap` iteration in rendering, no `System.nanoTime`).
- Shrinking must keep the document well-formed (removing an element removes its subtree; namespace declarations stay where used).

---

### Task 1: Module and document generator

**Files:**
- Create: `atom-differential/pom.xml`
- Create: `atom-differential/src/test/java/fr/vidal/oss/atom/differential/XmlNode.java`
- Create: `atom-differential/src/test/java/fr/vidal/oss/atom/differential/AtomDocumentGenerator.java`
- Create: `atom-differential/src/test/java/fr/vidal/oss/atom/differential/AtomDocumentGeneratorTest.java`
- Modify: `pom.xml` (module, `excludeArtifacts`)

**Interfaces:**
- Produces: `XmlNode` — immutable tree: element (namespace URI or null, prefix or null, local name, ordered attributes, ordered namespace declarations, children), text, CDATA, comment, processing instruction. `String render()` gives the document; `List<XmlNode> withoutOneNode()` gives every tree obtained by removing exactly one removable node (a child node with its subtree, or an attribute; namespace declarations stay so the tree stays well-formed), used by Task 2.
- Produces: `AtomDocumentGenerator(long seed)`, `XmlNode next()`.

- [ ] **Step 1: Write the failing tests** in `AtomDocumentGeneratorTest`:
  - `same_seed_same_documents`: two generators with seed 42, the first 200 `next().render()` are equal.
  - `documents_are_well_formed`: 1000 documents from seed `20261222L` each parse to `END_DOCUMENT` with the JDK `XMLInputFactory.newDefaultFactory()` (namespace aware, `SUPPORT_DTD=false`).
  - `covers_the_spec_shapes`: over 1000 documents from seed `20261222L`, each of these appears in at least one rendered document: root `<feed`, root `<entry`, a `link` without `href`, an unknown `rel`, an `author` without `name`, a `category` without `term`, a `content` holding a child element and text after it, an unparsable `updated`, a date with an offset other than `Z`, an extension element 3 levels deep, an unqualified attribute on `entry`, an element without namespace, a non-Atom default namespace declared on an extension element, a `CDATA` section, a comment, a processing instruction, a character outside the BMP. Assert by a predicate per shape over the `XmlNode` tree, not by string search.
  - `withoutOneNode_removes_one_node`: on a small hand-built tree of 3 elements and 1 attribute, `withoutOneNode()` returns 4 trees, each still renders well-formed.
- [ ] **Step 2: Run** `./mvnw -q -pl atom-differential -am test -Dtest=AtomDocumentGeneratorTest -Dsurefire.failIfNoSpecifiedTests=false` — expected: compilation failure.
- [ ] **Step 3: Implement** the pom (parent `atom-jaxb-parent`, test dependencies `atom-jaxb`, `atom-woodstox`, `atom-tests`, `junit` 4.13.2, `assertj-core` 3.27.7, `jaxb-runtime`; deploy skip), `XmlNode`, and `AtomDocumentGenerator` covering every shape of the spec's "Ce que le générateur couvre". Render namespace declarations and attributes in insertion order; escape text and attribute values (`&`, `<`, `>`, `"`); never emit `]]>` inside CDATA nor `--` inside a comment. Atom namespace `http://www.w3.org/2005/Atom`, sometimes as default namespace, sometimes prefixed.
- [ ] **Step 4: Run** the same command — expected: 4 tests pass. Then `./mvnw -q verify` passes.
- [ ] **Step 5: Commit** `Generate random Atom documents for differential tests` and push.

### Task 2: Differential harness and shrinker

**Files:**
- Create: `atom-differential/src/test/java/fr/vidal/oss/atom/differential/Implementations.java`
- Create: `atom-differential/src/test/java/fr/vidal/oss/atom/differential/Divergence.java`
- Create: `atom-differential/src/test/java/fr/vidal/oss/atom/differential/Shrinker.java`
- Create: `atom-differential/src/test/java/fr/vidal/oss/atom/differential/DifferentialTest.java`
- Create: `atom-differential/src/test/java/fr/vidal/oss/atom/differential/HarnessTest.java`

**Interfaces:**
- Consumes: `XmlNode.render()`, `XmlNode.withoutOneNode()`, `AtomDocumentGenerator`.
- Produces: `static Optional<String> Divergence.of(String xml)` — empty when both properties of the spec hold, otherwise a report: which property, both results (bean `toString()` or the two written XML documents, or exception class and message).
- Produces: `static XmlNode Shrinker.shrink(XmlNode failing, Predicate<XmlNode> stillFails)` — greedy: repeatedly takes the first tree of `withoutOneNode()` that still fails, until none does.
- Produces: `DifferentialTest.generated_documents_agree` — for `tries` documents from `seed`, on the first divergence, shrinks and fails with: seed, try index, shrunk XML, its `Divergence.of` report. In this task it starts with `Assume.assumeTrue(System.getProperty("differential.tries") != null)`, so the default build skips it.

- [ ] **Step 1: Write the failing tests** in `HarnessTest`:
  - `fixtures_do_not_diverge`: for every name of `RoundtripContract.fixtures()`, `Divergence.of(<name>.xml content)` is empty (read the resources the way `RoundtripContract` does).
  - `truncated_xml_is_agreement`: `Divergence.of("<feed xmlns=\"http://www.w3.org/2005/Atom\"><title>t</title>")` is empty (both throw).
  - `shrinker_finds_minimal_tree`: a tree of 10 nested and sibling elements where the predicate is "contains an element named `x`" shrinks to the root holding only `x` (or `x` alone if root is `x`).
- [ ] **Step 2: Run** `./mvnw -q -pl atom-differential -am test -Dtest=HarnessTest -Dsurefire.failIfNoSpecifiedTests=false` — expected: compilation failure.
- [ ] **Step 3: Implement** `Implementations` (the four read/write calls of Global Constraints), `Divergence`, `Shrinker`, `DifferentialTest` (time zone set to `Europe/Paris` and restored). A write-side `XMLStreamException` from Woodstox whose message names a prefix conflict, with JAXB writing fine, is agreement (spec non-goal).
- [ ] **Step 4: Run** the same command — expected: 3 tests pass; `./mvnw -q verify` passes with `DifferentialTest` skipped.
- [ ] **Step 5: Run discovery** `./mvnw -q -pl atom-differential -am test -Dtest=DifferentialTest -Dsurefire.failIfNoSpecifiedTests=false -Ddifferential.tries=1000` for seeds `20261222`, `1`, `2`, `3`, `4`. Write every distinct shrunk divergence (shrunk XML + report) to the report file, one section each. Do not fix them in this task.
- [ ] **Step 6: Commit** `Compare atom-jaxb and atom-woodstox on generated documents` and push.

### Task 3: Fix each divergence (one dispatch per divergence)

**Files:**
- Modify: `atom-woodstox/src/main/java/fr/vidal/oss/jaxb/atom/core/AtomReader.java` or `AtomWriter.java`
- Create: `atom-tests/src/main/resources/fr/vidal/oss/atom/tests/fixtures/<name>.xml`, `<name>.expected.xml`
- Modify: `atom-tests/src/main/java/fr/vidal/oss/atom/tests/RoundtripContract.java` (`fixtures()`)

**Interfaces:**
- Consumes: the shrunk divergence from Task 2's report (or a later discovery run).

- [ ] **Step 1:** Put the shrunk document (made readable, same behaviour) in `<name>.xml`; capture `<name>.expected.xml` from what `StaxRoundtripTest` writes for it; add `<name>` to `fixtures()`.
- [ ] **Step 2: Run** `./mvnw -q -pl atom-woodstox -am test -Dtest=WoodstoxRoundtripTest -Dsurefire.failIfNoSpecifiedTests=false` — expected: FAIL on `<name>`; `JaxbRoundtripTest` and `StaxRoundtripTest` pass on it. If the bean comparison is what diverges and the written XML does not, add a `ReadingTest` case asserting the field JAXB gives instead.
- [ ] **Step 3: Fix** `atom-woodstox` to do what JAXB does. If JAXB's behaviour is clearly a bug (internal exception, lost data), stop and report instead of copying it.
- [ ] **Step 4: Run** `./mvnw -q verify` — expected: pass; then rerun the Task 2 discovery command for the seed that found it: this divergence is gone.
- [ ] **Step 5: Commit** `Read|Write <what> on Woodstox as JAXB does` with a body naming the input and both behaviours, and push.

### Task 4: Turn the differential test on

**Files:**
- Modify: `atom-differential/src/test/java/fr/vidal/oss/atom/differential/DifferentialTest.java`
- Modify: `README.md`

- [ ] **Step 1:** Remove the `Assume`; `tries` defaults to 1000, `seed` to `20261222L`.
- [ ] **Step 2: Run** `./mvnw -q verify` — expected: pass. Measure `DifferentialTest` duration from the surefire report: under 30 s, else lower the default tries and say so in the commit.
- [ ] **Step 3: Run** discovery with 5 other seeds (`5`..`9`) at 1000 tries: no divergence. Any found goes back through Task 3 first.
- [ ] **Step 4:** README: a short "Differential tests" paragraph under the atom-woodstox section: what it compares, how to explore (`-Ddifferential.seed`, `-Ddifferential.tries`), that atom-jaxb is the reference.
- [ ] **Step 5: Commit** `Run the differential test in every build` and push.

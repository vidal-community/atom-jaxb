# atom-woodstox Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A Java 8 module `atom-woodstox` that reads and writes Atom feeds and entries on Woodstox, with the public API of `atom-jaxb`, proven equivalent by a shared test module and compared by JMH benchmarks.

**Architecture:** `atom-tests` holds XML fixtures whose expected output is captured from `atom-jaxb`, and an abstract JUnit 4 contract ("read this XML, write it back") that each implementation extends. `atom-woodstox` copies the `atom-jaxb` model without JAXB and adds one entry point, `AtomWoodstox`, with a hand-written Stax2 reader and writer. `benchmark/` gains Woodstox benchmarks next to the JAXB ones.

**Tech Stack:** Java 8 (`--release 8`) for the new modules, Maven, `com.fasterxml.woodstox:woodstox-core:7.3.0`, JUnit 4.13.2, AssertJ 3.27.7, `org.xmlunit:xmlunit-core:2.10.0`, JMH 1.37.

**Spec:** `docs/superpowers/specs/2026-12-21-atom-woodstox-design.md`

## Global Constraints

- `atom-tests` and `atom-woodstox` set `<java.version>8</java.version>`; no Java 9+ API (`Map.of`, `List.of`, `String.isBlank`, `Optional.isEmpty`...).
- `atom-woodstox` runtime dependencies: `woodstox-core` (and its `stax2-api`) only.
- `atom-woodstox` package: `fr.vidal.oss.atom.core`; artifactId `atom-woodstox`; in the parent `<modules>`, published like `atom-jaxb`.
- `atom-tests` is never published: `maven-deploy-plugin` `<skip>true</skip>` as in `benchmark/pom.xml`, and the same for `central-publishing-maven-plugin` if it does not honour the deploy skip.
- `atom-jaxb` main code does not change.
- "Same output" = XML equivalent: qualified names, prefixes, values, attributes and element order count; indentation, XML declaration (`standalone`), attribute order and where namespaces are declared do not.
- Dates written in UTC as `yyyy-MM-dd'T'HH:mm:ss'Z'`, read with `OffsetDateTime.parse`.
- Writing order. Feed: title, subtitle, link*, id, author, contributor*, updated, extensions, entry*. Entry: title, link*, category*, author, contributor*, id, published, updated, summary, content, extensions; `additionalAttributes` on the `entry` element.
- An attribute whose namespace has no prefix is written `null:<name>` with `xmlns:null="<uri>"`, as JAXB does.
- Commits: subject in English, imperative, no prefix (see `AGENTS.md`). The branch has draft PR #223: every commit carries `Closes #223` before its `Co-Authored-By` trailer, and is pushed right after it is made.

## Review Focus

1. Default time zone not UTC: dates still write in UTC. The contract sets `TimeZone.setDefault(Europe/Paris)` before each test and restores it after (Task 1).
2. Malformed or truncated XML: reading throws and never returns a partial `Feed` (contract test `fails_on_truncated_xml`, Task 1).
3. Characters to escape and non-ASCII text (`&`, `<`, `quadriséc`) in titles, `href` and extension values round-trip unchanged (fixture `escaping`, Task 1).
4. A feed missing mandatory elements (no `title`, no `id`) is read leniently and written back without them, as JAXB does: the builders' `checkState` must not fire on reading (fixture `missing-mandatory`, Task 1).
5. A link `rel` outside `LinkRel` (`rel="edit"`) is read and written back as JAXB does (fixture `unknown-rel`, Task 1).

---

### Task 1: Shared test module and the JAXB runners

**Files:**
- Modify: `pom.xml` (add `<module>atom-tests</module>` before `atom-jaxb`; `xmlunit-core` 2.10.0 in `dependencyManagement`)
- Create: `atom-tests/pom.xml`
- Create: `atom-tests/src/main/java/fr/vidal/oss/atom/tests/XmlAssert.java`
- Create: `atom-tests/src/main/java/fr/vidal/oss/atom/tests/RoundtripContract.java`
- Create: `atom-tests/src/main/resources/fr/vidal/oss/atom/tests/fixtures/<name>.xml` and `<name>.expected.xml`
- Modify: `atom-jaxb/pom.xml` (test dependency on `atom-tests`)
- Create: `atom-jaxb/src/test/java/fr/vidal/oss/jaxb/atom/JaxbRoundtripTest.java`
- Create: `atom-jaxb/src/test/java/fr/vidal/oss/jaxb/atom/StaxRoundtripTest.java`

The contract lives in `src/main`, so `atom-tests` is an ordinary jar; JUnit 4, AssertJ and XMLUnit are its compile dependencies.

**Interfaces:**
- Produces: `XmlAssert.assertXmlEquivalent(String expected, String actual)`: XMLUnit `DiffBuilder.compare(expected).withTest(actual).ignoreWhitespace().checkForIdentical()` with `DifferenceEvaluators.chain(DifferenceEvaluators.Default, DifferenceEvaluators.downgradeDifferencesToEqual(XML_STANDALONE, XML_ENCODING))`; on differences it throws `AssertionError` with the diff and the full actual output.
- Produces: `public abstract class RoundtripContract`, `@RunWith(Parameterized.class)`, `@Parameter public String fixture`, `@Parameters(name = "{0}") public static List<String> fixtures()`, and `protected abstract String roundtrip(String xml) throws Exception`: read `xml` as a feed or an entry, write it back, return the document.

Fixtures, one name each. Each `<name>.xml` is the input copied from the current test, and each `<name>.expected.xml` is what `atom-jaxb` writes back:

| name | input taken from |
|---|---|
| `standard-feed` | `UnmarshallingTest.unmarshall_standard_atom_feed` |
| `vendor-elements` | `UnmarshallingTest.unmarshall_feed_with_vendor_specific_element` |
| `extended-elements` | `UnmarshallingTest.unmarshall_feed_with_extended_elements` |
| `entry-attributes` | `UnmarshallingTest.unmarshalls_custom_entry_attributes` |
| `entry-root` | `UnmarshallingTest.can_unmarshall_an_entry` |
| `extension-elements` | `ExtensionElementReadingTest.XML` |
| `default-namespace-out-of-scope` | `ExtensionElementReadingTest.writes_back_a_read_default_namespace_that_is_not_in_scope` |
| `prefixed-atom-root` | `ExtensionElementReadingTest.keeps_a_non_atom_default_namespace_under_a_prefixed_atom_root` |
| `edge-cases` | `StreamReadingTest.EDGE_CASES` |
| `prefixed` | `StreamReadingTest.PREFIXED` |
| `entry-with-extension` | `StreamReadingTest.ENTRY` |
| `every-mapped-child` | `StreamReadingTest.EVERY_MAPPED_CHILD` |
| `empty-nested-1` … `empty-nested-7` | the 7 bodies of `StreamReadingTest.drops_an_extension_holding_an_empty_nested_element_as_jaxb_does` |
| `dates` | one feed, one entry per `DateEdgeCasesTest` input date (offsets `-05:00`, `+05:30`, `+05:45`, midnight, end of day, leap day) |
| `escaping` | new: title `A &amp; B &lt;c&gt;`, link `href="/p?q=a&amp;page=1"`, summary `SINTROM 4 mg cp quadriséc`, an extension `<x:v>&lt;raw&gt; &amp;</x:v>` |
| `missing-mandatory` | new: `<feed xmlns="http://www.w3.org/2005/Atom"><entry><title>t</title></entry></feed>` |
| `unknown-rel` | new: a feed with `<link href="/e" rel="edit"/>` |

- [ ] **Step 1: Create `atom-tests` with `XmlAssert`, `RoundtripContract` and the inputs `<name>.xml`.** Besides one test per fixture (`roundtrips_<fixture>` through the parameter name), the contract has two `@Test`s that are not parameterized by fixture content:

```java
@Test
public void fails_on_truncated_xml() {
    assertThatThrownBy(() -> roundtrip("<feed xmlns=\"http://www.w3.org/2005/Atom\"><title>t</title>"))
        .isInstanceOf(Exception.class);
}

@Before public void parisTimeZone() { previous = TimeZone.getDefault(); TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris")); }
@After public void restoreTimeZone() { TimeZone.setDefault(previous); }
```

`fails_on_truncated_xml` runs once per fixture parameter; that is acceptable. A missing `<name>.expected.xml` fails with the actual output in the message.

- [ ] **Step 2: Write the two runners in `atom-jaxb`.** `JaxbRoundtripTest extends RoundtripContract` reads with `AtomJaxb.newContext().createUnmarshaller().unmarshal(new InputSource(new StringReader(xml)))`. `StaxRoundtripTest` reads with `AtomJaxb.unmarshal(context, factory.createXMLStreamReader(...))`, where `factory` is `XMLInputFactory.newDefaultFactory()` with `SUPPORT_DTD` false. Both write with a `Marshaller` with `JAXB_FORMATTED_OUTPUT` true and `JAXB_ENCODING` UTF-8.

- [ ] **Step 3: Run them and watch them fail on the missing expected files**

Run: `./mvnw -q -pl atom-tests,atom-jaxb -am verify --no-transfer-progress`
Expected: FAIL, one failure per fixture, each with JAXB's output in its message.

- [ ] **Step 4: Save each output as `<name>.expected.xml`.** Before saving, read each output and compare it with the assertions of the test it comes from. A fixture where `JaxbRoundtripTest` and `StaxRoundtripTest` disagree is a bug in `atom-jaxb`: stop and report it rather than picking one.

- [ ] **Step 5: Run again**

Run: `./mvnw -q -pl atom-tests,atom-jaxb -am verify --no-transfer-progress`
Expected: PASS, all existing `atom-jaxb` tests included.

- [ ] **Step 6: Commit** — `Share Atom round-trip fixtures between implementations`, then push.

### Task 2: atom-woodstox model

**Files:**
- Modify: `pom.xml` (add `<module>atom-woodstox</module>` after `atom-jaxb`; `woodstox-core` 7.3.0 in `dependencyManagement`)
- Create: `atom-woodstox/pom.xml`
- Create in `atom-woodstox/src/main/java/fr/vidal/oss/atom/core/`: `Feed`, `Entry`, `Link`, `LinkRel`, `Author`, `Contributor`, `Category`, `Summary`, `Contents`, `ContentType`, `Namespace`, `Attribute`, `ExtensionElement`, `ExtensionElements`, `SimpleElement`, `StructuredElement`, `DateAdapter`, `Preconditions`, `AtomExtensionException`
- Create: `atom-woodstox/src/test/java/fr/vidal/oss/atom/core/ModelTest.java`

**Interfaces:**
- Produces: the same public classes, builders, getters, `equals`, `hashCode` and `toString` as `atom-jaxb/src/main/java/fr/vidal/oss/jaxb/atom/core`, with these differences:
  - no JAXB annotation, no `ObjectFactory`, no `package-info` adapters, no `AtomJaxb`, `ExtensionElementAdapter` or `ExtensionElementDomHandler`;
  - `ExtensionElement` has no `toJAXBElement()`, and its constructor is package-private (subclasses outside the library are not supported);
  - `DateAdapter` is `final` with `public static String format(Date)` and `public static Date parse(String)`;
  - package-private `Feed.Builder.buildUnchecked()` and `Entry.Builder.buildUnchecked()` build without `checkState` (used by the reader);
  - `Entry.Builder.addAttribute(Attribute)` stays public; `Entry.getAdditionalAttributes()` returns `Map<QName, String>` (`javax.xml.namespace.QName`).

- [ ] **Step 1: Write `ModelTest`.** Port `ExtensionElementTest` from `atom-jaxb/src/test/java/fr/vidal/oss/jaxb/atom/core/ExtensionElementTest.java` with imports switched to `fr.vidal.oss.atom.core`, and add:

```java
@Test public void refuses_a_feed_without_title() {
    assertThatThrownBy(() -> Feed.builder().withId("i").withUpdateDate(new Date(0)).addLink(Link.builder("/").build()).build())
        .isInstanceOf(IllegalStateException.class).hasMessage("title is mandatory");
}
@Test public void builds_a_read_feed_without_title() {
    assertThat(Feed.builder().buildUnchecked().getTitle()).isNull();
}
@Test public void formats_dates_in_utc() {
    TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris"));
    assertThat(DateAdapter.format(new Date(510278400000L))).isEqualTo("1986-03-04T00:00:00Z");
    assertThat(DateAdapter.parse("2023-10-15T09:30:00-05:00")).isEqualTo(Date.from(Instant.parse("2023-10-15T14:30:00Z")));
}
```

- [ ] **Step 2: Run it to make sure it fails** — `./mvnw -q -pl atom-woodstox -am test --no-transfer-progress`, FAIL (no classes).
- [ ] **Step 3: Copy the model** from `atom-jaxb` applying the differences above; replace any Java 9+ call.
- [ ] **Step 4: Run it** — same command, PASS.
- [ ] **Step 5: Commit** — `Add the Atom model of atom-woodstox`, then push.

### Task 3: Writer

**Files:**
- Create: `atom-woodstox/src/main/java/fr/vidal/oss/atom/core/AtomWoodstox.java`
- Create: `atom-woodstox/src/main/java/fr/vidal/oss/atom/core/AtomWriter.java` (package-private)
- Create: `atom-woodstox/src/test/java/fr/vidal/oss/atom/core/WritingTest.java`
- Modify: `atom-woodstox/pom.xml` (test dependency on `atom-tests`)

**Interfaces:**
- Consumes: the Task 2 model; `XmlAssert.assertXmlEquivalent` (Task 1).
- Produces: `public static void write(Object feedOrEntry, XMLStreamWriter writer) throws XMLStreamException` in `AtomWoodstox`: writes a whole document (`writeStartDocument("UTF-8", "1.0")` … `writeEndDocument()`, then `flush()`), with `http://www.w3.org/2005/Atom` as the default namespace on the root. It expects a non-repairing writer and declares namespaces itself, checking `getNamespaceContext()` before each declaration. Anything other than a `Feed` or an `Entry` gives `IllegalArgumentException`.

Extension elements follow `ExtensionElementAdapter` (`atom-jaxb`): an element with a prefixed namespace uses that prefix, one with an unprefixed namespace becomes the default namespace, one without a namespace inside the Atom default gets `xmlns=""`. `xmlns`-namespace attributes are namespace declarations (an attribute named `xmlns` with no prefix is the default one). A `null` child of a structured element is skipped.

- [ ] **Step 1: Write `WritingTest`.** Port every test of `MarshallingTest` and `ExtensionElementWritingTest` except `writes_extension_element_subclass_of_the_caller_through_its_jaxb_element`. Write through `AtomWoodstox.write` to a `WstxOutputFactory` writer on a `StringWriter`, and replace `isXmlEqualTo` / `isEqualTo` on output with `assertXmlEquivalent`, keeping the expected XML unchanged. Add:

```java
@Test public void refuses_anything_but_a_feed_or_an_entry() {
    assertThatThrownBy(() -> AtomWoodstox.write("feed", writer)).isInstanceOf(IllegalArgumentException.class);
}
```

- [ ] **Step 2: Run it to make sure it fails** — `./mvnw -q -pl atom-woodstox -am test --no-transfer-progress`, FAIL.
- [ ] **Step 3: Implement `AtomWriter` and `AtomWoodstox.write`.** Dates go through `DateAdapter.format`; elements are written in the orders of Global Constraints, and null fields and empty collections are skipped.
- [ ] **Step 4: Run it** — same command, PASS.
- [ ] **Step 5: Commit** — `Write Atom feeds and entries on Woodstox`, then push.

### Task 4: Reader and the shared contract

**Files:**
- Modify: `atom-woodstox/src/main/java/fr/vidal/oss/atom/core/AtomWoodstox.java`
- Create: `atom-woodstox/src/main/java/fr/vidal/oss/atom/core/AtomReader.java` (package-private)
- Create: `atom-woodstox/src/test/java/fr/vidal/oss/atom/core/ReadingTest.java`
- Create: `atom-woodstox/src/test/java/fr/vidal/oss/atom/core/WoodstoxRoundtripTest.java`

**Interfaces:**
- Consumes: `AtomWoodstox.write` (Task 3); `RoundtripContract` (Task 1); `Feed.Builder.buildUnchecked()` and `Entry.Builder.buildUnchecked()` (Task 2).
- Produces: `public static Object read(XMLStreamReader reader) throws XMLStreamException` in `AtomWoodstox`: the `Feed` or `Entry` at the start of the document or at the current `START_ELEMENT`, under the same contract as `AtomJaxb.unmarshal` (the caller configures its factory). Another root element gives `XMLStreamException`. Stateless and safe from concurrent threads.

The rules for extension elements are those of `ExtensionElementStreamReader` (`atom-jaxb`), ported as they are: mapped Atom children are read into fields, every other child of `feed` or `entry` is an extension, a top-level extension carries every namespace in scope as an `xmlns` attribute and a nested one only those it declares anew, attributes come sorted by qualified name, an empty element without attributes is dropped along with its outermost extension, and so is any element without a namespace. Children of `author`/`contributor` other than `name`/`email` are ignored. Atom fields are lenient: what is missing stays `null`.

- [ ] **Step 1: Write `ReadingTest` and `WoodstoxRoundtripTest`.** `ReadingTest` ports the bean assertions of `UnmarshallingTest`, `ExtensionElementReadingTest` (except the two writing tests, which the shared fixtures cover), `StreamReadingTest` and the `Date*Test` reading tests: same XML, same expected values, read with `AtomWoodstox.read` from a `WstxInputFactory` with `SUPPORT_DTD` false. `WoodstoxRoundtripTest extends RoundtripContract`: it reads that way and writes with `AtomWoodstox.write` to a `WstxOutputFactory` writer.
- [ ] **Step 2: Run them to make sure they fail** — `./mvnw -q -pl atom-woodstox -am test --no-transfer-progress`, FAIL.
- [ ] **Step 3: Implement `AtomReader` and `AtomWoodstox.read`.**
- [ ] **Step 4: Run every module** — `./mvnw -q verify --no-transfer-progress`, PASS: all fixtures green on JAXB, StAX and Woodstox.
- [ ] **Step 5: Commit** — `Read Atom feeds and entries on Woodstox`, then push.

### Task 5: Benchmarks

**Files:**
- Modify: `benchmark/pom.xml` (dependency on `atom-woodstox`)
- Modify: `benchmark/src/main/java/fr/vidal/oss/Unmarshaller.java`
- Create: `benchmark/src/main/java/fr/vidal/oss/WoodstoxMarshaller.java`
- Create: `benchmark/src/main/java/fr/vidal/oss/WoodstoxUnmarshaller.java`

**Interfaces:**
- Consumes: `AtomWoodstox.read` / `write` (Tasks 3, 4).

- [ ] **Step 1: Pin the parsers in `Unmarshaller`.** `factory` becomes `XMLInputFactory.newDefaultFactory()` (the JDK parser, as before Woodstox was on the classpath). Add `testStreamingFeedOnWoodstox`, which runs `AtomJaxb.unmarshal` on a `new WstxInputFactory()` reader (`SUPPORT_DTD` false).
- [ ] **Step 2: `WoodstoxMarshaller`.** Build the same feed as `Marshaller.prepare()` with the `fr.vidal.oss.atom.core` model. `@Benchmark public String testMarshallingFeed()` writes it with `AtomWoodstox.write` to a `StringWriter` through an `XMLOutputFactory` created once in `@Setup` (`new WstxOutputFactory()`).
- [ ] **Step 3: `WoodstoxUnmarshaller`.** Same 250-entry XML as `Unmarshaller` (generated in `@Setup` by the JAXB marshaller, the way `Unmarshaller` does). `@Benchmark public Object testReadingFeed()` uses `AtomWoodstox.read` on a `WstxInputFactory` created once.
- [ ] **Step 4: Check that it builds and runs.**

Run: `./mvnw -q verify --no-transfer-progress && java -jar benchmark/target/benchmarks.jar -f 1 -wi 1 -i 1 -r 1s -w 1s`
Expected: every benchmark of `Marshaller`, `Unmarshaller`, `WoodstoxMarshaller` and `WoodstoxUnmarshaller` reports a score. Use the uberjar name `benchmark/pom.xml` sets (`uberjar.name`).

- [ ] **Step 5: Measure for real** with the JMH defaults (`java -jar benchmark/target/benchmarks.jar`), and put the score table in the PR #223 description.
- [ ] **Step 6: Commit** — `Benchmark atom-woodstox against JAXB`, then push.

### Task 6: Java 8 in CI and the README

**Files:**
- Modify: `.github/workflows/ci.yml`
- Modify: `README.md`

- [ ] **Step 1: Add a `java8` job to `ci.yml`.** `actions/setup-java` with `java-version: |` `8` then `11` (11 last, so it is the default and Maven runs on it), `distribution: temurin`. It runs `./mvnw -pl atom-tests,atom-woodstox -am verify --no-transfer-progress -Djvm=$JAVA_HOME_8_X64/bin/java`, so that surefire forks the tests on JDK 8. This sidesteps both the parent enforcer and the question of running Maven on Java 8.
- [ ] **Step 2: Check it locally.** Run `mise exec java@zulu-8.92.0.21 -- sh -c 'echo $JAVA_HOME'`, then `./mvnw -q -pl atom-tests,atom-woodstox -am verify -Djvm=<that home>/bin/java --no-transfer-progress`. Expected: PASS. A test that fails only there is a Java 8 bug to fix in the module, not to skip.
- [ ] **Step 3: README.** Add an "atom-woodstox" section after "Reading": the Maven coordinates (`fr.vidal.oss:atom-woodstox`), the fact that it needs Java 8 and no JAXB, the switch (`fr.vidal.oss.jaxb.atom.core` becomes `fr.vidal.oss.atom.core`), a read and write example with `AtomWoodstox.read` / `write`, the measured gain from Task 5, and the limitation that `ExtensionElement` subclasses are not supported.
- [ ] **Step 4: Commit** — `Test atom-woodstox on Java 8 and document it`, then push.

# Atom JAXB

Atom JAXB is Java library focused on Atom 1.0 feed marshalling/unmarshalling.

![Build Status](https://github.com/vidal-community/atom-jaxb/actions/workflows/ci.yml/badge.svg)
[![Coverage Status](https://coveralls.io/repos/vidal-community/atom-jaxb/badge.svg?branch=master)](https://coveralls.io/r/vidal-community/atom-jaxb?branch=master)
[![Maven Central](https://img.shields.io/maven-central/v/fr.vidal.oss/atom-jaxb.svg)](https://search.maven.org/artifact/fr.vidal.oss/atom-jaxb/)

## What it does

Atom JAXB provides the standard Atom 1.0 JAXB beans you need as
well as a simple extension mechanism, leveraging namespaces.

Indeed, the recommended approach is to extend standard Atom
element with your own elements in your own namespaces (or
other standard ones).

This can be done as follows:

```java
	Feed feed = new Feed();
	// [...]
	Entry entry = new Entry();
	entry.addAdditionalElement(new SimpleElement(
		new Namespace("http://my.own.namespace", "my"),
		"custom",
		"42",
		Collections.emptyList()
	));
	feed.addEntry(entry);
```

which roughly corresponds to:

```xml
	<?xml version="1.0" encoding="UTF-8"?>
	<feed xmlns="http://www.w3.org/2005/Atom">
		<entry>
			<!-- [...] -->
			<my:custom xmlns:my="http://my.own.namespace">42</my:custom>
		</entry>
	</feed>
```

## Reading

An `Unmarshaller` of `AtomJaxb.newContext()` reads feeds and entries.
`AtomJaxb.unmarshal` reads the same objects from an `XMLStreamReader`,
about twice as fast on feeds carrying many extension elements:

```java
	JAXBContext context = AtomJaxb.newContext(); // once
	XMLInputFactory factory = XMLInputFactory.newInstance();
	factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
	Feed feed = (Feed) AtomJaxb.unmarshal(context, factory.createXMLStreamReader(input));
```

## atom-woodstox

`atom-woodstox` reads and writes the same feeds and entries without JAXB,
on [Woodstox](https://github.com/FasterXML/woodstox). It needs Java 8 and
depends on `woodstox-core` and `atom-model`, which it brings along:

```xml
<dependency>
    <groupId>fr.vidal.oss</groupId>
    <artifactId>atom-woodstox</artifactId>
    <version>${atom-jaxb.version}</version>
</dependency>
```

Both read into and write the same classes, from `atom-model`, in the
package `fr.vidal.oss.jaxb.atom.core`: `AtomWoodstox` is there too, so
switching is a matter of the dependency and the entry point. The beans
carry JAXB annotations, which the JVM ignores when JAXB is absent.

The AssertJ assertions of these classes (`fr.vidal.oss.jaxb.atom.Assertions`,
`EntryAssert`, `FeedAssert`...) are in the `tests` jar of `atom-model`, for
Java 8 too. Add `assertj-core` next to it, it does not come along:

```xml
<dependency>
    <groupId>fr.vidal.oss</groupId>
    <artifactId>atom-model</artifactId>
    <version>${atom-jaxb.version}</version>
    <classifier>tests</classifier>
    <scope>test</scope>
</dependency>
```

They replace the `tests` jar of `atom-jaxb`, published up to 2.2.0: change
the artifact to `atom-model`, the assertions keep their names. Only
`AtomJaxbAssert` is gone.

`atom-model`, `atom-jaxb` and `atom-woodstox` share the package
`fr.vidal.oss.jaxb.atom.core`, so they work on the class path only: the
Java module path refuses two modules holding the same package.

```java
	XMLInputFactory factory = XMLInputFactory.newInstance();
	factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
	Feed feed = (Feed) AtomWoodstox.read(factory.createXMLStreamReader(input));

	XMLStreamWriter writer = XMLOutputFactory.newInstance().createXMLStreamWriter(output);
	AtomWoodstox.write(feed, writer);
```

On one machine (JMH, JDK 11, `-f 1 -wi 3 -i 5`), writing the sample feed is
about three times as fast as JAXB, and reading a 250-entry feed with many
extension elements is about 1.6 times as fast as `AtomJaxb.unmarshal` on
the JDK parser, and 3.7 times as fast as an `Unmarshaller`.

`ExtensionElement` subclasses outside the library are not supported:
writing one throws an `XMLStreamException`.

### Differential tests

The `atom-differential` module (tests only, never published) generates
random Atom documents and fails when atom-jaxb and atom-woodstox read or
write them differently. Reading compares the two beans field by field,
strictly: prefixes and attribute order included. Writing reads both
outputs back with the JAXB reader and compares them field by field,
ignoring only prefixes and `xmlns` declarations, then checks that both
wrote the attributes of each element in the same order, with the `xmlns`
declarations after them. Both
implementations throwing counts as agreement. A Woodstox
`XMLStreamException` for a prefix bound to two URIs on one start tag, where
JAXB writes fine, is not a failure. atom-jaxb is the reference: a
divergence is fixed in atom-woodstox. The same seed gives the same
documents; explore with
`./mvnw -pl atom-differential -am verify -Ddifferential.seed=5 -Ddifferential.tries=5000`.
A failure prints the document shrunk (greedily, one attribute or subtree
at a time). Two shapes are not generated, because of atom-jaxb behaviours:
redeclared prefixes that hit a JAXB runtime bug
([#224](https://github.com/vidal-community/atom-jaxb/issues/224)) and
extension siblings identical apart from their prefix
([#225](https://github.com/vidal-community/atom-jaxb/issues/225)).

## What it does not (and will never do)

Atom JAXB is not designed with complex XML tree in mind.
Instead, it emphasizes:

   - flat structures (favour links between entries over nested entry elements)
   - simple textual `<content>` (plain text or HTML)

## Benchmark

    $> mvn package
    $> java -jar benchmark/target/benchmarks.jar Marshaller
    $> java -jar benchmark/target/benchmarks.jar Unmarshaller

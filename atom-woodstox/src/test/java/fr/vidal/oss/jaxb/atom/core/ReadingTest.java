package fr.vidal.oss.jaxb.atom.core;

import static fr.vidal.oss.jaxb.atom.core.ExtensionElements.simpleElement;
import static fr.vidal.oss.jaxb.atom.core.ExtensionElements.structuredElement;
import static java.util.TimeZone.getTimeZone;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

import com.ctc.wstx.stax.WstxInputFactory;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Scanner;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.xml.namespace.QName;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.stream.util.StreamReaderDelegate;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

// Ported from atom-jaxb's UnmarshallingTest, ExtensionElementReadingTest, StreamReadingTest
// and the reading tests of DateUnmarshallingTest and DateEdgeCasesTest: same XML (the shared
// fixtures where they hold it), same expected values. JAXB equivalence is WoodstoxRoundtripTest's.
public class ReadingTest {

    private static final String XMLNS_URI = "http://www.w3.org/2000/xmlns/";
    private static final Attribute XMLNS_ATOM = Attribute.builder("xmlns", "http://www.w3.org/2005/Atom")
        .withNamespace(Namespace.builder(XMLNS_URI).build()).build();
    private static final Namespace EXTENSION = Namespace.builder("http://foo.bar.org/extension/").withPrefix("extension").build();
    private static final Namespace VIDAL = Namespace.builder("http://api.vidal.net/-/spec/vidal-api/1.0/").withPrefix("vidal").build();
    private static final String FEED_URI = "http://example.org/feed-level/";
    private static final String ENTRY_URI = "http://example.org/entry-level/";
    private static final String ELEMENT_URI = "http://example.org/element-level/";
    private static final String SHADOW_URI = "http://example.org/shadow/";
    private static final Namespace F = Namespace.builder(FEED_URI).withPrefix("f").build();
    private static final Namespace N = Namespace.builder(ENTRY_URI).withPrefix("n").build();
    private static final Namespace E = Namespace.builder(ELEMENT_URI).withPrefix("e").build();
    private static final Namespace SHADOW = Namespace.builder(SHADOW_URI).withPrefix("f").build();

    private TimeZone defaultTimeZone;
    private XMLInputFactory factory;

    @Before
    public void prepare() {
        defaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(getTimeZone("Europe/Paris"));
        factory = new WstxInputFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
    }

    @After
    public void restore() {
        TimeZone.setDefault(defaultTimeZone);
    }

    // UnmarshallingTest

    @Test
    public void unmarshall_standard_atom_feed() throws Exception {
        Feed result = (Feed) read(fixture("standard-feed"));

        assertThat(result.getTitle()).isEqualTo("My standard Atom 1.0 feed");
        assertThat(result.getSubtitle()).isEqualTo("Or is it?");
        assertThat(result.getLinks()).containsExactly(Link.builder("http://example.org/").withRel(LinkRel.self).build());
        assertThat(result.getId()).isEqualTo("urn:uuid:60a76c80-d399-11d9-b91C-0003939e0af6");
        assertThat(result.getAuthor()).isEqualTo(Author.builder("VIDAL").build());
        assertThat(result.getUpdateDate()).isEqualTo(Date.from(Instant.parse("1986-03-04T01:00:00Z")));
        assertThat(result.getEntries()).extracting(Entry::getId).containsExactly("urn:uuid:1225c695-cfb8-4ebb-aaaa-80da344efa6a");

        Entry entry = result.getEntries().iterator().next();
        assertThat(entry.getTitle()).isEqualTo("Atom is not what you think");
        assertThat(entry.getLinks()).containsExactly(Link.builder("http://example.org/2003/12/13/atom03").build());
        assertThat(entry.getPublishedDate()).isEqualTo(Date.from(Instant.parse("1977-02-05T01:00:00Z")));
        assertThat(entry.getUpdateDate()).isEqualTo(Date.from(Instant.parse("1986-04-01T02:00:00Z")));
        assertThat(entry.getSummary()).isEqualTo(Summary.builder().withValue("April's fool!").withType(null).build());
        assertThat(entry.getContents()).isEqualTo(Contents.builder().withContents("Entry content").build());
    }

    @Test
    public void unmarshall_feed_with_vendor_specific_element() throws Exception {
        Feed result = (Feed) read(fixture("vendor-elements"));

        assertThat(result.getLinks()).containsExactly(Link.builder("/rest/api/products?q=sintrom&start-page=1&page-size=25")
            .withRel(LinkRel.self).withType("application/atom+xml").build());
        assertThat(result.getExtensionElements()).containsExactly(
            simpleElement("date", "2012-02-16T01:00:00Z")
                .withNamespace(Namespace.builder("http://purl.org/dc/elements/1.1/").withPrefix("dc").build())
                .addAttribute(Attribute.builder("format", "yyyy-MM-dd'T'HH:mm:ss'Z'").withNamespace(Namespace.builder("http://date-formats.com").withPrefix("df").build()).build())
                .addAttribute(XMLNS_ATOM)
                .addAttribute(xmlns("dc", "http://purl.org/dc/elements/1.1/"))
                .addAttribute(xmlns("df", "http://date-formats.com"))
                .build(),
            simpleElement("itemsPerPage", "25")
                .withNamespace(Namespace.builder("http://a9.com/-/spec/opensearch/1.1/").withPrefix("opensearch").build())
                .addAttribute(XMLNS_ATOM)
                .addAttribute(xmlns("opensearch", "http://a9.com/-/spec/opensearch/1.1/"))
                .build());
        assertThat(result.getEntries()).extracting(Entry::getId).containsExactly("vidal://product/15070", "vidal://product/42");

        Entry entry = result.getEntries().iterator().next();
        assertThat(entry.getTitle()).isEqualTo("SINTROM 4 mg cp quadriséc");
        assertThat(entry.getLinks()).containsExactly(
            Link.builder("/rest/api/product/15070").withRel(LinkRel.alternate).withType("application/atom+xml").build(),
            Link.builder("/rest/api/product/15070/packages").withRel(LinkRel.related).withTitle("PACKAGES").withType("application/atom+xml").build(),
            Link.builder("/rest/api/product/15070/documents").withRel(LinkRel.related).withTitle("DOCUMENTS").withType("application/atom+xml").build(),
            Link.builder("/rest/api/product/15070/documents/opt").withRel(LinkRel.related).withTitle("OPT_DOCUMENT").withType("application/atom+xml").build());
        assertThat(entry.getCategories()).containsExactly(Category.builder("PRODUCT").build());
        assertThat(entry.getAuthor()).isEqualTo(Author.builder("VIDAL").build());
        assertThat(entry.getSummary()).isEqualTo(Summary.builder().withValue("SINTROM 4 mg cp quadriséc").withType("text").build());
        assertThat(entry.getExtensionElements()).containsExactly(
            simpleElement("id", "15070").withNamespace(VIDAL)
                .addAttribute(XMLNS_ATOM)
                .addAttribute(xmlns("vidal", VIDAL.uri()))
                .build(),
            simpleElement("galenicForm", "solution injectable").withNamespace(VIDAL)
                .addAttribute(XMLNS_ATOM)
                .addAttribute(xmlns("vidal", VIDAL.uri()))
                .addAttribute(Attribute.builder("vidalId", "476").build())
                .build());
    }

    @Test
    public void unmarshall_feed_with_extended_elements() throws Exception {
        Feed result = (Feed) read(fixture("extended-elements"));

        Attribute xmlnsExtension = xmlns("extension", EXTENSION.uri());
        assertThat(result.getExtensionElements()).containsExactly(
            simpleElement("simple", "Text content").withNamespace(EXTENSION)
                .addAttribute(XMLNS_ATOM).addAttribute(xmlnsExtension)
                .build(),
            simpleElement("withattribute", "Text content").withNamespace(EXTENSION)
                .addAttribute(XMLNS_ATOM).addAttribute(xmlnsExtension)
                .addAttribute(Attribute.builder("customAttribute", "attribute-value").build())
                .build(),
            structuredElement("wrapper",
                structuredElement("item", simpleElement("name", "Item name").withNamespace(EXTENSION).build())
                    .addChild(simpleElement("content", "Item content").withNamespace(EXTENSION).build())
                    .withNamespace(EXTENSION)
                    .build())
                .addChild(simpleElement("content", "Wrapped content").withNamespace(EXTENSION).build())
                .withNamespace(EXTENSION)
                .addAttribute(XMLNS_ATOM).addAttribute(xmlnsExtension)
                .build());
    }

    @Test
    public void unmarshalls_custom_entry_attributes() throws Exception {
        Feed result = (Feed) read(fixture("entry-attributes"));

        assertThat(result.getEntries()).hasSize(1);
        assertThat(result.getEntries().iterator().next().getAdditionalAttributes())
            .hasSize(1)
            .containsEntry(new QName(VIDAL.uri(), "type", "vidal"), "PRODUCT,PACK");
    }

    @Test
    public void reads_an_unqualified_entry_attribute_without_namespace() throws Exception {
        Entry result = (Entry) read("<entry xmlns=\"http://www.w3.org/2005/Atom\" foo=\"bar\"><id>e</id></entry>");

        assertThat(result.getAdditionalAttributes()).containsOnly(entry(new QName("foo"), "bar"));
    }

    @Test
    public void can_unmarshall_an_entry() throws Exception {
        Entry result = (Entry) read(fixture("entry-root"));

        assertThat(result.getTitle()).isEqualTo("Atom is not what you think");
        assertThat(result.getLinks()).containsExactly(Link.builder("http://example.org/2003/12/13/atom03").build());
        assertThat(result.getId()).isEqualTo("urn:uuid:1225c695-cfb8-4ebb-aaaa-80da344efa6a");
        assertThat(result.getPublishedDate()).isEqualTo(Date.from(Instant.parse("1977-02-05T01:00:00Z")));
        assertThat(result.getUpdateDate()).isEqualTo(Date.from(Instant.parse("1986-04-01T02:00:00Z")));
        assertThat(result.getSummary()).isEqualTo(Summary.builder().withValue("April's fool!").build());
    }

    // ExtensionElementReadingTest

    @Test
    public void reads_extension_elements_of_feed_and_entries() throws Exception {
        Feed feed = (Feed) read(fixture("extension-elements"));

        assertThat(new ArrayList<>(feed.getExtensionElements())).containsExactly(
            simpleElement("simple", "feed value").withNamespace(F)
                .addAttribute(XMLNS_ATOM).addAttribute(xmlns("f", FEED_URI))
                .build(),
            structuredElement("tree",
                structuredElement("level1",
                    structuredElement("level2", simpleElement("leaf", "deep").withNamespace(F).build())
                        .withNamespace(F).build())
                    .addChild(simpleElement("sibling", "s").withNamespace(F).build())
                    .withNamespace(F).build())
                .withNamespace(F)
                .addAttribute(XMLNS_ATOM).addAttribute(xmlns("f", FEED_URI))
                .addAttribute(Attribute.builder("kind", "nested").withNamespace(F).build())
                .addAttribute(Attribute.builder("plain", "yes").build())
                .build(),
            simpleElement("own", "own value").withNamespace(E)
                .addAttribute(XMLNS_ATOM).addAttribute(xmlns("f", FEED_URI)).addAttribute(xmlns("e", ELEMENT_URI))
                .addAttribute(Attribute.builder("qualified", "q").withNamespace(E).build())
                .addAttribute(Attribute.builder("unqualified", "u").build())
                .build());

        Iterator<Entry> entries = feed.getEntries().iterator();
        assertThat(new ArrayList<>(entries.next().getExtensionElements())).containsExactly(
            simpleElement("simple", "entry value").withNamespace(N)
                .addAttribute(XMLNS_ATOM).addAttribute(xmlns("f", FEED_URI)).addAttribute(xmlns("n", ENTRY_URI))
                .addAttribute(Attribute.builder("attr", "a").withNamespace(N).build())
                .build(),
            structuredElement("tree",
                structuredElement("branch", simpleElement("leaf", "mixed prefixes").withNamespace(F).build())
                    .withNamespace(N)
                    .addAttribute(Attribute.builder("plain", "p").build())
                    .build())
                .withNamespace(N)
                .addAttribute(XMLNS_ATOM).addAttribute(xmlns("f", FEED_URI)).addAttribute(xmlns("n", ENTRY_URI))
                .build(),
            simpleElement("fromFeed", "inherited prefix").withNamespace(F)
                .addAttribute(XMLNS_ATOM).addAttribute(xmlns("f", FEED_URI)).addAttribute(xmlns("n", ENTRY_URI))
                .build(),
            simpleElement("own", "element level").withNamespace(E)
                .addAttribute(XMLNS_ATOM).addAttribute(xmlns("f", FEED_URI)).addAttribute(xmlns("n", ENTRY_URI))
                .addAttribute(xmlns("e", ELEMENT_URI))
                .build());
        assertThat(new ArrayList<>(entries.next().getExtensionElements())).containsExactly(
            simpleElement("shadowed", "redeclared prefix").withNamespace(SHADOW)
                .addAttribute(XMLNS_ATOM).addAttribute(xmlns("f", SHADOW_URI))
                .build());
    }

    @Test
    public void reads_the_same_extension_elements_from_concurrent_threads() throws Exception {
        String xml = fixture("extension-elements");
        List<List<ExtensionElement>> expected = extensionElements((Feed) read(xml));
        int threads = 8;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        try {
            List<Future<?>> results = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                results.add(executor.submit(() -> {
                    for (int i = 0; i < 50; i++) {
                        assertThat(extensionElements((Feed) read(xml))).isEqualTo(expected);
                    }
                    return null;
                }));
            }
            for (Future<?> result : results) {
                result.get(); // rethrows a failed read or assertion
            }
        } finally {
            executor.shutdownNow();
        }
    }

    // StreamReadingTest

    @Test
    public void reads_edge_cases_as_jaxb_does() throws Exception {
        Feed feed = (Feed) read(fixture("edge-cases"));

        assertThat(feed.getExtensionElements()).extracting(ExtensionElement::tagName).containsExactly(
            "empty", "blank", "mixed", "cdata", "commented", "attributes", "redeclared", "default",
            "undeclared", "outer", "rights", "afterEntries");
        List<ExtensionElement> extensions = new ArrayList<>(feed.getExtensionElements());
        assertThat(((SimpleElement) extensions.get(1)).value()).isEqualTo("   ");
        assertThat(((StructuredElement) extensions.get(2)).getExtensionElements()).extracting(ExtensionElement::tagName).containsExactly("child");
        assertThat(((SimpleElement) extensions.get(3)).value()).isEqualTo("<raw> & text");
        assertThat(((SimpleElement) extensions.get(4)).value()).isEqualTo("abc");
        // Sorted by qualified name, as the DOM JAXB reads through lists them.
        assertThat(extensions.get(5).attributes()).extracting(ReadingTest::qualifiedName)
            .containsExactly("a", "x:b", "xmlns", "xmlns:x", "xmlns:y", "y:c", "z");
        // An empty default namespace declaration is not carried to a top-level extension.
        assertThat(extensions.get(8).attributes()).extracting(ReadingTest::qualifiedName).containsExactly("xmlns:x");
        assertThat(extensions.get(10).namespace()).isEqualTo(Namespace.builder("http://www.w3.org/2005/Atom").build());

        Entry entry = feed.getEntries().iterator().next();
        assertThat(entry.getExtensionElements()).extracting(ExtensionElement::tagName).containsExactly("before", "entry", "after");
        assertThat(entry.getAuthor()).isEqualTo(Author.builder("n").build());
    }

    @Test
    public void reads_no_mapped_child_as_an_extension() throws Exception {
        Feed feed = (Feed) read(fixture("every-mapped-child"));

        assertThat(feed.getExtensionElements()).extracting(ExtensionElement::tagName).containsExactly("onFeed");
        assertThat(feed.getEntries()).singleElement().satisfies(entry ->
            assertThat(entry.getExtensionElements()).extracting(ExtensionElement::tagName).containsExactly("onEntry"));
    }

    @Test
    public void reads_a_feed_without_default_namespace_as_jaxb_does() throws Exception {
        Feed feed = (Feed) read(fixture("prefixed"));

        assertThat(feed.getId()).isEqualTo("p");
        assertThat(feed.getExtensionElements()).extracting(ExtensionElement::tagName).containsExactly("outer");
    }

    @Test
    public void reads_an_element_inside_a_larger_document() throws Exception {
        String xml = "<w><feed xmlns=\"http://www.w3.org/2005/Atom\"><entry><id>a</id></entry></feed></w>";
        XMLStreamReader feedReader = factory.createXMLStreamReader(new StringReader(xml));
        feedReader.nextTag();
        feedReader.nextTag();
        XMLStreamReader entryReader = factory.createXMLStreamReader(new StringReader(xml));
        entryReader.nextTag();
        entryReader.nextTag();
        entryReader.nextTag();

        Object feed = AtomWoodstox.read(feedReader);
        assertThat(feed).isInstanceOf(Feed.class);
        assertThat(((Feed) feed).getEntries()).extracting(Entry::getId).containsExactly("a");
        assertThat(AtomWoodstox.read(entryReader)).isInstanceOf(Entry.class);
    }

    @Test
    public void reads_an_entry_as_root() throws Exception {
        Object read = read(fixture("entry-with-extension"));

        assertThat(read).isInstanceOf(Entry.class);
        assertThat(((Entry) read).getId()).isEqualTo("root");
        assertThat(((Entry) read).getExtensionElements()).extracting(ExtensionElement::tagName).containsExactly("value");
    }

    @Test
    public void reads_from_a_reader_already_on_the_root_element() throws Exception {
        String xml = fixture("extension-elements");
        XMLStreamReader reader = factory.createXMLStreamReader(new StringReader(xml));
        reader.nextTag();

        Feed read = (Feed) AtomWoodstox.read(reader);

        assertThat(extensionElements(read)).isEqualTo(extensionElements((Feed) read(xml)));
    }

    @Test
    public void drops_an_extension_holding_an_empty_nested_element_as_jaxb_does() throws Exception {
        for (int i = 1; i <= 7; i++) {
            Feed feed = (Feed) read(fixture("empty-nested-" + i));

            assertThat(feed.getExtensionElements()).as("empty-nested-" + i).extracting(ExtensionElement::tagName).containsExactly("ok");
        }
    }

    @Test
    public void refuses_a_root_that_is_neither_a_feed_nor_an_entry() {
        assertThatThrownBy(() -> read("<feed xmlns=\"urn:not-atom\"><id>x</id></feed>")).isInstanceOf(XMLStreamException.class);
    }

    @Test
    public void fails_on_truncated_xml() {
        assertThatThrownBy(() -> read("<feed xmlns=\"http://www.w3.org/2005/Atom\"><title>t</title>")).isInstanceOf(XMLStreamException.class);
    }

    @Test
    public void fails_with_a_stream_exception_on_an_invalid_reference_after_text() {
        String feed = "<feed xmlns=\"http://www.w3.org/2005/Atom\"><id>i</id>";
        assertThatThrownBy(() -> read(feed + "<title>a&#1;</title></feed>")).isInstanceOf(XMLStreamException.class);
        assertThatThrownBy(() -> read(feed + "<x:y xmlns:x=\"urn:x\">a&bogus;</x:y></feed>")).isInstanceOf(XMLStreamException.class);
    }

    @Test
    public void reads_missing_mandatory_elements_as_null() throws Exception {
        Feed feed = (Feed) read(fixture("missing-mandatory"));

        assertThat(feed.getTitle()).isNull();
        assertThat(feed.getId()).isNull();
        assertThat(feed.getEntries()).singleElement().satisfies(entry -> assertThat(entry.getId()).isNull());
    }

    @Test
    public void reads_an_unknown_link_rel_as_null() throws Exception {
        Feed feed = (Feed) read(fixture("unknown-rel"));

        assertThat(feed.getLinks()).containsExactly(Link.builder("/e").build());
    }

    @Test
    public void reads_children_missing_their_mandatory_field_as_jaxb_does() throws Exception {
        Feed feed = (Feed) read(fixture("lenient-children"));

        assertThat(feed.getLinks()).singleElement().satisfies(link -> {
            assertThat(link.getHref()).isNull();
            assertThat(link.getRel()).isEqualTo(LinkRel.self);
        });
        assertThat(feed.getAuthor().getName()).isNull();
        assertThat(feed.getAuthor().getEmail()).isEqualTo("a@example.org");
        assertThat(feed.getContributors()).singleElement().satisfies(contributor -> assertThat(contributor.getName()).isNull());
        assertThat(feed.getEntries()).singleElement().satisfies(entry ->
            assertThat(entry.getCategories()).containsExactly(Category.builder("").withScheme("s").build()));
    }

    @Test
    public void reads_an_unparsable_date_as_no_date_and_keeps_an_earlier_one() throws Exception {
        Feed feed = (Feed) read(fixture("bad-date"));

        assertThat(feed.getUpdateDate()).isEqualTo(Date.from(Instant.parse("2019-12-31T23:00:00Z")));
        assertThat(feed.getEntries()).singleElement().satisfies(entry -> {
            assertThat(entry.getPublishedDate()).isNull();
            assertThat(entry.getUpdateDate()).isNull();
        });
    }

    @Test
    public void keeps_the_text_after_the_last_child_element_as_jaxb_does() throws Exception {
        Entry entry = (Entry) read(fixture("text-with-children"));

        assertThat(entry.getTitle()).isEqualTo("D");
        assertThat(entry.getAuthor().getName()).isEqualTo("M");
        assertThat(entry.getSummary().getValue()).isEqualTo("u");
        assertThat(entry.getContents().getContents()).isEqualTo("c");
    }

    @Test
    public void ignores_namespaced_attributes_on_a_mapped_child() throws Exception {
        Feed feed = (Feed) read("<feed xmlns='http://www.w3.org/2005/Atom' xmlns:x='urn:x'><link x:href='/a' x:rel='self'/></feed>");

        assertThat(feed.getLinks()).singleElement().satisfies(link -> {
            assertThat(link.getHref()).isNull();
            assertThat(link.getRel()).isNull();
        });
    }

    // The JDK's parser gives a null URI for xmlns="", Woodstox an empty one.
    // As JAXB does, the reader drops an extension with a child in no namespace.
    @Test
    public void reads_an_empty_default_namespace_given_as_a_null_uri() throws Exception {
        String xml = "<feed xmlns='http://www.w3.org/2005/Atom'><e xmlns='urn:e'><c xmlns=''>1</c></e></feed>";
        XMLStreamReader reader = new StreamReaderDelegate(factory.createXMLStreamReader(new StringReader(xml))) {
            @Override
            public String getNamespaceURI(int index) {
                String uri = super.getNamespaceURI(index);
                return "".equals(uri) ? null : uri;
            }
        };

        Feed feed = (Feed) AtomWoodstox.read(reader);

        assertThat(feed.getExtensionElements()).isEmpty();
    }

    // DateUnmarshallingTest and DateEdgeCasesTest

    @Test
    public void should_unmarshall_date_from_utc() throws Exception {
        for (TimeZone zone : zones()) {
            TimeZone.setDefault(zone);
            Feed result = (Feed) read(fixture("standard-feed"));

            assertThat(result.getUpdateDate()).isEqualTo(Instant.parse("1986-03-04T01:00:00Z"));
            assertThat(result.getEntries()).singleElement().satisfies(entry -> {
                assertThat(entry.getPublishedDate()).isEqualTo(Instant.parse("1977-02-05T01:00:00Z"));
                assertThat(entry.getUpdateDate()).isEqualTo(Instant.parse("1986-04-01T02:00:00Z"));
            });
        }
    }

    @Test
    public void should_unmarshall_date_from_europe_paris() throws Exception {
        for (TimeZone zone : zones()) {
            TimeZone.setDefault(zone);
            Feed result = (Feed) read(datedFeed("1986-03-04T01:00:00+02:00", "1977-02-05T01:00:00+02:00", "1986-04-01T02:00:00+02:00"));

            assertThat(result.getUpdateDate()).isEqualTo(OffsetDateTime.parse("1986-03-04T01:00:00+02:00").toInstant());
            assertThat(result.getEntries()).singleElement().satisfies(entry -> {
                assertThat(entry.getPublishedDate()).isEqualTo(OffsetDateTime.parse("1977-02-05T01:00:00+02:00").toInstant());
                assertThat(entry.getUpdateDate()).isEqualTo(OffsetDateTime.parse("1986-04-01T02:00:00+02:00").toInstant());
            });
        }
    }

    @Test
    public void reads_dates_with_any_offset() throws Exception {
        Feed feed = (Feed) read(fixture("dates"));

        assertThat(feed.getUpdateDate()).isEqualTo(OffsetDateTime.parse("2023-10-15T14:30:00-05:00").toInstant());
        assertThat(feed.getEntries()).extracting(Entry::getPublishedDate).containsExactly(
            Date.from(OffsetDateTime.parse("2023-10-15T10:00:00-08:00").toInstant()),
            Date.from(OffsetDateTime.parse("2023-10-15T10:15:00+05:30").toInstant()),
            Date.from(OffsetDateTime.parse("2023-10-15T10:00:00+05:45").toInstant()),
            Date.from(Instant.parse("2023-10-14T00:00:00Z")),
            Date.from(Instant.parse("2023-10-14T23:59:59Z")),
            Date.from(Instant.parse("2020-02-29T00:00:00Z")));
        assertThat(feed.getEntries()).extracting(Entry::getUpdateDate).containsExactly(
            Date.from(OffsetDateTime.parse("2023-10-15T14:30:00-05:00").toInstant()),
            Date.from(OffsetDateTime.parse("2023-10-15T18:30:00+05:30").toInstant()),
            Date.from(OffsetDateTime.parse("2023-10-15T16:45:00+05:45").toInstant()),
            Date.from(Instant.parse("2023-10-15T00:00:00Z")),
            Date.from(Instant.parse("2023-10-15T23:59:59Z")),
            Date.from(Instant.parse("2020-02-29T12:00:00Z")));
    }

    @Test
    public void should_preserve_same_instant_across_different_offsets() throws Exception {
        Instant expected = Instant.parse("2023-10-15T12:00:00Z");
        for (String date : Arrays.asList("2023-10-15T12:00:00Z", "2023-10-15T14:00:00+02:00", "2023-10-15T08:00:00-04:00")) {
            Feed feed = (Feed) read(datedFeed(date, date, date));

            assertThat(feed.getUpdateDate()).as(date).isEqualTo(expected);
            assertThat(feed.getEntries()).singleElement().satisfies(entry -> assertThat(entry.getUpdateDate()).isEqualTo(expected));
        }
    }

    private Object read(String xml) throws XMLStreamException {
        return AtomWoodstox.read(factory.createXMLStreamReader(new StringReader(xml)));
    }

    private static String datedFeed(String updated, String entryPublished, String entryUpdated) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<feed xmlns=\"http://www.w3.org/2005/Atom\">\n" +
            "    <title>My standard Atom 1.0 feed</title>\n" +
            "    <link href=\"http://example.org/\" rel=\"self\"/>\n" +
            "    <id>urn:uuid:60a76c80-d399-11d9-b91C-0003939e0af6</id>\n" +
            "    <updated>" + updated + "</updated>\n" +
            "    <entry>\n" +
            "        <title>Atom is not what you think</title>\n" +
            "        <link href=\"http://example.org/2003/12/13/atom03\"/>\n" +
            "        <id>urn:uuid:1225c695-cfb8-4ebb-aaaa-80da344efa6a</id>\n" +
            "        <published>" + entryPublished + "</published>\n" +
            "        <updated>" + entryUpdated + "</updated>\n" +
            "    </entry>\n" +
            "</feed>";
    }

    private static List<TimeZone> zones() {
        return Arrays.asList(getTimeZone("UTC"), getTimeZone("Europe/Paris"), getTimeZone("America/New_York"), getTimeZone("Asia/Tokyo"));
    }

    private static String fixture(String name) throws IOException {
        try (InputStream in = ReadingTest.class.getResourceAsStream("/fr/vidal/oss/atom/tests/fixtures/" + name + ".xml");
             Scanner scanner = new Scanner(in, StandardCharsets.UTF_8.name()).useDelimiter("\\A")) {
            return scanner.next();
        }
    }

    private static List<List<ExtensionElement>> extensionElements(Feed feed) {
        List<List<ExtensionElement>> result = new ArrayList<>();
        result.add(new ArrayList<>(feed.getExtensionElements()));
        for (Entry entry : feed.getEntries()) {
            result.add(new ArrayList<>(entry.getExtensionElements()));
        }
        return result;
    }

    private static String qualifiedName(Attribute attribute) {
        Namespace namespace = attribute.getNamespace();
        return namespace == null || namespace.prefix() == null ? attribute.getName() : namespace.prefix() + ":" + attribute.getName();
    }

    private static Attribute xmlns(String prefix, String uri) {
        return Attribute.builder(prefix, uri).withNamespace(Namespace.builder(XMLNS_URI).withPrefix("xmlns").build()).build();
    }
}

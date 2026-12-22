package fr.vidal.oss.jaxb.atom.core;

import static fr.vidal.oss.jaxb.atom.core.ExtensionElements.simpleElement;
import static fr.vidal.oss.jaxb.atom.core.ExtensionElements.structuredElement;
import static fr.vidal.oss.jaxb.atom.core.LinkRel.alternate;
import static fr.vidal.oss.jaxb.atom.core.LinkRel.related;
import static fr.vidal.oss.jaxb.atom.core.LinkRel.self;
import static fr.vidal.oss.atom.tests.XmlAssert.assertXmlEquivalent;
import static java.util.TimeZone.getTimeZone;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ctc.wstx.stax.WstxInputFactory;
import com.ctc.wstx.stax.WstxOutputFactory;
import java.io.StringReader;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.Iterator;
import java.util.TimeZone;
import javax.xml.namespace.NamespaceContext;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

// Ported from atom-jaxb's MarshallingTest and ExtensionElementWritingTest:
// same expected XML, compared for equivalence instead of byte for byte.
public class WritingTest {

    private static final Namespace VIDAL_NAMESPACE = Namespace.builder("http://api.vidal.net/-/spec/vidal-api/1.0/").withPrefix("vidal").build();
    private static final Namespace A = Namespace.builder("http://a.example/").withPrefix("a").build();
    private static final Namespace B = Namespace.builder("http://b.example/").withPrefix("b").build();
    private static final Namespace ATOM = Namespace.builder("http://www.w3.org/2005/Atom").withPrefix("atom").build();

    private TimeZone defaultTimeZone;

    @Before
    public void prepare() {
        defaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(getTimeZone("Europe/Paris"));
    }

    @After
    public void restore() {
        TimeZone.setDefault(defaultTimeZone);
    }

    private static String write(Object feedOrEntry) throws XMLStreamException {
        StringWriter out = new StringWriter();
        AtomWoodstox.write(feedOrEntry, new WstxOutputFactory().createXMLStreamWriter(out));
        return out.toString();
    }

    @Test
    public void refuses_anything_but_a_feed_or_an_entry() throws XMLStreamException {
        XMLStreamWriter writer = new WstxOutputFactory().createXMLStreamWriter(new StringWriter());
        assertThatThrownBy(() -> AtomWoodstox.write("feed", writer)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    public void refuses_a_namespace_repairing_writer() throws XMLStreamException {
        XMLOutputFactory factory = new WstxOutputFactory();
        factory.setProperty(XMLOutputFactory.IS_REPAIRING_NAMESPACES, true);
        StringWriter out = new StringWriter();
        XMLStreamWriter writer = factory.createXMLStreamWriter(out);
        Feed feed = Feed.builder().withId("id").buildUnchecked();

        assertThatThrownBy(() -> AtomWoodstox.write(feed, writer)).isInstanceOf(IllegalArgumentException.class);
        assertThat(out.toString()).isEmpty();
    }

    // The JDK's writer reports the binding of each element it starts, written or not.
    @Test
    public void declares_namespaces_the_writer_reports_without_having_written_them() throws XMLStreamException {
        StringWriter out = new StringWriter();
        XMLStreamWriter writer = new WstxOutputFactory().createXMLStreamWriter(out);
        writer.setNamespaceContext(new NamespaceContext() {
            @Override
            public String getNamespaceURI(String prefix) {
                return prefix.isEmpty() ? "http://www.w3.org/2005/Atom" : "a".equals(prefix) ? A.uri() : null;
            }

            @Override
            public String getPrefix(String namespaceURI) {
                return null;
            }

            @Override
            public Iterator<String> getPrefixes(String namespaceURI) {
                return Collections.emptyIterator();
            }
        });
        Feed feed = Feed.builder().withId("id")
            .addExtensionElement(simpleElement("x", "v").withNamespace(A).build())
            .buildUnchecked();

        AtomWoodstox.write(feed, writer);

        assertXmlEquivalent(
            "<feed xmlns=\"http://www.w3.org/2005/Atom\"><id>id</id><a:x xmlns:a=\"http://a.example/\">v</a:x></feed>",
            out.toString());
    }

    @Test
    public void writes_the_last_of_two_attributes_with_the_same_name() throws XMLStreamException {
        Feed feed = Feed.builder().withId("id")
            .addExtensionElement(simpleElement("x", "v").withNamespace(A)
                .addAttribute(Attribute.builder("n", "1").build())
                .addAttribute(Attribute.builder("n", "2").build())
                .build())
            .buildUnchecked();

        assertXmlEquivalent(
            "<feed xmlns=\"http://www.w3.org/2005/Atom\"><id>id</id><a:x xmlns:a=\"http://a.example/\" n=\"2\">v</a:x></feed>",
            write(feed));
    }

    // Clients matching the text of a feed depend on it.
    @Test
    public void writes_link_attributes_in_the_order_of_jaxb() throws XMLStreamException {
        Feed feed = Feed.builder().withId("f")
            .addLink(Link.builder("/a").withTitle("T").withType("text/html").withRel(self).build())
            .buildUnchecked();

        assertThat(write(feed)).contains("<link rel=\"self\" type=\"text/html\" href=\"/a\" title=\"T\"/>");
    }

    @Test
    public void sorts_extension_attributes_by_qualified_name_as_the_dom_of_jaxb_does() throws XMLStreamException {
        Namespace first = Namespace.builder("http://z.example/").withPrefix("b").build();
        Entry entry = withExtension(simpleElement("x", "v").withNamespace(A)
            .addAttribute(Attribute.builder("vidalId", "1").build())
            .addAttribute(Attribute.builder("a", "2").withNamespace(first).build())
            .addAttribute(Attribute.builder("name", "3").build())
            .addAttribute(Attribute.builder("a", "4").build())
            .addAttribute(Attribute.builder("Z", "5").build())
            .build());

        assertThat(write(entry).replaceAll(" xmlns:\\w+=\"[^\"]*\"", ""))
            .contains("<a:x Z=\"5\" a=\"4\" b:a=\"2\" name=\"3\" vidalId=\"1\">v</a:x>");
    }

    // JAXB does on an OutputStream.
    @Test
    public void declares_the_prefixes_of_a_tag_before_its_attributes() throws XMLStreamException {
        Namespace none = Namespace.builder("").withPrefix("").build();
        Attribute prefixed = Attribute.builder("c", "3").withNamespace(Namespace.builder("urn:p").withPrefix("p").build()).build();
        Entry extension = withExtension(simpleElement("x", "v")
            .addAttribute(prefixed)
            .addAttribute(Attribute.builder("a", "1").build())
            .build());
        Entry attributes = Entry.builder().withId("e")
            .addAttribute(Attribute.builder("a", "1").withNamespace(none).build())
            .addAttribute(Attribute.builder("b", "2").withNamespace(none).build())
            .addAttribute(prefixed)
            .buildUnchecked();

        assertThat(write(extension)).contains("<x xmlns=\"\" xmlns:p=\"urn:p\" a=\"1\" p:c=\"3\">v</x>");
        assertThat(write(attributes)).contains("<entry xmlns=\"http://www.w3.org/2005/Atom\" xmlns:p=\"urn:p\" a=\"1\" b=\"2\" p:c=\"3\">");
    }

    @Test
    public void writes_namespace_declarations_after_the_attributes_as_jaxb_does() throws XMLStreamException {
        Namespace b = Namespace.builder("http://b.example/").withPrefix("b").build();
        Entry entry = Entry.builder().withId("e")
            .addAttribute(Attribute.builder("n", "1").withNamespace(A).build())
            .addExtensionElement(simpleElement("x", "v").withNamespace(b)
                .addAttribute(Attribute.builder("k", "2").build())
                .build())
            .buildUnchecked();

        assertThat(write(entry))
            .contains("<entry a:n=\"1\" xmlns=\"http://www.w3.org/2005/Atom\" xmlns:a=\"http://a.example/\">")
            .contains("<b:x k=\"2\" xmlns:b=\"http://b.example/\">");
    }

    @Test
    public void skips_null_items_of_a_feed_and_an_entry_as_jaxb_does() throws XMLStreamException {
        Feed feed = Feed.builder().withId("f")
            .addLink(null).addContributor(null).addEntry(null)
            .addEntry(Entry.builder().withId("e").addLink(null).addCategory(null).addContributor(null).buildUnchecked())
            .buildUnchecked();

        assertXmlEquivalent(
            "<feed xmlns=\"http://www.w3.org/2005/Atom\"><id>f</id><entry><id>e</id><content/></entry></feed>",
            write(feed));
    }

    @Test
    public void writes_an_attribute_of_the_xml_namespace_with_the_xml_prefix() throws XMLStreamException {
        for (String prefix : new String[] {"xml", "", "foo"}) {
            Namespace xml = Namespace.builder("http://www.w3.org/XML/1998/namespace").withPrefix(prefix).build();
            Entry entry = Entry.builder().withId("e")
                .addAttribute(Attribute.builder("lang", "fr").withNamespace(xml).build())
                .addExtensionElement(simpleElement("x", "v").withNamespace(A)
                    .addAttribute(Attribute.builder("lang", "en").withNamespace(xml).build())
                    .build())
                .buildUnchecked();

            assertXmlEquivalent(
                "<entry xmlns=\"http://www.w3.org/2005/Atom\" xml:lang=\"fr\"><id>e</id><content/>"
                    + "<a:x xmlns:a=\"http://a.example/\" xml:lang=\"en\">v</a:x></entry>",
                write(entry));
        }
    }

    @Test
    public void does_not_repeat_a_namespace_declaration_in_scope() throws XMLStreamException {
        Feed feed = Feed.builder().withId("f")
            .addEntry(Entry.builder().withId("e")
                .addExtensionElement(structuredElement("outer", simpleElement("inner", "v").withNamespace(A).build())
                    .withNamespace(A)
                    .build())
                .buildUnchecked())
            .buildUnchecked();

        String xml = write(feed);

        assertThat(xml).containsOnlyOnce("xmlns:a=").containsOnlyOnce("xmlns=");
    }

    @Test
    public void refuses_a_name_xml_does_not_allow() {
        Attribute valid = Attribute.builder("k", "v").withNamespace(A).build();
        Namespace badPrefix = Namespace.builder("u").withPrefix("1p").build();
        Namespace xmlns = Namespace.builder("http://www.w3.org/2000/xmlns/").withPrefix("xmlns").build();

        refusesName("a b", withExtension(structuredElement("a b", simpleElement("y", "v").build()).build()));
        refusesName("a:b", withExtension(simpleElement("a:b", "v").build()));
        refusesName("", withExtension(simpleElement("", "v").build()));
        refusesName("1p", withExtension(simpleElement("x", "v").withNamespace(badPrefix).build()));
        refusesName("a b", withAttribute(Attribute.builder("a b", "1").build()));
        refusesName("", withAttribute(Attribute.builder("", "1").build()));
        refusesName("a b", withAttribute(Attribute.builder("a b", "1").withNamespace(A).build()));
        refusesName("1p", withAttribute(Attribute.builder("n", "1").withNamespace(badPrefix).build()));
        refusesName("a b", withAttribute(Attribute.builder("a b", "u").withNamespace(xmlns).build()));
        refusesName("", withExtension(simpleElement("x", "v").withNamespace(A)
            .addAttribute(Attribute.builder("", "u").withNamespace(xmlns).build()).build()));
        refusesName("a b", Entry.builder().withId("e").addAttribute(Attribute.builder("a b", "1").withNamespace(A).build()).buildUnchecked());
        refusesName("", Entry.builder().withId("e").addAttribute(Attribute.builder("", "1").withNamespace(A).build()).buildUnchecked());
        refusesName("1p", Entry.builder().withId("e").addAttribute(valid)
            .addAttribute(Attribute.builder("n", "1").withNamespace(badPrefix).build()).buildUnchecked());
        // unpaired surrogates, which Woodstox's own name check lets through
        refusesName("a\uD835", withExtension(simpleElement("a\uD835", "v").build()));
        refusesName("a\uDC00", withExtension(simpleElement("a\uDC00", "v").build()));
    }

    // AtomWoodstox.read accepts them in an XML 1.1 document, the second one in 1.0 too.
    @Test
    public void writes_names_beyond_xml_1_0_and_the_basic_plane() throws XMLStreamException {
        for (String name : new String[] {"\u0220", "a\uD835\uDC00"}) {
            assertThat(write(withExtension(simpleElement(name, "v").build()))).contains("<" + name + " ");
        }
    }

    @Test
    public void drops_an_extension_attribute_named_xmlns_without_namespace() throws XMLStreamException {
        for (Namespace none : new Namespace[] {null, Namespace.builder("").build()}) {
            Entry entry = withAttribute(Attribute.builder("xmlns", "1").withNamespace(none).build());

            assertThat(write(entry)).contains("<x xmlns=\"\">v</x>");
        }
    }

    @Test
    public void declares_the_default_namespace_from_an_attribute_named_xmlns_on_a_prefixed_element() throws XMLStreamException {
        Entry entry = withExtension(structuredElement("x", simpleElement("y", "v").build()).withNamespace(A)
            .addAttribute(Attribute.builder("xmlns", "u").build())
            .build());

        assertThat(write(entry)).contains("<a:x xmlns:a=\"http://a.example/\" xmlns=\"u\"><y xmlns=\"\">v</y></a:x>");
    }

    @Test
    public void refuses_an_entry_attribute_named_xmlns_without_namespace() {
        Namespace none = Namespace.builder("").withPrefix("").build();

        refusesName("xmlns", Entry.builder().withId("e")
            .addAttribute(Attribute.builder("xmlns", "1").withNamespace(none).build())
            .buildUnchecked());
    }

    private static Entry withExtension(ExtensionElement extensionElement) {
        return Entry.builder().withId("e").addExtensionElement(extensionElement).buildUnchecked();
    }

    private static Entry withAttribute(Attribute attribute) {
        return withExtension(simpleElement("x", "v").addAttribute(attribute).build());
    }

    private static void refusesName(String name, Entry entry) {
        assertThatThrownBy(() -> write(entry))
            .isInstanceOf(XMLStreamException.class)
            .hasMessageContaining("'" + name + "'");
    }

    @Test
    public void marshalls_standard_atom_feed() throws XMLStreamException {
        Feed.Builder feedBuilder = Feed.builder()
            .withId("urn:uuid:60a76c80-d399-11d9-b91C-0003939e0af6")
            .withTitle("My standard Atom 1.0 feed")
            .withSubtitle("Or is it?")
            .withUpdateDate(new Date(510278400000L)) // Tuesday 4 March 1986 00:00:00
            .withAuthor(Author.builder("VIDAL").build())
            .addLink(Link.builder("http://example.org/").withRel(self).build());

        Entry.Builder builder = Entry.builder()
            .addLink(Link.builder("http://example.org/2003/12/13/atom03").build())
            .withTitle("Atom is not what you think")
            .withId("urn:uuid:1225c695-cfb8-4ebb-aaaa-80da344efa6a")
            .withPublishedDate(new Date(223948800000L)) // Saturday 5 February 1977 00:00:00
            .withUpdateDate(new Date(512697600000L)) // Tuesday 1 April 1986 00:00:00
            .withSummary(Summary.builder().withValue("April's fool!").build());

        feedBuilder.addEntry(builder.build());

        assertXmlEquivalent("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                    "<feed xmlns=\"http://www.w3.org/2005/Atom\">\n" +
                    "    <title>My standard Atom 1.0 feed</title>\n" +
                    "    <subtitle>Or is it?</subtitle>\n" +
                    "    <link href=\"http://example.org/\" rel=\"self\"/>\n" +
                    "    <id>urn:uuid:60a76c80-d399-11d9-b91C-0003939e0af6</id>\n" +
                    "    <author>\n" +
                    "        <name>VIDAL</name>\n" +
                    "    </author>\n" +
                    "    <updated>1986-03-04T00:00:00Z</updated>\n" +
                    "    <entry>\n" +
                    "        <title>Atom is not what you think</title>\n" +
                    "        <link href=\"http://example.org/2003/12/13/atom03\"/>\n" +
                    "        <id>urn:uuid:1225c695-cfb8-4ebb-aaaa-80da344efa6a</id>\n" +
                    "        <published>1977-02-05T00:00:00Z</published>\n" +
                    "        <updated>1986-04-01T00:00:00Z</updated>\n" +
                    "        <summary>April's fool!</summary>\n" +
                    "        <content/>\n" +
                    "    </entry>\n" +
                    "</feed>",
            write(feedBuilder.build()));
    }

    @Test
    public void marshalls_feed_with_vendor_namespace_elements() throws XMLStreamException {
        Feed.Builder builder = Feed.builder()
            .withId("Heidi")
            .withTitle("Search Products - Query :sintrom")
            .addLink(Link.builder("/rest/api/products?q=sintrom&amp;start-page=1&amp;page-size=25").withRel(self).withType("application/atom+xml").build())
            .withUpdateDate(new Date(1329350400000L))
            .addExtensionElement(
                ExtensionElements.simpleElement("date", new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'").format(new Date(1329350400000L)))
                    .withNamespace(Namespace.builder("http://purl.org/dc/elements/1.1/").withPrefix("dc").build())
                    .addAttribute(Attribute.builder("format", "yyyy-MM-dd'T'HH:mm:ss'Z'")
                        .withNamespace(Namespace.builder("http://date-formats.com").withPrefix("df").build()).build())
                    .build()
            )
            .addExtensionElement(ExtensionElements.simpleElement("itemsPerPage", String.valueOf(25))
                .withNamespace(Namespace.builder("http://a9.com/-/spec/opensearch/1.1/").withPrefix("opensearch").build())
                .build()
            )
            .addExtensionElement(ExtensionElements.simpleElement("totalResults", String.valueOf(2))
                .withNamespace(Namespace.builder("http://a9.com/-/spec/opensearch/1.1/").withPrefix("opensearch").build())
                .build()
            )
            .addExtensionElement(ExtensionElements.simpleElement("startIndex", String.valueOf(1))
                .withNamespace(Namespace.builder("http://a9.com/-/spec/opensearch/1.1/").withPrefix("opensearch").build())
                .build()
            )
            .addEntry(
                Entry.builder()
                    .withTitle("SINTROM 4 mg cp quadriséc")
                    .addLink(Link.builder("/rest/api/product/15070").withRel(alternate).withType("application/atom+xml").build())
                    .addLink(Link.builder("/rest/api/product/15070/packages").withRel(related).withType("application/atom+xml").withTitle("PACKAGES").build())
                    .addLink(Link.builder("/rest/api/product/15070/documents").withRel(related).withType("application/atom+xml").withTitle("DOCUMENTS").build())
                    .addLink(Link.builder("/rest/api/product/15070/documents/opt").withRel(related).withType("application/atom+xml").withTitle("OPT_DOCUMENT").build())
                    .addCategory(Category.builder("PRODUCT").build())
                    .withAuthor(Author.builder("VIDAL").build())
                    .withId("vidal://product/15070")
                    .withUpdateDate(new Date(1329350400000L))
                    .withSummary(Summary.builder().withValue("SINTROM 4 mg cp quadriséc").withType("text").build())
                    .addExtensionElement(
                        ExtensionElements.simpleElement("id", String.valueOf(15070))
                            .withNamespace(VIDAL_NAMESPACE)
                            .build()
                    )
                    .build()
            ).addEntry(
                Entry.builder()
                    .withTitle("SNAKE OIL 1 mg")
                    .addLink(Link.builder("/rest/api/product/42").withRel(alternate).withType("application/atom+xml").build())
                    .addLink(Link.builder("/rest/api/product/42/packages").withRel(related).withType("application/atom+xml").withTitle("PACKAGES").build())
                    .addLink(Link.builder("/rest/api/product/42/documents").withRel(related).withType("application/atom+xml").withTitle("DOCUMENTS").build())
                    .addLink(Link.builder("/rest/api/product/42/documents/opt").withRel(related).withType("application/atom+xml").withTitle("OPT_DOCUMENT").build())
                    .addCategory(Category.builder("PRODUCT").build())
                    .withAuthor(Author.builder("VIDAL").build())
                    .withId("vidal://product/42")
                    .withUpdateDate(new Date(1329350400000L)) // Thursday 16 February 2012 00:00:00
                    .withSummary(Summary.builder().withValue("SNAKE OIL 1 mg").withType("text").build())
                    .addExtensionElement(ExtensionElements.simpleElement("id", String.valueOf(42))
                        .withNamespace(VIDAL_NAMESPACE)
                        .build())
                    .addExtensionElement(ExtensionElements.structuredElement("dosages", ExtensionElements.structuredElement("dosage", ExtensionElements.simpleElement("dose", "10.0").withNamespace(VIDAL_NAMESPACE).build())
                        .addChild(ExtensionElements.simpleElement("unitId", "129").withNamespace(VIDAL_NAMESPACE).build())
                        .withNamespace(VIDAL_NAMESPACE)
                        .build())
                        .withNamespace(VIDAL_NAMESPACE)
                        .build()
                    ).build()
            );

        assertXmlEquivalent("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<feed xmlns=\"http://www.w3.org/2005/Atom\">\n" +
                "    <title>Search Products - Query :sintrom</title>\n" +
                "    <link\n" +
                "        href=\"/rest/api/products?q=sintrom&amp;amp;start-page=1&amp;amp;page-size=25\"\n" +
                "        rel=\"self\" type=\"application/atom+xml\"/>\n" +
                "    <id>Heidi</id>\n" +
                "    <updated>2012-02-16T00:00:00Z</updated>\n" +
                "    <dc:date df:format=\"yyyy-MM-dd'T'HH:mm:ss'Z'\"\n" +
                "             xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:df=\"http://date-formats.com\">2012-02-16T01:00:00Z</dc:date>\n" +
                "    <opensearch:itemsPerPage xmlns:opensearch=\"http://a9.com/-/spec/opensearch/1.1/\">25</opensearch:itemsPerPage>\n" +
                "    <opensearch:totalResults xmlns:opensearch=\"http://a9.com/-/spec/opensearch/1.1/\">2</opensearch:totalResults>\n" +
                "    <opensearch:startIndex xmlns:opensearch=\"http://a9.com/-/spec/opensearch/1.1/\">1</opensearch:startIndex>\n" +
                "    <entry>\n" +
                "        <title>SINTROM 4 mg cp quadriséc</title>\n" +
                "        <link href=\"/rest/api/product/15070\" rel=\"alternate\" type=\"application/atom+xml\"/>\n" +
                "        <link href=\"/rest/api/product/15070/packages\" rel=\"related\"\n" +
                "              title=\"PACKAGES\" type=\"application/atom+xml\"/>\n" +
                "        <link href=\"/rest/api/product/15070/documents\" rel=\"related\"\n" +
                "              title=\"DOCUMENTS\" type=\"application/atom+xml\"/>\n" +
                "        <link href=\"/rest/api/product/15070/documents/opt\" rel=\"related\"\n" +
                "              title=\"OPT_DOCUMENT\" type=\"application/atom+xml\"/>\n" +
                "        <category term=\"PRODUCT\"/>\n" +
                "        <author>\n" +
                "            <name>VIDAL</name>\n" +
                "        </author>\n" +
                "        <id>vidal://product/15070</id>\n" +
                "        <updated>2012-02-16T00:00:00Z</updated>\n" +
                "        <summary type=\"text\">SINTROM 4 mg cp quadriséc</summary>\n" +
                "        <content/>\n" +
                "        <vidal:id xmlns:vidal=\"http://api.vidal.net/-/spec/vidal-api/1.0/\">15070</vidal:id>\n" +
                "    </entry>\n" +
                "    <entry>\n" +
                "        <title>SNAKE OIL 1 mg</title>\n" +
                "        <link href=\"/rest/api/product/42\" rel=\"alternate\" type=\"application/atom+xml\"/>\n" +
                "        <link href=\"/rest/api/product/42/packages\" rel=\"related\"\n" +
                "              title=\"PACKAGES\" type=\"application/atom+xml\"/>\n" +
                "        <link href=\"/rest/api/product/42/documents\" rel=\"related\"\n" +
                "              title=\"DOCUMENTS\" type=\"application/atom+xml\"/>\n" +
                "        <link href=\"/rest/api/product/42/documents/opt\" rel=\"related\"\n" +
                "              title=\"OPT_DOCUMENT\" type=\"application/atom+xml\"/>\n" +
                "        <category term=\"PRODUCT\"/>\n" +
                "        <author>\n" +
                "            <name>VIDAL</name>\n" +
                "        </author>\n" +
                "        <id>vidal://product/42</id>\n" +
                "        <updated>2012-02-16T00:00:00Z</updated>\n" +
                "        <summary type=\"text\">SNAKE OIL 1 mg</summary>\n" +
                "        <content/>\n" +
                "        <vidal:id xmlns:vidal=\"http://api.vidal.net/-/spec/vidal-api/1.0/\">42</vidal:id>\n" +
                "        <vidal:dosages xmlns:vidal=\"http://api.vidal.net/-/spec/vidal-api/1.0/\">\n" +
                "            <vidal:dosage>\n" +
                "                <vidal:dose>10.0</vidal:dose>\n" +
                "                <vidal:unitId>129</vidal:unitId>\n" +
                "            </vidal:dosage>\n" +
                "        </vidal:dosages>\n" +
                "    </entry>\n" +
                "</feed>",
            write(builder.build()));
    }


    @Test
    public void marshals_custom_entry_attributes() throws XMLStreamException {
        Feed feed = Feed.builder()
            .withId("Heidi")
            .withTitle("Search Products - Query :sintrom")
            .addLink(Link.builder("/rest/api/products?q=sintrom&amp;start-page=1&amp;page-size=25").withRel(self).withType("application/atom+xml").build())
            .withUpdateDate(new Date(1329350400000L)) // Thursday 16 February 2012 00:00:00
            .addEntry(
                Entry.builder()
                    .withTitle("SINTROM 4 mg cp quadriséc")
                    .addLink(Link.builder("/rest/api/product/15070").withRel(alternate).withType("application/atom+xml").build())
                    .addCategory(Category.builder("PRODUCT").build())
                    .addCategory(Category.builder("PACK").build())
                    .withAuthor(Author.builder("VIDAL").build())
                    .withId("vidal://product/15070")
                    .withUpdateDate(new Date(1329350400000L)) // Thursday 16 February 2012 00:00:00
                    .addAttribute(Attribute.builder("type", "PRODUCT,PACK")
                        .withNamespace(VIDAL_NAMESPACE)
                        .build()
                    )
                    .withSummary(Summary.builder().withValue("SINTROM 4 mg cp quadriséc").withType("text").build())
                    .addExtensionElement(
                        ExtensionElements.simpleElement("id", String.valueOf(15070))
                            .withNamespace(VIDAL_NAMESPACE)
                            .build()
                    )
                    .build()
            )
            .build();

        assertXmlEquivalent("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<feed xmlns=\"http://www.w3.org/2005/Atom\">\n" +
                "    <title>Search Products - Query :sintrom</title>\n" +
                "    <link\n" +
                "        href=\"/rest/api/products?q=sintrom&amp;amp;start-page=1&amp;amp;page-size=25\"\n" +
                "        rel=\"self\" type=\"application/atom+xml\"/>\n" +
                "    <id>Heidi</id>\n" +
                "    <updated>2012-02-16T00:00:00Z</updated>\n" +
                "    <entry vidal:type=\"PRODUCT,PACK\" xmlns:vidal=\"http://api.vidal.net/-/spec/vidal-api/1.0/\">\n" +
                "        <title>SINTROM 4 mg cp quadriséc</title>\n" +
                "        <link href=\"/rest/api/product/15070\" rel=\"alternate\" type=\"application/atom+xml\"/>\n" +
                "        <category term=\"PRODUCT\"/>\n" +
                "        <category term=\"PACK\"/>\n" +
                "        <author>\n" +
                "            <name>VIDAL</name>\n" +
                "        </author>\n" +
                "        <id>vidal://product/15070</id>\n" +
                "        <updated>2012-02-16T00:00:00Z</updated>\n" +
                "        <summary type=\"text\">SINTROM 4 mg cp quadriséc</summary>\n" +
                "        <content/>\n" +
                "        <vidal:id>15070</vidal:id>\n" +
                "    </entry>\n" +
                "</feed>",
            write(feed));
    }

    @Test
    public void marshals_structured_extension_element_with_attribute() throws XMLStreamException {
        Feed.Builder builder = Feed.builder()
            .withId("Heidi")
            .withTitle("Search Products - Query :sintrom")
            .addLink(Link.builder("/rest/api/products?q=sintrom&amp;start-page=1&amp;page-size=25").withRel(self).withType("application/atom+xml").build())
            .withUpdateDate(new Date(1329350400000L)) // Thursday 16 February 2012 00:00:00

            .addExtensionElement(
                ExtensionElements.structuredElement("structured",
                    Attribute.builder("type", "PRODUCT,PACK")
                        .withNamespace(VIDAL_NAMESPACE)
                        .build())
                    .withNamespace(VIDAL_NAMESPACE)
                    .build()
            );

        assertXmlEquivalent("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<feed xmlns=\"http://www.w3.org/2005/Atom\">\n" +
                "    <title>Search Products - Query :sintrom</title>\n" +
                "    <link\n" +
                "        href=\"/rest/api/products?q=sintrom&amp;amp;start-page=1&amp;amp;page-size=25\"\n" +
                "        rel=\"self\" type=\"application/atom+xml\"/>\n" +
                "    <id>Heidi</id>\n" +
                "    <updated>2012-02-16T00:00:00Z</updated>\n" +
                "    <vidal:structured vidal:type=\"PRODUCT,PACK\" xmlns:vidal=\"http://api.vidal.net/-/spec/vidal-api/1.0/\"/>\n" +
                "</feed>\n",
            write(builder.build()));
    }

    @Test
    public void marshals_structured_extension_element_with_child() throws XMLStreamException {
        Feed.Builder builder = Feed.builder()
            .withId("Heidi")
            .withTitle("Search Products - Query :sintrom")
            .addLink(Link.builder("/rest/api/products?q=sintrom&amp;start-page=1&amp;page-size=25").withRel(self).withType("application/atom+xml").build())
            .withUpdateDate(new Date(1329350400000L)) // Thursday 16 February 2012 00:00:00

            .addExtensionElement(
                ExtensionElements.structuredElement("structured", ExtensionElements.simpleElement("child", "child element content")
                    .withNamespace(VIDAL_NAMESPACE)
                    .build())
                    .withNamespace(VIDAL_NAMESPACE)
                    .build()
            );

        assertXmlEquivalent("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<feed xmlns=\"http://www.w3.org/2005/Atom\">\n" +
                "    <title>Search Products - Query :sintrom</title>\n" +
                "    <link\n" +
                "        href=\"/rest/api/products?q=sintrom&amp;amp;start-page=1&amp;amp;page-size=25\"\n" +
                "        rel=\"self\" type=\"application/atom+xml\"/>\n" +
                "    <id>Heidi</id>\n" +
                "    <updated>2012-02-16T00:00:00Z</updated>\n" +
                "    <vidal:structured xmlns:vidal=\"http://api.vidal.net/-/spec/vidal-api/1.0/\">\n" +
                "            <vidal:child>child element content</vidal:child>\n" +
                "    </vidal:structured>\n" +
                "</feed>\n",
            write(builder.build()));
    }

    @Test
    public void marshals_structured_extension_element_with_children() throws XMLStreamException {
        ExtensionElement child2 = ExtensionElements.simpleElement("child2", "Child content2")
            .withNamespace(VIDAL_NAMESPACE)
            .build();
        ExtensionElement child1 = ExtensionElements.simpleElement("child1", "Child content1")
            .withNamespace(VIDAL_NAMESPACE)
            .build();
        ExtensionElement child3 = ExtensionElements.simpleElement("child3", "Child content3")
            .withNamespace(VIDAL_NAMESPACE)
            .build();

        Feed.Builder builder = Feed.builder()
            .withId("Heidi")
            .withTitle("Search Products - Query :sintrom")
            .addLink(Link.builder("/rest/api/products?q=sintrom&amp;start-page=1&amp;page-size=25").withRel(self).withType("application/atom+xml").build())
            .withUpdateDate(new Date(1329350400000L)) // Thursday 16 February 2012 00:00:00

            .addExtensionElement(
                ExtensionElements.structuredElement("structured", child1)
                    .addChild(child2)
                    .addChildren(Arrays.asList(child2, child3))
                    .withNamespace(VIDAL_NAMESPACE)
                    .build()
            );

        assertXmlEquivalent("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<feed xmlns=\"http://www.w3.org/2005/Atom\">\n" +
                "    <title>Search Products - Query :sintrom</title>\n" +
                "    <link\n" +
                "        href=\"/rest/api/products?q=sintrom&amp;amp;start-page=1&amp;amp;page-size=25\"\n" +
                "        rel=\"self\" type=\"application/atom+xml\"/>\n" +
                "    <id>Heidi</id>\n" +
                "    <updated>2012-02-16T00:00:00Z</updated>\n" +
                "    <vidal:structured xmlns:vidal=\"http://api.vidal.net/-/spec/vidal-api/1.0/\">\n" +
                "        <vidal:child1>Child content1</vidal:child1>\n" +
                "        <vidal:child2>Child content2</vidal:child2>\n" +
                "        <vidal:child3>Child content3</vidal:child3>\n" +
                "    </vidal:structured>\n" +
                "</feed>\n",
            write(builder.build()));
    }

    @Test
    public void marshals_structured_extension_element_with_nested_children() throws XMLStreamException {
        ExtensionElement dosage = ExtensionElements.structuredElement("dosage",
            ExtensionElements.simpleElement("dose", "1000")
                .withNamespace(VIDAL_NAMESPACE)
                .build())
            .withNamespace(VIDAL_NAMESPACE)
            .build();

        ExtensionElement secondDosage = ExtensionElements.structuredElement("dosage",
            ExtensionElements.simpleElement("dose", "10.0")
                .withNamespace(VIDAL_NAMESPACE)
                .build())
            .addChild(ExtensionElements.simpleElement("unitId", "129")
                .withNamespace(VIDAL_NAMESPACE)
                .build())
            .addChild(ExtensionElements.structuredElement("interval", ExtensionElements.simpleElement("min", "2")
                .withNamespace(VIDAL_NAMESPACE)
                .build())
                .addChild(ExtensionElements.simpleElement("max", "6")
                    .withNamespace(VIDAL_NAMESPACE)
                    .build())
                .addChild(ExtensionElements.simpleElement("unitId", "41")
                    .withNamespace(VIDAL_NAMESPACE)
                    .build())
                .withNamespace(VIDAL_NAMESPACE)
                .build())
            .withNamespace(VIDAL_NAMESPACE)
            .build();


        Feed.Builder builder = Feed.builder()
            .withId("Heidi")
            .withTitle("Search Products - Query :sintrom")
            .addLink(Link.builder("/rest/api/products?q=sintrom&amp;start-page=1&amp;page-size=25").withRel(self).withType("application/atom+xml").build())
            .withUpdateDate(new Date(1329350400000L)) // Thursday 16 February 2012 00:00:00

            .addExtensionElement(
                ExtensionElements.structuredElement("dosages", dosage)
                    .addChild(secondDosage)
                    .withNamespace(VIDAL_NAMESPACE)
                    .build()
            );

        assertXmlEquivalent("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<feed xmlns=\"http://www.w3.org/2005/Atom\">\n" +
                "    <title>Search Products - Query :sintrom</title>\n" +
                "    <link\n" +
                "        href=\"/rest/api/products?q=sintrom&amp;amp;start-page=1&amp;amp;page-size=25\"\n" +
                "        rel=\"self\" type=\"application/atom+xml\"/>\n" +
                "    <id>Heidi</id>\n" +
                "    <updated>2012-02-16T00:00:00Z</updated>\n" +
                "    <vidal:dosages xmlns:vidal=\"http://api.vidal.net/-/spec/vidal-api/1.0/\">\n" +
                "        <vidal:dosage>\n" +
                "            <vidal:dose>1000</vidal:dose>\n" +
                "        </vidal:dosage>\n" +
                "        <vidal:dosage>\n" +
                "            <vidal:dose>10.0</vidal:dose>\n" +
                "            <vidal:unitId>129</vidal:unitId>\n" +
                "            <vidal:interval>\n" +
                "                <vidal:min>2</vidal:min>\n" +
                "                <vidal:max>6</vidal:max>\n" +
                "                <vidal:unitId>41</vidal:unitId>\n" +
                "            </vidal:interval>\n" +
                "        </vidal:dosage>\n" +
                "    </vidal:dosages>\n" +
                "</feed>\n",
            write(builder.build()));
    }

    @Test
    public void can_marshall_an_entry() throws XMLStreamException {
        Entry.Builder entry = Entry.builder()
              .addLink(Link.builder("http://example.org/2003/12/13/atom03").build())
              .withTitle("Atom is not what you think")
              .withId("urn:uuid:1225c695-cfb8-4ebb-aaaa-80da344efa6a")
              .withPublishedDate(new Date(223948800000L)) // Saturday 5 February 1977 00:00:00
              .withUpdateDate(new Date(512697600000L)) // Tuesday 1 April 1986 00:00:00
              .withSummary(Summary.builder().withValue("April's fool!").build());

        assertXmlEquivalent("<?xml version=\"1.0\" encoding=\"UTF-8\"?><entry xmlns=\"http://www.w3.org/2005/Atom\">\n" +
                  "        <title>Atom is not what you think</title>\n" +
                  "        <link href=\"http://example.org/2003/12/13/atom03\"/>\n" +
                  "        <id>urn:uuid:1225c695-cfb8-4ebb-aaaa-80da344efa6a</id>\n" +
                  "        <published>1977-02-05T00:00:00Z</published>\n" +
                  "        <updated>1986-04-01T00:00:00Z</updated>\n" +
                  "        <summary>April's fool!</summary>\n" +
                  "        <content/>\n" +
                  "    </entry>",
            write(entry.build()));
    }

    @Test
    public void writes_extension_elements_byte_for_byte() throws XMLStreamException {
        Feed feed = Feed.builder()
            .withId("id")
            .addLink(Link.builder("/feed").build())
            .withTitle("title")
            .withUpdateDate(new Date(0))
            .addExtensionElement(simpleElement("plain", "no namespace").build())
            .addExtensionElement(simpleElement("empty", "").withNamespace(A).build())
            .addExtensionElement(simpleElement("prefixed", "text <&>").withNamespace(B).build())
            .addExtensionElement(simpleElement("escaped", "<&>\"'").withNamespace(A)
                .addAttribute(Attribute.builder("attr", "<&>\"'").build())
                .build())
            .addExtensionElement(simpleElement("attributes", "v").withNamespace(A)
                .addAttribute(Attribute.builder("plain", "p").build())
                .addAttribute(Attribute.builder("same", "s").withNamespace(A).build())
                .addAttribute(Attribute.builder("other", "o").withNamespace(B).build())
                .build())
            .addExtensionElement(structuredElement("onlyAttribute", Attribute.builder("k", "v").build()).withNamespace(B).build())
            .addExtensionElement(simpleElement("atomPrefixed", "6").withNamespace(ATOM).build())
            .addEntry(Entry.builder()
                .withId("entry")
                .addLink(Link.builder("/entry").build())
                .withTitle("entry")
                .withUpdateDate(new Date(0))
                .addExtensionElement(structuredElement("tree", simpleElement("leaf", "1").withNamespace(A).build())
                    .addChild(simpleElement("foreign", "2").withNamespace(B)
                        .addAttribute(Attribute.builder("x", "y").withNamespace(A).build())
                        .build())
                    .addChild(simpleElement("bare", "3").build())
                    .addChild(structuredElement("branch", simpleElement("deep", "4").withNamespace(A).build())
                        .withNamespace(A)
                        .addAttribute(Attribute.builder("level", "2").build())
                        .build())
                    .withNamespace(A)
                    .build())
                .addExtensionElement(structuredElement("noNamespace", simpleElement("child", "5").build()).build())
                .build())
            .build();

        assertXmlEquivalent(EXPECTED, write(feed));
        assertXmlEquivalent(EXPECTED, write(feed));
    }

    @Test
    public void writes_namespace_without_prefix_as_default_namespace() throws XMLStreamException {
        Namespace unprefixed = Namespace.builder("http://unprefixed.example/").build();
        Feed feed = Feed.builder()
            .withId("id")
            .addLink(Link.builder("/feed").build())
            .withTitle("title")
            .withUpdateDate(new Date(0))
            .addExtensionElement(simpleElement("simple", "1").withNamespace(unprefixed).build())
            .addExtensionElement(structuredElement("tree", simpleElement("leaf", "2").withNamespace(unprefixed).build())
                .addChild(simpleElement("bare", "3").build())
                .withNamespace(unprefixed)
                .build())
            .build();

        assertXmlEquivalent("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n" +
            "<feed xmlns=\"http://www.w3.org/2005/Atom\">\n" +
            "    <title>title</title>\n" +
            "    <link href=\"/feed\"/>\n" +
            "    <id>id</id>\n" +
            "    <updated>1970-01-01T00:00:00Z</updated>\n" +
            "    <simple xmlns=\"http://unprefixed.example/\">1</simple>\n" +
            "    <tree xmlns=\"http://unprefixed.example/\">\n" +
            "        <leaf>2</leaf>\n" +
            "        <bare xmlns=\"\">3</bare>\n" +
            "    </tree>\n" +
            "</feed>\n", write(feed));
    }

    @Test
    public void writes_simple_element_with_empty_prefix_as_default_namespace() throws XMLStreamException {
        Namespace empty = Namespace.builder("http://empty.example/").withPrefix("").build();

        assertXmlEquivalent(FEED_HEAD +
            "    <simple xmlns=\"http://empty.example/\">1</simple>\n" +
            "</feed>\n", write(feedWith(simpleElement("simple", "1").withNamespace(empty).build())));
    }

    @Test
    public void writes_structured_element_without_its_null_child() throws XMLStreamException {
        assertXmlEquivalent(FEED_HEAD +
            "    <a:tree xmlns:a=\"http://a.example/\">\n" +
            "        <a:leaf>1</a:leaf>\n" +
            "    </a:tree>\n" +
            "</feed>\n", write(feedWith(structuredElement("tree", simpleElement("leaf", "1").withNamespace(A).build())
            .addChild(null)
            .withNamespace(A)
            .build())));
    }

    @Test
    public void writes_attribute_namespace_without_prefix_outside_xmlns() throws XMLStreamException {
        Namespace unprefixed = Namespace.builder("http://unprefixed.example/").build();

        assertXmlEquivalent(FEED_HEAD +
            "    <a:simple null:k=\"v\" xmlns:a=\"http://a.example/\" xmlns:null=\"http://unprefixed.example/\">1</a:simple>\n" +
            "</feed>\n", write(feedWith(simpleElement("simple", "1").withNamespace(A)
            .addAttribute(Attribute.builder("k", "v").withNamespace(unprefixed).build())
            .build())));
    }

    @Test
    public void refuses_attribute_prefix_bound_by_its_element_to_another_namespace() {
        Namespace otherA = Namespace.builder("http://a2.example/").withPrefix("a").build();
        Feed feed = feedWith(simpleElement("s", "1").withNamespace(A)
            .addAttribute(Attribute.builder("k", "v").withNamespace(otherA).build())
            .build());

        assertThatThrownBy(() -> write(feed)).isInstanceOf(XMLStreamException.class);
    }

    @Test
    public void refuses_attribute_prefix_its_element_inherits_for_another_namespace() {
        Namespace otherA = Namespace.builder("http://a2.example/").withPrefix("a").build();
        Feed feed = feedWith(structuredElement("tree", simpleElement("leaf", "1").withNamespace(A)
                .addAttribute(Attribute.builder("k", "v").withNamespace(otherA).build())
                .build())
            .withNamespace(A)
            .build());

        assertThatThrownBy(() -> write(feed)).isInstanceOf(XMLStreamException.class);
    }

    @Test
    public void refuses_two_unprefixed_attribute_namespaces_on_one_element() {
        Feed feed = feedWith(structuredElement("t", Attribute.builder("k", "v")
                .withNamespace(Namespace.builder("http://u1.example/").build()).build())
            .addAttribute(Attribute.builder("m", "v").withNamespace(Namespace.builder("http://u2.example/").build()).build())
            .withNamespace(A)
            .build());

        assertThatThrownBy(() -> write(feed)).isInstanceOf(XMLStreamException.class);
    }

    @Test
    public void refuses_xmlns_namespace_attribute_not_named_xmlns() {
        Namespace xmlns = Namespace.builder("http://www.w3.org/2000/xmlns/").build();
        Feed feed = feedWith(structuredElement("tree", simpleElement("leaf", "1").build())
            .withNamespace(A)
            .addAttribute(Attribute.builder("foo", "http://x/").withNamespace(xmlns).build())
            .build());

        assertThatThrownBy(() -> write(feed)).isInstanceOf(XMLStreamException.class);
    }

    @Test
    public void writes_back_read_extension_elements_byte_for_byte() throws XMLStreamException {
        XMLInputFactory factory = new WstxInputFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        Object read = AtomWoodstox.read(factory.createXMLStreamReader(new StringReader(
            "<feed xmlns=\"http://www.w3.org/2005/Atom\" xmlns:a=\"http://a.example/\">" +
                "<id>id</id><title>title</title><updated>1970-01-01T00:00:00Z</updated>" +
                "<a:tree a:k=\"v\" plain=\"p\"><a:leaf>1</a:leaf><b:leaf xmlns:b=\"http://b.example/\">2</b:leaf></a:tree>" +
                "</feed>")));

        assertXmlEquivalent(EXPECTED_READ, write(read));
    }

    private static Feed feedWith(ExtensionElement element) {
        return Feed.builder()
            .withId("id")
            .addLink(Link.builder("/feed").build())
            .withTitle("title")
            .withUpdateDate(new Date(0))
            .addExtensionElement(element)
            .build();
    }

    private static final String FEED_HEAD = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n" +
        "<feed xmlns=\"http://www.w3.org/2005/Atom\">\n" +
        "    <title>title</title>\n" +
        "    <link href=\"/feed\"/>\n" +
        "    <id>id</id>\n" +
        "    <updated>1970-01-01T00:00:00Z</updated>\n";

    private static final String EXPECTED = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n" +
        "<feed xmlns=\"http://www.w3.org/2005/Atom\">\n" +
        "    <title>title</title>\n" +
        "    <link href=\"/feed\"/>\n" +
        "    <id>id</id>\n" +
        "    <updated>1970-01-01T00:00:00Z</updated>\n" +
        "    <plain xmlns=\"\" xmlns:ns2=\"http://www.w3.org/2005/Atom\">no namespace</plain>\n" +
        "    <a:empty xmlns:a=\"http://a.example/\"/>\n" +
        "    <b:prefixed xmlns:b=\"http://b.example/\">text &lt;&amp;&gt;</b:prefixed>\n" +
        "    <a:escaped attr=\"&lt;&amp;&gt;&quot;'\" xmlns:a=\"http://a.example/\">&lt;&amp;&gt;\"'</a:escaped>\n" +
        "    <a:attributes a:same=\"s\" b:other=\"o\" plain=\"p\" xmlns:a=\"http://a.example/\" xmlns:b=\"http://b.example/\">v</a:attributes>\n" +
        "    <b:onlyAttribute k=\"v\" xmlns:b=\"http://b.example/\"/>\n" +
        "    <atom:atomPrefixed xmlns:atom=\"http://www.w3.org/2005/Atom\">6</atom:atomPrefixed>\n" +
        "    <entry>\n" +
        "        <title>entry</title>\n" +
        "        <link href=\"/entry\"/>\n" +
        "        <id>entry</id>\n" +
        "        <updated>1970-01-01T00:00:00Z</updated>\n" +
        "        <content/>\n" +
        "        <a:tree xmlns:a=\"http://a.example/\">\n" +
        "            <a:leaf>1</a:leaf>\n" +
        "            <b:foreign a:x=\"y\" xmlns:b=\"http://b.example/\">2</b:foreign>\n" +
        "            <bare xmlns=\"\" xmlns:ns3=\"http://www.w3.org/2005/Atom\">3</bare>\n" +
        "            <a:branch level=\"2\">\n" +
        "                <a:deep>4</a:deep>\n" +
        "            </a:branch>\n" +
        "        </a:tree>\n" +
        "        <noNamespace xmlns=\"\" xmlns:ns2=\"http://www.w3.org/2005/Atom\">\n" +
        "            <child>5</child>\n" +
        "        </noNamespace>\n" +
        "    </entry>\n" +
        "</feed>\n";

    private static final String EXPECTED_READ = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n" +
        "<feed xmlns=\"http://www.w3.org/2005/Atom\">\n" +
        "    <title>title</title>\n" +
        "    <id>id</id>\n" +
        "    <updated>1970-01-01T00:00:00Z</updated>\n" +
        "    <a:tree a:k=\"v\" plain=\"p\" xmlns:a=\"http://a.example/\">\n" +
        "        <a:leaf>1</a:leaf>\n" +
        "        <b:leaf xmlns:b=\"http://b.example/\">2</b:leaf>\n" +
        "    </a:tree>\n" +
        "</feed>\n";
}

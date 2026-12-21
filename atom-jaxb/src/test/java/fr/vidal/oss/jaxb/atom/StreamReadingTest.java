package fr.vidal.oss.jaxb.atom;

import fr.vidal.oss.jaxb.atom.core.AtomJaxb;
import fr.vidal.oss.jaxb.atom.core.Entry;
import fr.vidal.oss.jaxb.atom.core.ExtensionElement;
import fr.vidal.oss.jaxb.atom.core.Feed;

import static java.util.TimeZone.getTimeZone;
import static org.assertj.core.api.Assertions.assertThat;

import jakarta.xml.bind.JAXBContext;
import java.io.StringReader;
import java.util.TimeZone;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamReader;
import org.junit.Before;
import org.junit.Test;
import org.xml.sax.InputSource;

// AtomJaxb.unmarshal reads extension elements from StAX: it must read what an
// Unmarshaller of the same context reads through DOM, attribute order included.
public class StreamReadingTest {

    //language=XML
    private static final String EDGE_CASES = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
        "<feed xmlns=\"http://www.w3.org/2005/Atom\" xmlns:x=\"urn:x\">\n" +
        "    <title>t</title>\n" +
        "    <x:empty/>\n" +
        "    <x:blank>   </x:blank>\n" +
        "    <x:mixed>before<x:child>c</x:child>after</x:mixed>\n" +
        "    <x:cdata><![CDATA[<raw> & ]]>text</x:cdata>\n" +
        "    <x:commented>a<!-- c -->b<?pi data?>c</x:commented>\n" +
        "    <x:attributes z=\"1\" x:b=\"2\" a=\"3\" xmlns:y=\"urn:y\" y:c=\"4\"/>\n" +
        "    <x:redeclared xmlns:x=\"urn:x\"><x:same xmlns:x=\"urn:x\">s</x:same><x:other xmlns:x=\"urn:other\"><x:inner xmlns:x=\"urn:x\">i</x:inner></x:other></x:redeclared>\n" +
        "    <default xmlns=\"urn:default\"><child>c</child></default>\n" +
        "    <x:undeclared xmlns=\"\">u</x:undeclared>\n" +
        "    <x:outer xmlns=\"urn:default\"><x:inner xmlns=\"\">i</x:inner></x:outer>\n" +
        "    <plain xmlns=\"\">dropped</plain>\n" +
        "    <x:holder><plain xmlns=\"\">dropped</plain></x:holder>\n" +
        "    <rights>unknown atom element</rights>\n" +
        "    <entry>\n" +
        "        <id>e</id>\n" +
        "        <updated>2023-10-15T14:30:00Z</updated>\n" +
        "        <x:before>b</x:before>\n" +
        "        <entry><id>nested</id></entry>\n" +
        "        <author><name>n</name><x:ignored>i</x:ignored></author>\n" +
        "        <x:after>&lt;escaped&gt;</x:after>\n" +
        "    </entry>\n" +
        "    <x:afterEntries>last</x:afterEntries>\n" +
        "</feed>";

    //language=XML
    private static final String PREFIXED = "<a:feed xmlns:a=\"http://www.w3.org/2005/Atom\" xmlns:x=\"urn:x\">" +
        "<a:id>p</a:id><plain>dropped</plain><x:outer><x:inner xmlns=\"\">i</x:inner></x:outer></a:feed>";

    //language=XML
    private static final String ENTRY = "<entry xmlns=\"http://www.w3.org/2005/Atom\" xmlns:x=\"urn:x\">" +
        "<id>root</id><x:value a=\"b\">v</x:value></entry>";

    //language=XML
    private static final String EVERY_MAPPED_CHILD = "<feed xmlns=\"http://www.w3.org/2005/Atom\" xmlns:x=\"urn:x\">" +
        "<title>ft</title><subtitle>fs</subtitle><id>fid</id><updated>2023-10-15T14:30:00Z</updated>" +
        "<link href=\"http://example.com/feed\" rel=\"self\"/>" +
        "<author><name>fa</name></author><contributor><name>fc</name></contributor>" +
        "<x:onFeed>f</x:onFeed>" +
        "<entry><title>et</title><summary type=\"text\">es</summary><category term=\"ec\"/>" +
        "<id>eid</id><published>2023-10-14T10:00:00Z</published><updated>2023-10-15T09:00:00Z</updated>" +
        "<author><name>ea</name></author><contributor><name>ecn</name></contributor>" +
        "<content type=\"text\">body</content><link href=\"http://example.com/entry\" rel=\"alternate\"/>" +
        "<x:onEntry>e</x:onEntry></entry></feed>";

    private JAXBContext context;
    private XMLInputFactory factory;

    @Before
    public void prepare() throws Exception {
        TimeZone.setDefault(getTimeZone("Europe/Paris"));
        context = AtomJaxb.newContext();
        factory = XMLInputFactory.newInstance();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
    }

    @Test
    public void reads_the_extension_elements_jaxb_reads() throws Exception {
        assertSameAsJaxb(ExtensionElementReadingTest.XML);
    }

    @Test
    public void reads_edge_cases_as_jaxb_does() throws Exception {
        Feed feed = assertSameAsJaxb(EDGE_CASES);

        assertThat(feed.getExtensionElements()).hasSize(12);
        assertThat(feed.getEntries()).singleElement().satisfies(entry -> assertThat(entry.getExtensionElements()).hasSize(3));
    }

    @Test
    public void reads_no_mapped_child_as_an_extension() throws Exception {
        Feed feed = assertSameAsJaxb(EVERY_MAPPED_CHILD);

        assertThat(feed.getExtensionElements()).extracting(ExtensionElement::tagName).containsExactly("onFeed");
        assertThat(feed.getEntries()).singleElement().satisfies(entry ->
            assertThat(entry.getExtensionElements()).extracting(ExtensionElement::tagName).containsExactly("onEntry"));
    }

    @Test
    public void reads_a_feed_without_default_namespace_as_jaxb_does() throws Exception {
        Feed feed = assertSameAsJaxb(PREFIXED);

        assertThat(feed.getExtensionElements()).hasSize(1);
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

        assertThat(AtomJaxb.unmarshal(context, feedReader)).isInstanceOf(Feed.class).hasToString(jaxb(xml.substring(3, xml.length() - 4)).toString());
        assertThat(AtomJaxb.unmarshal(context, entryReader)).isInstanceOf(Entry.class);
    }

    @Test
    public void reads_an_entry_as_root() throws Exception {
        Object read = AtomJaxb.unmarshal(context, factory.createXMLStreamReader(new StringReader(ENTRY)));
        Object expected = context.createUnmarshaller().unmarshal(new InputSource(new StringReader(ENTRY)));

        assertThat(read).isInstanceOf(Entry.class).hasToString(expected.toString());
        assertThat(((Entry) read).getExtensionElements()).hasSize(1);
    }

    @Test
    public void reads_from_a_reader_already_on_the_root_element() throws Exception {
        XMLStreamReader reader = factory.createXMLStreamReader(new StringReader(ExtensionElementReadingTest.XML));
        reader.nextTag();

        Object read = AtomJaxb.unmarshal(context, reader);

        assertThat(read).hasToString(jaxb(ExtensionElementReadingTest.XML).toString());
    }

    @Test
    public void drops_an_extension_holding_an_empty_nested_element_as_jaxb_does() throws Exception {
        String head = "<feed xmlns=\"http://www.w3.org/2005/Atom\" xmlns:x=\"urn:x\">";
        String[] bodies = {
            head + "<x:w><x:c/></x:w><x:ok>1</x:ok></feed>",
            head + "<x:w><x:c></x:c></x:w><x:ok>1</x:ok></feed>",
            head + "<x:w a=\"b\"><x:c/></x:w><x:ok>1</x:ok></feed>",
            head + "<x:w><x:c><!-- c --></x:c></x:w><x:ok>1</x:ok></feed>",
            head + "<x:w><x:c xmlns:x=\"urn:x\"/></x:w><x:ok>1</x:ok></feed>",
            head + "<x:w><feed><x:c/></feed></x:w><x:ok>1</x:ok></feed>",
            head + "<entry><x:w><x:c/></x:w><x:ok>1</x:ok></entry><x:ok>1</x:ok></feed>",
        };
        for (String xml : bodies) {
            Feed feed = assertSameAsJaxb(xml);

            assertThat(feed.getExtensionElements()).as(xml).hasSize(1);
        }
    }

    // toString lists every field and keeps the order attributes were read in.
    private Feed assertSameAsJaxb(String xml) throws Exception {
        Feed read = (Feed) AtomJaxb.unmarshal(context, factory.createXMLStreamReader(new StringReader(xml)));
        Feed expected = jaxb(xml);

        assertThat(read.getExtensionElements()).containsExactlyElementsOf(expected.getExtensionElements());
        assertThat(read).hasToString(expected.toString());
        return read;
    }

    private Feed jaxb(String xml) throws Exception {
        return (Feed) context.createUnmarshaller().unmarshal(new InputSource(new StringReader(xml)));
    }
}

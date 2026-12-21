package fr.vidal.oss.jaxb.atom;

import static fr.vidal.oss.jaxb.atom.core.ExtensionElements.simpleElement;
import static fr.vidal.oss.jaxb.atom.core.ExtensionElements.structuredElement;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import fr.vidal.oss.jaxb.atom.core.AtomJaxb;
import fr.vidal.oss.jaxb.atom.core.Attribute;
import fr.vidal.oss.jaxb.atom.core.Entry;
import fr.vidal.oss.jaxb.atom.core.ExtensionElement;
import fr.vidal.oss.jaxb.atom.core.Feed;
import fr.vidal.oss.jaxb.atom.core.Link;
import fr.vidal.oss.jaxb.atom.core.Namespace;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBElement;
import jakarta.xml.bind.MarshalException;
import jakarta.xml.bind.Marshaller;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import javax.xml.namespace.QName;
import org.junit.Test;
import org.w3c.dom.DOMException;

// Pins the exact bytes written for extension elements, prefixes and
// namespace declarations included, which isXmlEqualTo would let drift.
public class ExtensionElementWritingTest {

    private static final Namespace A = Namespace.builder("http://a.example/").withPrefix("a").build();
    private static final Namespace B = Namespace.builder("http://b.example/").withPrefix("b").build();
    private static final Namespace ATOM = Namespace.builder("http://www.w3.org/2005/Atom").withPrefix("atom").build();

    @Test
    public void writes_extension_elements_byte_for_byte() throws Exception {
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

        Marshaller marshaller = newMarshaller();
        assertThat(marshal(marshaller, feed)).isEqualTo(EXPECTED);
        assertThat(marshal(marshaller, feed)).as("same marshaller, second time").isEqualTo(EXPECTED);
    }

    @Test
    public void writes_namespace_without_prefix_as_default_namespace() throws Exception {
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

        assertThat(marshal(feed)).isEqualTo("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n" +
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
            "</feed>\n");
    }

    @Test
    public void writes_extension_element_subclass_of_the_caller_through_its_jaxb_element() throws Exception {
        Feed feed = Feed.builder()
            .withId("id")
            .addLink(Link.builder("/feed").build())
            .withTitle("title")
            .withUpdateDate(new Date(0))
            .addExtensionElement(new CustomElement("custom", "1"))
            .addExtensionElement(structuredElement("tree", new CustomElement("nested", "2")).withNamespace(A).build())
            .build();

        assertThat(marshal(feed)).isEqualTo("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n" +
            "<feed xmlns=\"http://www.w3.org/2005/Atom\">\n" +
            "    <title>title</title>\n" +
            "    <link href=\"/feed\"/>\n" +
            "    <id>id</id>\n" +
            "    <updated>1970-01-01T00:00:00Z</updated>\n" +
            "    <b:custom k=\"v\" xmlns:b=\"http://b.example/\">1</b:custom>\n" +
            "    <a:tree xmlns:a=\"http://a.example/\">\n" +
            "        <b:nested k=\"v\" xmlns:b=\"http://b.example/\">2</b:nested>\n" +
            "    </a:tree>\n" +
            "</feed>\n");
    }

    private static class CustomElement extends ExtensionElement {
        private final String tagName;
        private final String value;

        CustomElement(String tagName, String value) {
            this.tagName = tagName;
            this.value = value;
        }

        @Override
        public Namespace namespace() {
            return B;
        }

        @Override
        public String tagName() {
            return tagName;
        }

        @Override
        protected Collection<Attribute> attributes() {
            return Collections.singletonList(Attribute.builder("k", "v").build());
        }

        @Override
        protected JAXBElement toJAXBElement() {
            return new JAXBElement<>(new QName(B.uri(), tagName, B.prefix()), String.class, value);
        }
    }

    @Test
    public void writes_simple_element_with_empty_prefix_as_default_namespace() throws Exception {
        Namespace empty = Namespace.builder("http://empty.example/").withPrefix("").build();

        assertThat(marshal(feedWith(simpleElement("simple", "1").withNamespace(empty).build()))).isEqualTo(FEED_HEAD +
            "    <simple xmlns=\"http://empty.example/\">1</simple>\n" +
            "</feed>\n");
    }

    @Test
    public void writes_structured_element_without_its_null_child() throws Exception {
        assertThat(marshal(feedWith(structuredElement("tree", simpleElement("leaf", "1").withNamespace(A).build())
            .addChild(null)
            .withNamespace(A)
            .build()))).isEqualTo(FEED_HEAD +
            "    <a:tree xmlns:a=\"http://a.example/\">\n" +
            "        <a:leaf>1</a:leaf>\n" +
            "    </a:tree>\n" +
            "</feed>\n");
    }

    @Test
    public void writes_attribute_namespace_without_prefix_outside_xmlns() throws Exception {
        Namespace unprefixed = Namespace.builder("http://unprefixed.example/").build();

        assertThat(marshal(feedWith(simpleElement("simple", "1").withNamespace(A)
            .addAttribute(Attribute.builder("k", "v").withNamespace(unprefixed).build())
            .build()))).isEqualTo(FEED_HEAD +
            "    <a:simple null:k=\"v\" xmlns:a=\"http://a.example/\" xmlns:null=\"http://unprefixed.example/\">1</a:simple>\n" +
            "</feed>\n");
    }

    @Test
    public void refuses_xmlns_namespace_attribute_not_named_xmlns() throws Exception {
        Namespace xmlns = Namespace.builder("http://www.w3.org/2000/xmlns/").build();
        Feed feed = feedWith(structuredElement("tree", simpleElement("leaf", "1").build())
            .withNamespace(A)
            .addAttribute(Attribute.builder("foo", "http://x/").withNamespace(xmlns).build())
            .build());

        assertThatThrownBy(() -> marshal(feed))
            .isInstanceOf(MarshalException.class)
            .hasRootCauseInstanceOf(DOMException.class);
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

    @Test
    public void writes_back_read_extension_elements_byte_for_byte() throws Exception {
        JAXBContext context = AtomJaxb.newContext();
        Feed read = (Feed) context.createUnmarshaller().unmarshal(new StringReader(
            "<feed xmlns=\"http://www.w3.org/2005/Atom\" xmlns:a=\"http://a.example/\">" +
                "<id>id</id><title>title</title><updated>1970-01-01T00:00:00Z</updated>" +
                "<a:tree a:k=\"v\" plain=\"p\"><a:leaf>1</a:leaf><b:leaf xmlns:b=\"http://b.example/\">2</b:leaf></a:tree>" +
                "</feed>"));

        assertThat(marshal(read)).isEqualTo(EXPECTED_READ);
    }

    private static String marshal(Feed feed) throws Exception {
        return marshal(newMarshaller(), feed);
    }

    private static Marshaller newMarshaller() throws Exception {
        Marshaller marshaller = AtomJaxb.newContext().createMarshaller();
        marshaller.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, true);
        return marshaller;
    }

    private static String marshal(Marshaller marshaller, Feed feed) throws Exception {
        StringWriter writer = new StringWriter();
        marshaller.marshal(feed, writer);
        return writer.toString();
    }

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

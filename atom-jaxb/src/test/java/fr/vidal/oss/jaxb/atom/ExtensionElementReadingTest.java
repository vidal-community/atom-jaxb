package fr.vidal.oss.jaxb.atom;

import fr.vidal.oss.jaxb.atom.core.AtomJaxb;
import fr.vidal.oss.jaxb.atom.core.Attribute;
import fr.vidal.oss.jaxb.atom.core.Entry;
import fr.vidal.oss.jaxb.atom.core.ExtensionElement;
import fr.vidal.oss.jaxb.atom.core.ExtensionElements;
import fr.vidal.oss.jaxb.atom.core.Feed;
import fr.vidal.oss.jaxb.atom.core.Namespace;

import static java.util.TimeZone.getTimeZone;
import static org.assertj.core.api.Assertions.assertThat;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.Marshaller;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.Before;
import org.junit.Test;
import org.xml.sax.InputSource;

// Extension elements are read through ExtensionElementDomHandler: these tests pin
// what it reads to what the default W3CDomHandler used to read.
public class ExtensionElementReadingTest {

    private static final String FEED_URI = "http://example.org/feed-level/";
    private static final String ENTRY_URI = "http://example.org/entry-level/";
    private static final String ELEMENT_URI = "http://example.org/element-level/";
    private static final String SHADOW_URI = "http://example.org/shadow/";
    private static final Namespace F = Namespace.builder(FEED_URI).withPrefix("f").build();
    private static final Namespace N = Namespace.builder(ENTRY_URI).withPrefix("n").build();
    private static final Namespace E = Namespace.builder(ELEMENT_URI).withPrefix("e").build();
    private static final Namespace SHADOW = Namespace.builder(SHADOW_URI).withPrefix("f").build();
    private static final Attribute XMLNS_ATOM = Attribute.builder("xmlns", "http://www.w3.org/2005/Atom")
        .withNamespace(Namespace.builder("http://www.w3.org/2000/xmlns/").build()).build();

    //language=XML
    private static final String XML = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
        "<feed xmlns=\"http://www.w3.org/2005/Atom\" xmlns:f=\"" + FEED_URI + "\">\n" +
        "    <id>feed</id>\n" +
        "    <f:simple>feed value</f:simple>\n" +
        "    <f:tree f:kind=\"nested\" plain=\"yes\">\n" +
        "        <f:level1>\n" +
        "            <f:level2>\n" +
        "                <f:leaf>deep</f:leaf>\n" +
        "            </f:level2>\n" +
        "            <f:sibling>s</f:sibling>\n" +
        "        </f:level1>\n" +
        "    </f:tree>\n" +
        "    <e:own xmlns:e=\"" + ELEMENT_URI + "\" e:qualified=\"q\" unqualified=\"u\">own value</e:own>\n" +
        "    <entry xmlns:n=\"" + ENTRY_URI + "\">\n" +
        "        <id>entry-1</id>\n" +
        "        <n:simple n:attr=\"a\">entry value</n:simple>\n" +
        "        <n:tree>\n" +
        "            <n:branch plain=\"p\">\n" +
        "                <f:leaf>mixed prefixes</f:leaf>\n" +
        "            </n:branch>\n" +
        "        </n:tree>\n" +
        "        <f:fromFeed>inherited prefix</f:fromFeed>\n" +
        "        <e:own xmlns:e=\"" + ELEMENT_URI + "\">element level</e:own>\n" +
        "    </entry>\n" +
        "    <entry>\n" +
        "        <id>entry-2</id>\n" +
        "        <f:shadowed xmlns:f=\"" + SHADOW_URI + "\">redeclared prefix</f:shadowed>\n" +
        "    </entry>\n" +
        "</feed>";

    private JAXBContext context;

    @Before
    public void prepare() throws JAXBException {
        TimeZone.setDefault(getTimeZone("Europe/Paris"));
        context = AtomJaxb.newContext();
    }

    @Test
    public void reads_extension_elements_of_feed_and_entries() throws Exception {
        Feed feed = read();

        assertThat(new ArrayList<>(feed.getExtensionElements())).containsExactly(
            ExtensionElements.simpleElement("simple", "feed value").withNamespace(F)
                .addAttribute(XMLNS_ATOM).addAttribute(xmlns("f", FEED_URI))
                .build(),
            ExtensionElements.structuredElement("tree",
                    ExtensionElements.structuredElement("level1",
                            ExtensionElements.structuredElement("level2",
                                    ExtensionElements.simpleElement("leaf", "deep").withNamespace(F).build())
                                .withNamespace(F).build())
                        .addChild(ExtensionElements.simpleElement("sibling", "s").withNamespace(F).build())
                        .withNamespace(F).build())
                .withNamespace(F)
                .addAttribute(XMLNS_ATOM).addAttribute(xmlns("f", FEED_URI))
                .addAttribute(Attribute.builder("kind", "nested").withNamespace(F).build())
                .addAttribute(Attribute.builder("plain", "yes").build())
                .build(),
            ExtensionElements.simpleElement("own", "own value").withNamespace(E)
                .addAttribute(XMLNS_ATOM).addAttribute(xmlns("f", FEED_URI)).addAttribute(xmlns("e", ELEMENT_URI))
                .addAttribute(Attribute.builder("qualified", "q").withNamespace(E).build())
                .addAttribute(Attribute.builder("unqualified", "u").build())
                .build());

        Iterator<Entry> entries = feed.getEntries().iterator();
        assertThat(new ArrayList<>(entries.next().getExtensionElements())).containsExactly(
            ExtensionElements.simpleElement("simple", "entry value").withNamespace(N)
                .addAttribute(XMLNS_ATOM).addAttribute(xmlns("f", FEED_URI)).addAttribute(xmlns("n", ENTRY_URI))
                .addAttribute(Attribute.builder("attr", "a").withNamespace(N).build())
                .build(),
            ExtensionElements.structuredElement("tree",
                    ExtensionElements.structuredElement("branch",
                            ExtensionElements.simpleElement("leaf", "mixed prefixes").withNamespace(F).build())
                        .withNamespace(N)
                        .addAttribute(Attribute.builder("plain", "p").build())
                        .build())
                .withNamespace(N)
                .addAttribute(XMLNS_ATOM).addAttribute(xmlns("f", FEED_URI)).addAttribute(xmlns("n", ENTRY_URI))
                .build(),
            ExtensionElements.simpleElement("fromFeed", "inherited prefix").withNamespace(F)
                .addAttribute(XMLNS_ATOM).addAttribute(xmlns("f", FEED_URI)).addAttribute(xmlns("n", ENTRY_URI))
                .build(),
            ExtensionElements.simpleElement("own", "element level").withNamespace(E)
                .addAttribute(XMLNS_ATOM).addAttribute(xmlns("f", FEED_URI)).addAttribute(xmlns("n", ENTRY_URI))
                .addAttribute(xmlns("e", ELEMENT_URI))
                .build());
        assertThat(new ArrayList<>(entries.next().getExtensionElements())).containsExactly(
            ExtensionElements.simpleElement("shadowed", "redeclared prefix").withNamespace(SHADOW)
                .addAttribute(XMLNS_ATOM).addAttribute(xmlns("f", SHADOW_URI))
                .build());
    }

    @Test
    public void reads_the_same_extension_elements_from_concurrent_threads() throws Exception {
        List<List<ExtensionElement>> expected = extensionElements(read());
        int threads = 8;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        try {
            List<Future<?>> results = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                results.add(executor.submit(() -> {
                    for (int i = 0; i < 50; i++) {
                        assertThat(extensionElements(read())).isEqualTo(expected);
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

    @Test
    public void writes_back_what_it_read() throws Exception {
        Marshaller marshaller = context.createMarshaller();
        marshaller.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, true);
        marshaller.setProperty(Marshaller.JAXB_ENCODING, "UTF-8");

        StringWriter writer = new StringWriter();
        marshaller.marshal(read(), writer);

        // The default namespace declaration, read as an attribute, is already in scope on feed.
        assertThat(writer.toString()).isXmlEqualTo("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n" +
            "<feed xmlns=\"http://www.w3.org/2005/Atom\">\n" +
            "    <id>feed</id>\n" +
            "    <f:simple xmlns:f=\"" + FEED_URI + "\">feed value</f:simple>\n" +
            "    <f:tree f:kind=\"nested\" plain=\"yes\" xmlns:f=\"" + FEED_URI + "\">\n" +
            "        <f:level1>\n" +
            "            <f:level2>\n" +
            "                <f:leaf>deep</f:leaf>\n" +
            "            </f:level2>\n" +
            "            <f:sibling>s</f:sibling>\n" +
            "        </f:level1>\n" +
            "    </f:tree>\n" +
            "    <e:own e:qualified=\"q\" unqualified=\"u\" xmlns:e=\"" + ELEMENT_URI + "\" xmlns:f=\"" + FEED_URI + "\">own value</e:own>\n" +
            "    <entry>\n" +
            "        <id>entry-1</id>\n" +
            "        <content/>\n" +
            "        <n:simple n:attr=\"a\" xmlns:f=\"" + FEED_URI + "\" xmlns:n=\"" + ENTRY_URI + "\">entry value</n:simple>\n" +
            "        <n:tree xmlns:f=\"" + FEED_URI + "\" xmlns:n=\"" + ENTRY_URI + "\">\n" +
            "            <n:branch plain=\"p\">\n" +
            "                <f:leaf>mixed prefixes</f:leaf>\n" +
            "            </n:branch>\n" +
            "        </n:tree>\n" +
            "        <f:fromFeed xmlns:f=\"" + FEED_URI + "\" xmlns:n=\"" + ENTRY_URI + "\">inherited prefix</f:fromFeed>\n" +
            "        <e:own xmlns:e=\"" + ELEMENT_URI + "\" xmlns:f=\"" + FEED_URI + "\" xmlns:n=\"" + ENTRY_URI + "\">element level</e:own>\n" +
            "    </entry>\n" +
            "    <entry>\n" +
            "        <id>entry-2</id>\n" +
            "        <content/>\n" +
            "        <f:shadowed xmlns:f=\"" + SHADOW_URI + "\">redeclared prefix</f:shadowed>\n" +
            "    </entry>\n" +
            "</feed>");
    }

    @Test
    public void writes_back_a_read_default_namespace_that_is_not_in_scope() throws Exception {
        String written = writeBack("<feed xmlns=\"http://www.w3.org/2005/Atom\"><id>feed</id>" +
            "<ext xmlns=\"http://other/\"><b>x</b></ext></feed>");

        assertThat(written).isXmlEqualTo("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<feed xmlns=\"http://www.w3.org/2005/Atom\"><id>feed</id>" +
            "<ext xmlns=\"http://other/\"><b>x</b></ext></feed>");
    }

    @Test
    public void keeps_a_non_atom_default_namespace_under_a_prefixed_atom_root() throws Exception {
        String written = writeBack("<atom:feed xmlns:atom=\"http://www.w3.org/2005/Atom\" xmlns=\"http://other/\">" +
            "<atom:id>feed</atom:id><f:x xmlns:f=\"http://f.example/\"><child>v</child></f:x></atom:feed>");

        assertThat(written).isXmlEqualTo("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<feed xmlns=\"http://www.w3.org/2005/Atom\"><id>feed</id>" +
            "<f:x xmlns=\"http://other/\" xmlns:f=\"http://f.example/\" xmlns:atom=\"http://www.w3.org/2005/Atom\"><child>v</child></f:x></feed>");
    }

    private String writeBack(String xml) throws JAXBException {
        Marshaller marshaller = context.createMarshaller();
        marshaller.setProperty(Marshaller.JAXB_ENCODING, "UTF-8");
        StringWriter writer = new StringWriter();
        marshaller.marshal(context.createUnmarshaller().unmarshal(new InputSource(new StringReader(xml))), writer);
        return writer.toString();
    }

    private Feed read() throws JAXBException {
        return (Feed) context.createUnmarshaller().unmarshal(new InputSource(new StringReader(XML)));
    }

    private static List<List<ExtensionElement>> extensionElements(Feed feed) {
        List<List<ExtensionElement>> result = new ArrayList<>();
        result.add(new ArrayList<>(feed.getExtensionElements()));
        for (Entry entry : feed.getEntries()) {
            result.add(new ArrayList<>(entry.getExtensionElements()));
        }
        return result;
    }

    private static Attribute xmlns(String prefix, String uri) {
        return Attribute.builder(prefix, uri)
            .withNamespace(Namespace.builder("http://www.w3.org/2000/xmlns/").withPrefix("xmlns").build())
            .build();
    }
}

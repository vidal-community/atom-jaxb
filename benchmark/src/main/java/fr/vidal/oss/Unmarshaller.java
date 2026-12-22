package fr.vidal.oss;

import static fr.vidal.oss.jaxb.atom.core.LinkRel.alternate;
import static fr.vidal.oss.jaxb.atom.core.LinkRel.self;

import com.ctc.wstx.stax.WstxInputFactory;
import fr.vidal.oss.jaxb.atom.core.AtomJaxb;
import fr.vidal.oss.jaxb.atom.core.AtomWoodstox;
import fr.vidal.oss.jaxb.atom.core.Entry;
import fr.vidal.oss.jaxb.atom.core.ExtensionElement;
import fr.vidal.oss.jaxb.atom.core.ExtensionElements;
import fr.vidal.oss.jaxb.atom.core.Feed;
import fr.vidal.oss.jaxb.atom.core.Link;
import fr.vidal.oss.jaxb.atom.core.Namespace;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBException;

import java.io.StringReader;
import java.io.StringWriter;
import java.util.Date;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamException;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.xml.sax.InputSource;

// Reads a feed shaped like a VIDAL API search result: 250 entries carrying a
// few dozen extension elements each, which is where unmarshalling time goes.
@State(Scope.Thread)
public class Unmarshaller {

    private static final Namespace VIDAL = Namespace.builder("http://api.vidal.net/-/spec/vidal-api/1.0/").withPrefix("vidal").build();

    String xml;
    JAXBContext jc;
    XMLInputFactory factory;
    XMLInputFactory woodstoxFactory;

    @Setup
    public void prepare() throws Exception {
        jc = AtomJaxb.newContext();
        factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        woodstoxFactory = new WstxInputFactory();
        woodstoxFactory.setProperty(XMLInputFactory.SUPPORT_DTD, false);

        Feed.Builder feed = Feed.builder()
            .withId("Heidi")
            .withTitle("Search Products")
            .addLink(Link.builder("/rest/api/products").withRel(self).withType("application/atom+xml").build())
            .withUpdateDate(new Date(1329350400000L));
        for (int e = 0; e < 250; e++) {
            Entry.Builder entry = Entry.builder()
                .withId("vidal://product/" + e)
                .withTitle("Product " + e)
                .withUpdateDate(new Date(1329350400000L))
                .addLink(Link.builder("/rest/api/product/" + e).withRel(alternate).withType("application/atom+xml").build());
            for (int i = 0; i < 20; i++) {
                entry.addExtensionElement(simple("property" + i, "value " + e + "-" + i));
            }
            for (int i = 0; i < 5; i++) {
                entry.addExtensionElement(ExtensionElements.structuredElement("dosage" + i, simple("dose", "10." + i))
                    .addChild(simple("unitId", String.valueOf(129 + i)))
                    .withNamespace(VIDAL)
                    .build());
            }
            feed.addEntry(entry.build());
        }

        StringWriter writer = new StringWriter();
        jc.createMarshaller().marshal(feed.build(), writer);
        xml = writer.toString();
    }

    @Benchmark
    public Feed testUnmarshallingFeed() throws JAXBException {
        return (Feed) jc.createUnmarshaller().unmarshal(new InputSource(new StringReader(xml)));
    }

    @Benchmark
    public Feed testStreamingFeedOnWoodstox() throws JAXBException, XMLStreamException {
        return (Feed) AtomJaxb.unmarshal(jc, woodstoxFactory.createXMLStreamReader(new StringReader(xml)));
    }

    @Benchmark
    public Feed testStreamingFeed() throws JAXBException, XMLStreamException {
        return (Feed) AtomJaxb.unmarshal(jc, factory.createXMLStreamReader(new StringReader(xml)));
    }

    @Benchmark
    public Object testReadingFeedWithoutJaxb() throws XMLStreamException {
        return AtomWoodstox.read(woodstoxFactory.createXMLStreamReader(new StringReader(xml)));
    }

    private static ExtensionElement simple(String name, String value) {
        return ExtensionElements.simpleElement(name, value).withNamespace(VIDAL).build();
    }
}

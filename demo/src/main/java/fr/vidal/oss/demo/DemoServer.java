package fr.vidal.oss.demo;

import static fr.vidal.oss.jaxb.atom.core.LinkRel.alternate;
import static fr.vidal.oss.jaxb.atom.core.LinkRel.self;
import static java.nio.charset.StandardCharsets.UTF_8;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import fr.vidal.oss.jaxb.atom.core.Attribute;
import fr.vidal.oss.jaxb.atom.core.AtomJaxb;
import fr.vidal.oss.jaxb.atom.core.Author;
import fr.vidal.oss.jaxb.atom.core.Category;
import fr.vidal.oss.jaxb.atom.core.Entry;
import fr.vidal.oss.jaxb.atom.core.ExtensionElements;
import fr.vidal.oss.jaxb.atom.core.Feed;
import fr.vidal.oss.jaxb.atom.core.Link;
import fr.vidal.oss.jaxb.atom.core.Namespace;
import fr.vidal.oss.jaxb.atom.core.Summary;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Date;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamException;

/**
 * Exposes the library over HTTP on localhost so that a PR can be demoed and
 * compared with its base: GET /sample marshals a fixed feed, POST /roundtrip
 * unmarshals the body with an Unmarshaller and marshals it back, POST
 * /roundtrip-stax does the same through AtomJaxb.unmarshal.
 */
public class DemoServer {

    private static final Date UPDATED = new Date(1329350400000L);
    private static final Namespace VIDAL = Namespace.builder("http://api.vidal.net/-/spec/vidal-api/1.0/").withPrefix("vidal").build();

    private final JAXBContext context;
    private final HttpServer server;
    private final XMLInputFactory factory = XMLInputFactory.newInstance();

    public DemoServer(int port) throws IOException, JAXBException {
        context = AtomJaxb.newContext();
        // as the README tells AtomJaxb.unmarshal callers to do
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        // localhost only: QA sends hostile XML to this server
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        server.createContext("/sample", exchange -> handle(exchange, "GET", () -> marshal(sampleFeed())));
        server.createContext("/roundtrip", exchange -> handle(exchange, "POST", () -> roundtrip(exchange.getRequestBody())));
        server.createContext("/roundtrip-stax", exchange -> handle(exchange, "POST", () -> roundtripStax(exchange.getRequestBody())));
    }

    public static void main(String[] args) throws Exception {
        DemoServer demo = new DemoServer(args.length > 0 ? Integer.parseInt(args[0]) : 8090);
        demo.start();
        System.out.println("atom-jaxb demo ready on http://localhost:" + demo.port());
    }

    public int port() {
        return server.getAddress().getPort();
    }

    public void start() {
        server.start();
    }

    public void stop() {
        server.stop(0);
    }

    private byte[] roundtrip(InputStream body) throws JAXBException {
        return marshal(context.createUnmarshaller().unmarshal(body));
    }

    private byte[] roundtripStax(InputStream body) throws JAXBException {
        try {
            return marshal(AtomJaxb.unmarshal(context, factory.createXMLStreamReader(body)));
        } catch (XMLStreamException e) {
            throw new JAXBException(e);
        }
    }

    private byte[] marshal(Object atom) throws JAXBException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        context.createMarshaller().marshal(atom, out);
        return out.toByteArray();
    }

    private static void handle(HttpExchange exchange, String method, Response response) throws IOException {
        try {
            if (!method.equals(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().set("Allow", method);
                send(exchange, 405, "text/plain", ("Use " + method).getBytes(UTF_8));
                return;
            }
            try {
                send(exchange, 200, "application/atom+xml;charset=UTF-8", response.get());
            } catch (JAXBException e) {
                send(exchange, 400, "text/plain", String.valueOf(e.getCause() != null ? e.getCause() : e).getBytes(UTF_8));
            } catch (RuntimeException | Error e) {
                // Error too: a deeply nested body overflows the stack, and an uncaught one closes the connection without a response
                e.printStackTrace();
                send(exchange, 500, "text/plain", String.valueOf(e).getBytes(UTF_8));
            }
        } finally {
            exchange.close();
        }
    }

    private static void send(HttpExchange exchange, int status, String contentType, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    static Feed sampleFeed() {
        return Feed.builder()
            .withId("urn:demo:feed")
            .withTitle("Search Products - Query :sintrom")
            .withUpdateDate(UPDATED)
            .addLink(Link.builder("/rest/api/products?q=sintrom").withRel(self).withType("application/atom+xml").build())
            .addExtensionElement(ExtensionElements.simpleElement("totalResults", "1")
                .withNamespace(Namespace.builder("http://a9.com/-/spec/opensearch/1.1/").withPrefix("opensearch").build())
                .build())
            .addEntry(Entry.builder()
                .withId("vidal://product/15070")
                .withTitle("SINTROM 4 mg cp quadriséc")
                .withUpdateDate(UPDATED)
                .withAuthor(Author.builder("VIDAL").build())
                .addCategory(Category.builder("PRODUCT").build())
                .addLink(Link.builder("/rest/api/product/15070").withRel(alternate).withType("application/atom+xml").build())
                .withSummary(Summary.builder().withValue("SINTROM 4 mg cp quadriséc").withType("text").build())
                .addExtensionElement(ExtensionElements.simpleElement("id", "15070")
                    .withNamespace(VIDAL)
                    .addAttribute(Attribute.builder("source", "merlin").build())
                    .build())
                .addExtensionElement(ExtensionElements.structuredElement("dosage",
                        ExtensionElements.simpleElement("dose", "4.0").withNamespace(VIDAL).build())
                    .addChild(ExtensionElements.simpleElement("unitId", "129").withNamespace(VIDAL).build())
                    .withNamespace(VIDAL)
                    .build())
                .build())
            .build();
    }

    private interface Response {
        byte[] get() throws JAXBException;
    }
}

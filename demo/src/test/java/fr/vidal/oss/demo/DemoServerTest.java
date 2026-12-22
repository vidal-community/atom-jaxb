package fr.vidal.oss.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class DemoServerTest {

    private final HttpClient client = HttpClient.newHttpClient();
    private DemoServer server;

    @Before
    public void start() throws Exception {
        server = new DemoServer(0);
        server.start();
    }

    @After
    public void stop() {
        server.stop();
    }

    @Test
    public void roundtrip_reads_and_writes_the_sample_back() throws Exception {
        HttpResponse<String> sample = send(HttpRequest.newBuilder(uri("/sample")).GET());

        HttpResponse<String> roundtrip = send(HttpRequest.newBuilder(uri("/roundtrip"))
            .POST(HttpRequest.BodyPublishers.ofString(sample.body())));

        assertThat(sample.statusCode()).isEqualTo(200);
        assertThat(sample.body()).contains("<vidal:dose>4.0</vidal:dose>");
        assertThat(roundtrip.statusCode()).isEqualTo(200);
        assertThat(roundtrip.body()).isXmlEqualTo(sample.body());
    }

    @Test
    public void roundtrip_stax_reads_the_sample_as_roundtrip_does() throws Exception {
        String sample = send(HttpRequest.newBuilder(uri("/sample")).GET()).body();

        HttpResponse<String> roundtrip = send(HttpRequest.newBuilder(uri("/roundtrip"))
            .POST(HttpRequest.BodyPublishers.ofString(sample)));
        HttpResponse<String> stax = send(HttpRequest.newBuilder(uri("/roundtrip-stax"))
            .POST(HttpRequest.BodyPublishers.ofString(sample)));

        assertThat(stax.statusCode()).isEqualTo(200);
        assertThat(stax.body()).isEqualTo(roundtrip.body());
    }

    @Test
    public void roundtrip_woodstox_reads_and_writes_the_sample_back() throws Exception {
        String sample = send(HttpRequest.newBuilder(uri("/sample")).GET()).body();

        HttpResponse<String> woodstox = send(HttpRequest.newBuilder(uri("/roundtrip-woodstox"))
            .POST(HttpRequest.BodyPublishers.ofString(sample)));

        assertThat(woodstox.statusCode()).isEqualTo(200);
        // Only Woodstox quotes the XML declaration this way
        assertThat(woodstox.body()).startsWith("<?xml version='1.0'").isXmlEqualTo(sample);
    }

    @Test
    public void malformed_xml_is_a_client_error_on_roundtrip_woodstox_too() throws Exception {
        HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/roundtrip-woodstox"))
            .POST(HttpRequest.BodyPublishers.ofString("<feed")));

        assertThat(response.statusCode()).isEqualTo(400);
    }

    @Test
    public void content_after_the_root_is_a_client_error_on_roundtrip_woodstox() throws Exception {
        HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/roundtrip-woodstox"))
            .POST(HttpRequest.BodyPublishers.ofString("<feed xmlns=\"http://www.w3.org/2005/Atom\"><id>a</id></feed>garbage")));

        assertThat(response.statusCode()).isEqualTo(400);
    }

    @Test
    public void entity_declared_in_a_dtd_is_a_client_error_on_roundtrip_woodstox() throws Exception {
        HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/roundtrip-woodstox"))
            .POST(HttpRequest.BodyPublishers.ofString("<!DOCTYPE feed [<!ENTITY e \"xyz\">]>"
                + "<feed xmlns=\"http://www.w3.org/2005/Atom\"><id>&e;</id></feed>")));

        assertThat(response.statusCode()).isEqualTo(400);
    }

    @Test
    public void malformed_xml_is_a_client_error_on_roundtrip_stax_too() throws Exception {
        HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/roundtrip-stax"))
            .POST(HttpRequest.BodyPublishers.ofString("<feed")));

        assertThat(response.statusCode()).isEqualTo(400);
    }

    @Test
    public void roundtrip_stax_reads_with_the_parser_of_the_jdk() throws Exception {
        HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/roundtrip-stax"))
            .POST(HttpRequest.BodyPublishers.ofString("<feed")));

        // The message starts with the class of the parser's exception
        assertThat(response.body()).startsWith("javax.xml.stream.XMLStreamException: ParseError");
    }

    @Test
    public void malformed_xml_is_a_client_error() throws Exception {
        HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/roundtrip"))
            .POST(HttpRequest.BodyPublishers.ofString("<feed")));

        assertThat(response.statusCode()).isEqualTo(400);
    }

    @Test
    public void deeply_nested_xml_is_a_server_error() throws Exception {
        String body = "<feed xmlns=\"http://www.w3.org/2005/Atom\">"
            + "<x:a xmlns:x=\"urn:x\">".repeat(20_000) + "</x:a>".repeat(20_000) + "</feed>";

        HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/roundtrip"))
            .POST(HttpRequest.BodyPublishers.ofString(body)));

        assertThat(response.statusCode()).isEqualTo(500);
    }

    @Test
    public void wrong_method_names_the_allowed_one() throws Exception {
        HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/sample"))
            .POST(HttpRequest.BodyPublishers.noBody()));

        assertThat(response.statusCode()).isEqualTo(405);
        assertThat(response.headers().firstValue("Allow")).hasValue("GET");
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + server.port() + path);
    }
}

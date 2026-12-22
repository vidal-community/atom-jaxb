package fr.vidal.oss.atom.differential;

import static org.assertj.core.api.Assertions.assertThat;

import fr.vidal.oss.atom.differential.XmlNode.Declaration;
import fr.vidal.oss.atom.tests.RoundtripContract;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.TimeZone;
import javax.xml.stream.XMLStreamException;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class HarnessTest {

    private TimeZone previous;

    @Before
    public void parisTimeZone() {
        previous = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris"));
    }

    @After
    public void restoreTimeZone() {
        TimeZone.setDefault(previous);
    }

    @Test
    public void fixtures_do_not_diverge() throws Exception {
        for (String name : RoundtripContract.fixtures()) {
            try (InputStream in = RoundtripContract.class.getResourceAsStream("/fr/vidal/oss/atom/tests/fixtures/" + name + ".xml")) {
                String xml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                assertThat(Divergence.of(xml)).as(name).isEmpty();
            }
        }
    }

    @Test
    public void truncated_xml_is_agreement() {
        assertThat(Divergence.of("<feed xmlns=\"http://www.w3.org/2005/Atom\"><title>t</title>")).isEmpty();
    }

    @Test
    public void shrinker_finds_minimal_tree() {
        XmlNode nested = element("a", element("b", element("c"), element("d")), element("e"));
        XmlNode root = element("root", nested, element("f", element("g"), element("h")), element("x"),
            element("i", element("j")));

        XmlNode shrunk = Shrinker.shrink(root, node -> node.walk().anyMatch(n -> "x".equals(n.name)));

        assertThat(shrunk.render()).isEqualTo(element("root", element("x")).render());
    }

    private static XmlNode element(String name, XmlNode... children) {
        return XmlNode.element(null, "", name, List.of(), List.<Declaration>of(), List.of(children));
    }

    private static final String HEAD = "<feed xmlns=\"http://www.w3.org/2005/Atom\" xmlns:x=\"urn:x\">";

    private static String feed(String title, String entries, String ext) {
        return HEAD + "<id>i</id><title>" + title + "</title>" + ext + entries + "</feed>";
    }

    @Test
    public void write_comparison_flags_a_different_title() {
        assertThat(Divergence.readBackDifference(feed("A", "", ""), feed("B", "", ""))).isPresent();
    }

    @Test
    public void write_comparison_flags_a_missing_entry() {
        String entry = "<entry><id>e</id></entry>";
        assertThat(Divergence.readBackDifference(feed("A", entry, ""), feed("A", "", ""))).isPresent();
    }

    @Test
    public void write_comparison_flags_a_different_extension_attribute_value() {
        assertThat(Divergence.readBackDifference(feed("A", "", "<x:e x:q=\"1\"/>"), feed("A", "", "<x:e x:q=\"2\"/>"))).isPresent();
    }

    @Test
    public void write_comparison_ignores_prefix_attribute_order_and_xmlns_attributes() {
        String one = HEAD + "<id>i</id><x:e x:q=\"1\" a=\"2\"/></feed>";
        String other = "<feed xmlns=\"http://www.w3.org/2005/Atom\" xmlns:y=\"urn:x\" xmlns:z=\"urn:z\">"
            + "<id>i</id><y:e a=\"2\" y:q=\"1\"/></feed>";
        assertThat(Divergence.readBackDifference(one, other)).isEmpty();
    }

    @Test
    public void write_is_a_divergence_when_attributes_come_in_another_order() {
        Divergence.Outcome one = Divergence.Outcome.of(() -> feed("A", "", "<x:e a=\"1\" b=\"2\"/>"));
        Divergence.Outcome other = Divergence.Outcome.of(() -> feed("A", "", "<x:e b=\"2\" a=\"1\"/>"));
        assertThat(Divergence.writeDifference(one, other)).isPresent();
        assertThat(Divergence.writeDifference(one, one)).isEmpty();
    }

    @Test
    public void write_is_a_divergence_when_a_declaration_moves_before_an_attribute() {
        Divergence.Outcome after = Divergence.Outcome.of(() -> feed("A", "", "<y:e a=\"1\" xmlns:y=\"urn:y\"/>"));
        Divergence.Outcome before = Divergence.Outcome.of(() -> feed("A", "", "<y:e xmlns:y=\"urn:y\" a=\"1\"/>"));
        assertThat(Divergence.writeDifference(after, before)).isPresent();
        assertThat(Divergence.writeDifference(after, after)).isEmpty();
    }

    @Test
    public void both_comparisons_flag_swapped_extension_elements() {
        String one = feed("A", "", "<x:e/><x:f/>");
        String other = feed("A", "", "<x:f/><x:e/>");
        Object a = read(one);
        Object b = read(other);
        assertThat(BeanComparison.difference(a, b, false)).isPresent();
        assertThat(BeanComparison.difference(a, b, true)).isPresent();
    }

    private static final String ENTRY_HEAD = "<entry xmlns=\"http://www.w3.org/2005/Atom\"";
    private static final String ENTRY_BODY = "><id>e</id><title>t</title><updated>2023-10-15T14:30:00Z</updated>"
        + "<link href=\"/a\"/></entry>";

    @Test
    public void read_comparison_flags_a_prefix_difference_on_an_additional_attribute() {
        Object a = read(ENTRY_HEAD + " xmlns:x=\"urn:x\" x:q=\"1\"" + ENTRY_BODY);
        Object b = read(ENTRY_HEAD + " xmlns:y=\"urn:x\" y:q=\"1\"" + ENTRY_BODY);
        assertThat(BeanComparison.difference(a, b, false)).isPresent();
        assertThat(BeanComparison.difference(a, b, true)).isEmpty();
    }

    @Test
    public void both_comparisons_flag_a_different_additional_attribute_value() {
        Object a = read(ENTRY_HEAD + " xmlns:x=\"urn:x\" x:q=\"1\"" + ENTRY_BODY);
        Object b = read(ENTRY_HEAD + " xmlns:x=\"urn:x\" x:q=\"2\"" + ENTRY_BODY);
        assertThat(BeanComparison.difference(a, b, false)).isPresent();
        assertThat(BeanComparison.difference(a, b, true)).isPresent();
    }

    @Test
    public void read_comparison_flags_a_pure_prefix_difference() {
        Object a = read(feed("A", "", "<x:e/>"));
        Object b = read("<feed xmlns=\"http://www.w3.org/2005/Atom\" xmlns:y=\"urn:x\"><id>i</id><title>A</title><y:e/></feed>");
        assertThat(BeanComparison.difference(a, b, false)).isPresent();
        assertThat(BeanComparison.difference(a, b, true)).isEmpty();
    }

    @Test
    public void read_is_a_divergence_when_one_side_throws() {
        Divergence.Outcome fails = Divergence.Outcome.of(() -> {
            throw new IllegalStateException("boom");
        });
        Divergence.Outcome reads = Divergence.Outcome.of(() -> Implementations.readJaxb(feed("A", "", "")));
        assertThat(Divergence.readDifference(fails, reads)).isPresent();
        assertThat(Divergence.readDifference(reads, fails)).isPresent();
        assertThat(Divergence.readDifference(fails, fails)).isEmpty();
    }

    @Test
    public void write_is_a_divergence_when_woodstox_throws_something_else_than_a_prefix_conflict() {
        Divergence.Outcome written = Divergence.Outcome.of(() -> feed("A", "", ""));
        Divergence.Outcome conflict = Divergence.Outcome.of(() -> {
            throw new XMLStreamException("Prefix 'x' of <x:e> is bound to urn:x, cannot bind it to urn:y too");
        });
        Divergence.Outcome other = Divergence.Outcome.of(() -> {
            throw new XMLStreamException("Unbound namespace URI 'urn:x'");
        });
        assertThat(Divergence.writeDifference(written, conflict)).isEmpty();
        assertThat(Divergence.writeDifference(written, other)).isPresent();
        assertThat(Divergence.writeDifference(other, written)).isPresent();
    }

    @Test
    public void write_is_a_divergence_when_the_prefix_conflict_names_the_same_uri_twice_or_reads_otherwise() {
        Divergence.Outcome written = Divergence.Outcome.of(() -> feed("A", "", ""));
        for (String message : List.of(
            "Prefix 'x' of <x:e> is bound to urn:x, cannot bind it to urn:x too",
            "Prefix 'x' is bound to urn:x, which is too long")) {
            Divergence.Outcome fails = Divergence.Outcome.of(() -> {
                throw new XMLStreamException(message);
            });
            assertThat(Divergence.writeDifference(written, fails)).as(message).isPresent();
        }
    }

    private static Object read(String xml) {
        try {
            return Implementations.readJaxb(xml);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
}

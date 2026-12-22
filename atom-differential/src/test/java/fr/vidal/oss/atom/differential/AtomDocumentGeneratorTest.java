package fr.vidal.oss.atom.differential;

import static org.assertj.core.api.Assertions.assertThat;

import fr.vidal.oss.atom.differential.XmlNode.Attribute;
import fr.vidal.oss.atom.differential.XmlNode.Declaration;
import fr.vidal.oss.atom.differential.XmlNode.Kind;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamReader;
import org.junit.Test;

public class AtomDocumentGeneratorTest {

    private static final long SEED = 20261222L;
    private static final String ATOM = AtomDocumentGenerator.ATOM;
    private static final Set<String> KNOWN_RELS = Set.of(
        "self", "alternate", "next", "previous", "first", "last", "related", "enclosure", "via");
    private static final String DATE = "\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d(\\.\\d+)?(Z|[+-]\\d\\d:\\d\\d)";

    @Test
    public void same_seed_same_documents() {
        AtomDocumentGenerator first = new AtomDocumentGenerator(42);
        AtomDocumentGenerator second = new AtomDocumentGenerator(42);
        for (int i = 0; i < 200; i++) {
            assertThat(first.next().render()).isEqualTo(second.next().render());
        }
    }

    @Test
    public void documents_are_well_formed() throws Exception {
        AtomDocumentGenerator generator = new AtomDocumentGenerator(SEED);
        for (int i = 0; i < 1000; i++) {
            parse(generator.next().render());
        }
    }

    @Test
    public void covers_the_spec_shapes() {
        List<XmlNode> documents = new ArrayList<>();
        AtomDocumentGenerator generator = new AtomDocumentGenerator(SEED);
        for (int i = 0; i < 1000; i++) {
            documents.add(generator.next());
        }
        assertShape(documents, "root feed", n -> isAtom(n, "feed") && isRoot(documents, n));
        assertShape(documents, "root entry", n -> isAtom(n, "entry") && isRoot(documents, n));
        assertShape(documents, "link without href", n -> isAtom(n, "link") && !hasAttribute(n, "href"));
        assertShape(documents, "unknown rel", n -> isAtom(n, "link") && n.attributes.stream()
            .anyMatch(a -> a.name.equals("rel") && !KNOWN_RELS.contains(a.value)));
        assertShape(documents, "author without name", n -> isAtom(n, "author") && !hasChild(n, "name"));
        assertShape(documents, "category without term", n -> isAtom(n, "category") && !hasAttribute(n, "term"));
        assertShape(documents, "content with child element then text", n -> isAtom(n, "content") && textAfterElement(n));
        assertShape(documents, "unparsable updated", n -> isAtom(n, "updated") && !text(n).matches(DATE));
        assertShape(documents, "date with offset", n -> isAtom(n, "updated") && text(n).matches(".*[+-]\\d\\d:\\d\\d"));
        assertShape(documents, "extension 3 levels deep", n -> extensionChain(n) >= 3);
        assertShape(documents, "unqualified attribute on entry",
            n -> isAtom(n, "entry") && n.attributes.stream().anyMatch(a -> a.namespace == null));
        assertShape(documents, "xsi attribute on entry",
            n -> isAtom(n, "entry") && hasAttribute(n, "schemaLocation"));
        assertShape(documents, "element without namespace", n -> n.isElement() && n.namespace == null);
        assertShape(documents, "default namespace on extension", n -> isExtension(n) && n.declarations.stream()
            .anyMatch(d -> d.prefix.isEmpty() && !d.uri.isEmpty() && !d.uri.equals(ATOM)));
        assertShape(documents, "exact duplicate extension siblings", n -> extensionSiblings(n)
            .anyMatch(a -> extensionSiblings(n).filter(b -> b != a).anyMatch(b -> a.render().equals(b.render()))));
        assertShape(documents, "same uri under two prefixes among extension siblings", n -> extensionSiblings(n)
            .anyMatch(a -> extensionSiblings(n).anyMatch(b -> a.namespace.equals(b.namespace) && !a.prefix.equals(b.prefix))));
        assertThat(documents.stream().anyMatch(d -> redeclaresAPrefix(d, Map.of())))
            .as("a document with: a prefix redeclared to another URI").isTrue();
        assertShape(documents, "CDATA", n -> n.kind == Kind.CDATA);
        assertShape(documents, "comment", n -> n.kind == Kind.COMMENT);
        assertShape(documents, "processing instruction", n -> n.kind == Kind.PROCESSING_INSTRUCTION);
        assertShape(documents, "character outside the BMP",
            n -> n.kind == Kind.TEXT && n.text.codePoints().anyMatch(c -> c > 0xFFFF));
    }

    @Test
    public void withoutOneNode_removes_one_node() throws Exception {
        XmlNode leaf = el("c", List.of(), List.of(XmlNode.text("t")));
        XmlNode b = el("b", List.of(), List.of(leaf));
        XmlNode root = el("a", List.of(new Attribute(null, "", "k", "v")), List.of(b));
        List<XmlNode> smaller = root.withoutOneNode();
        // the attribute, b, c and the text
        assertThat(smaller).hasSize(4);
        assertThat(smaller.stream().map(XmlNode::render).collect(Collectors.toSet())).hasSize(4);
        for (XmlNode n : smaller) {
            parse(n.render());
        }
    }

    private static XmlNode el(String name, List<Attribute> attributes, List<XmlNode> children) {
        return XmlNode.element(null, "", name, attributes, List.<Declaration>of(), children);
    }

    private static void assertShape(List<XmlNode> documents, String shape, Predicate<XmlNode> predicate) {
        assertThat(documents.stream().anyMatch(d -> d.walk().anyMatch(predicate)))
            .as("a document with: " + shape).isTrue();
    }

    private static boolean isRoot(List<XmlNode> documents, XmlNode n) {
        return documents.contains(n);
    }

    private static boolean isAtom(XmlNode n, String name) {
        return n.isElement() && ATOM.equals(n.namespace) && n.name.equals(name);
    }

    private static boolean isExtension(XmlNode n) {
        return n.isElement() && !ATOM.equals(n.namespace);
    }

    private static boolean hasAttribute(XmlNode n, String name) {
        return n.attributes.stream().anyMatch(a -> a.name.equals(name));
    }

    private static boolean hasChild(XmlNode n, String name) {
        return n.children.stream().anyMatch(c -> isAtom(c, name));
    }

    private static boolean textAfterElement(XmlNode n) {
        boolean seenElement = false;
        for (XmlNode c : n.children) {
            if (c.isElement()) {
                seenElement = true;
            } else if (seenElement && c.kind == Kind.TEXT && !c.text.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static Stream<XmlNode> extensionSiblings(XmlNode parent) {
        return parent.children.stream().filter(c -> isExtension(c) && c.namespace != null);
    }

    /** Whether the subtree declares a non-default prefix that is already bound to another URI in scope. */
    private static boolean redeclaresAPrefix(XmlNode n, Map<String, String> scope) {
        if (!n.isElement()) {
            return false;
        }
        Map<String, String> inner = new HashMap<>(scope);
        for (Declaration d : n.declarations) {
            String old = inner.put(d.prefix, d.uri);
            if (!d.prefix.isEmpty() && old != null && !old.equals(d.uri)) {
                return true;
            }
        }
        return n.children.stream().anyMatch(c -> redeclaresAPrefix(c, inner));
    }

    private static String text(XmlNode n) {
        return n.children.stream().filter(c -> c.kind == Kind.TEXT).map(c -> c.text).collect(Collectors.joining());
    }

    /** Length of the longest chain of namespaced non-Atom elements starting at n. */
    private static int extensionChain(XmlNode n) {
        if (!n.isElement() || n.namespace == null || ATOM.equals(n.namespace)) {
            return 0;
        }
        return 1 + n.children.stream().mapToInt(AtomDocumentGeneratorTest::extensionChain).max().orElse(0);
    }

    private static void parse(String xml) throws Exception {
        XMLInputFactory factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        XMLStreamReader reader = factory.createXMLStreamReader(new StringReader(xml));
        int event;
        do {
            event = reader.next();
        } while (event != XMLStreamConstants.END_DOCUMENT);
    }
}

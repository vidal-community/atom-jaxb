package fr.vidal.oss.atom.differential;

import fr.vidal.oss.atom.differential.XmlNode.Attribute;
import fr.vidal.oss.atom.differential.XmlNode.Declaration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** Seeded source of Atom documents, well-formed but not always valid Atom. Same seed, same documents. */
public final class AtomDocumentGenerator {

    static final String ATOM = "http://www.w3.org/2005/Atom";

    private static final String[] TEXTS = {
        "plain", "  ", "", "a & b", "<tag>", "say \"hi\"", "caf\u00e9", "\u65e5\u672c\u8a9e", "smile \uD83D\uDE00",
        "line\nbreak", "tab\there", "]]> not cdata", "&amp; already", "  padded  "
    };
    private static final String[] CDATAS = {"<raw> & ", "", "x", "\uD83D\uDE00"};
    private static final String[] COMMENTS = {" c ", "", "x"};
    private static final String[] ATTRIBUTE_VALUES = {"v", "", "a & b", "<\"q\">", "http://example.com/a?b=1&c=2", "  s  ", "caf\u00e9"};
    private static final String[] RELS = {
        "self", "alternate", "next", "previous", "first", "last", "related", "enclosure", "via", "bogus",
        "http://example.com/rel", "", "SELF"
    };
    private static final String[] TYPES = {"text", "html", "xhtml", "application/xml", "text/plain", "bogus", ""};
    private static final String[] UNPARSABLE_DATES = {
        "", " ", "yesterday", "2023-13-45T99:00:00Z", "2023-10-15", "2023-10-15 14:30:00", "2023-10-15T14:30:00"
    };
    private static final String[] UNKNOWN_ATOM = {"rights", "generator", "icon", "logo", "unknown"};
    private static final String[] EXTENSION_NAMES = {"ext", "item", "mixed", "empty", "blank", "a"};
    /** {namespace, prefix}: same uri under two prefixes, same prefix on two uris, default namespace, none. */
    private static final String[][] EXTENSION_NAMESPACES = {
        {"urn:x", "x"}, {"urn:x", "y"}, {"urn:y", "y"}, {"urn:other", "x"}, {"urn:default", ""}, {null, ""}
    };
    private static final String[][] QUALIFIED_ATTRIBUTES = {
        {"urn:x", "x", "q"}, {"urn:y", "y", "c"}, {"urn:x", "y", "d"},
        {"http://www.w3.org/2001/XMLSchema-instance", "xsi", "schemaLocation"}
    };
    private static final String[] PLAIN_ATTRIBUTES = {"a", "b", "z"};

    private final Random random;
    private String atomPrefix = "";

    public AtomDocumentGenerator(long seed) {
        this.random = new Random(seed);
    }

    public XmlNode next() {
        atomPrefix = pick("", "", "a", "atom");
        boolean feed = random.nextInt(3) != 0;
        String name = feed ? "feed" : "entry";
        // the occasional root outside the Atom namespace is read as nothing by both libraries
        Element root = chance(2) ? new Element(Map.of(), null, "", name) : atomElement(Map.of(), name);
        extraAttributes(root);
        body(root, 0);
        XmlNode tree = root.build();
        return withoutPrefixTwins(tree, ATOM.equals(tree.namespace));
    }

    private static final Set<String> FEED_AND_ENTRY_CHILDREN = Set.of("title", "subtitle", "id", "updated", "published",
        "link", "author", "contributor", "category", "content", "summary");
    private static final Set<String> PERSON_CHILDREN = Set.of("name", "email", "uri");

    /** Whether {@code child} is a child the model maps (Atom namespace, known name) of {@code parent}. */
    private static boolean mapped(XmlNode parent, XmlNode child) {
        if (!ATOM.equals(child.namespace)) {
            return false;
        }
        switch (parent.name) {
            case "feed":
                return child.name.equals("entry") || FEED_AND_ENTRY_CHILDREN.contains(child.name);
            case "entry":
                return FEED_AND_ENTRY_CHILDREN.contains(child.name);
            case "author":
            case "contributor":
                return PERSON_CHILDREN.contains(child.name);
            default:
                return false;
        }
    }

    // Issue #225: sibling extension elements are kept in a Set, so siblings identical but for their prefix survive
    // the read, then JAXB writes them with the same prefix and the read-back merges them. Keep the first of such
    // twins; exact duplicates (same prefix too) are kept, and so are elements the model maps. The key drops every
    // prefix of the subtree, so a sibling whose own element prefix differs is skipped even if the twin is deeper.
    private static XmlNode withoutPrefixTwins(XmlNode node, boolean mapped) {
        if (!node.isElement()) {
            return node;
        }
        List<XmlNode> kept = new ArrayList<>();
        Map<String, Set<String>> prefixesByKey = new HashMap<>();
        for (XmlNode child : node.children) {
            boolean childMapped = mapped && child.isElement() && mapped(node, child);
            XmlNode c = withoutPrefixTwins(child, childMapped);
            if (c.isElement() && !childMapped) {
                Set<String> prefixes = prefixesByKey.computeIfAbsent(withoutPrefixes(c), k -> new HashSet<>());
                if (!prefixes.isEmpty() && !prefixes.contains(c.prefix)) {
                    continue;
                }
                prefixes.add(c.prefix);
            }
            kept.add(c);
        }
        return XmlNode.element(node.namespace, node.prefix, node.name, node.attributes, node.declarations, kept);
    }

    private static String withoutPrefixes(XmlNode node) {
        switch (node.kind) {
            case ELEMENT:
                List<String> attributes = new ArrayList<>();
                node.attributes.forEach(a -> attributes.add(a.namespace + "|" + a.name + "=" + a.value));
                Collections.sort(attributes);
                StringBuilder key = new StringBuilder("<").append(node.namespace).append('|').append(node.name)
                    .append(attributes).append('>');
                node.children.forEach(c -> key.append(withoutPrefixes(c)));
                return key.append("</>").toString();
            default:
                return node.kind + ":" + node.name + ":" + node.text;
        }
    }

    private void body(Element e, int depth) {
        List<XmlNode> kids = new ArrayList<>();
        for (String name : new String[] {"title", "subtitle", "id"}) {
            for (int i = count(); i > 0; i--) {
                kids.add(textElement(e.scope, name, atomText()));
            }
        }
        for (String name : new String[] {"updated", "published"}) {
            for (int i = count(); i > 0; i--) {
                kids.add(textElement(e.scope, name, date()));
            }
        }
        for (int i = count(); i > 0; i--) {
            kids.add(link(e.scope));
        }
        for (String name : new String[] {"author", "contributor"}) {
            for (int i = count(); i > 0; i--) {
                kids.add(person(e.scope, name));
            }
        }
        for (int i = count(); i > 0; i--) {
            kids.add(category(e.scope));
        }
        for (String name : new String[] {"summary", "content"}) {
            for (int i = count(); i > 0; i--) {
                kids.add(richText(e.scope, name));
            }
        }
        if (depth < 2) {
            for (int i = count(); i > 0 && chance(50); i--) {
                Element nested = atomElement(e.scope, "entry");
                extraAttributes(nested);
                body(nested, depth + 1);
                kids.add(nested.build());
            }
        }
        if (chance(30)) {
            kids.add(textElement(e.scope, pick(UNKNOWN_ATOM), atomText()));
        }
        for (int i = count(); i > 0; i--) {
            XmlNode extension = extension(e.scope, 3);
            kids.add(extension);
            if (chance(10)) {
                // identical siblings are merged by both readers (issue #225): no divergence, so they are generated
                kids.add(extension);
            }
        }
        Collections.shuffle(kids, random);
        e.children.addAll(kids);
    }

    private XmlNode textElement(Map<String, String> scope, String name, String value) {
        Element e = atomElement(scope, name);
        if (!value.isEmpty()) {
            e.children.add(XmlNode.text(value));
        }
        return e.build();
    }

    private XmlNode link(Map<String, String> scope) {
        Element e = atomElement(scope, "link");
        if (chance(75)) {
            e.attribute(null, "", "href", pick("http://example.com/a?b=1&c=2", "/relative", "", "urn:x"));
        }
        if (chance(70)) {
            e.attribute(null, "", "rel", pick(RELS));
        }
        if (chance(30)) {
            e.attribute(null, "", "type", pick("text/html", "application/atom+xml", ""));
        }
        if (chance(30)) {
            e.attribute(null, "", "title", pick(ATTRIBUTE_VALUES));
        }
        if (chance(20)) {
            e.attribute(null, "", "hreflang", pick("en", "fr", "", "x-klingon"));
        }
        if (chance(15)) {
            e.children.add(chance(50) ? extension(e.scope, 2) : XmlNode.text(pick(TEXTS)));
        }
        return e.build();
    }

    private XmlNode person(Map<String, String> scope, String name) {
        Element e = atomElement(scope, name);
        List<XmlNode> kids = new ArrayList<>();
        for (String child : new String[] {"name", "email", "uri"}) {
            for (int i = chance(70) ? 1 + random.nextInt(2) : 0; i > 0; i--) {
                kids.add(textElement(e.scope, child, atomText()));
            }
        }
        if (chance(15)) {
            kids.add(extension(e.scope, 2));
        }
        if (chance(10)) {
            kids.add(XmlNode.text(pick("  ", "stray")));
        }
        Collections.shuffle(kids, random);
        e.children.addAll(kids);
        return e.build();
    }

    private XmlNode category(Map<String, String> scope) {
        Element e = atomElement(scope, "category");
        if (chance(70)) {
            e.attribute(null, "", "term", pick(ATTRIBUTE_VALUES));
        }
        if (chance(40)) {
            e.attribute(null, "", "scheme", pick("http://example.com/scheme", "", "urn:x"));
        }
        if (chance(40)) {
            e.attribute(null, "", "label", pick(ATTRIBUTE_VALUES));
        }
        if (chance(10)) {
            e.children.add(extension(e.scope, 2));
        }
        return e.build();
    }

    private XmlNode richText(Map<String, String> scope, String name) {
        Element e = atomElement(scope, name);
        if (chance(70)) {
            e.attribute(null, "", "type", pick(TYPES));
        }
        if (chance(40)) {
            e.children.add(XmlNode.text(pick(TEXTS)));
            e.children.add(extension(e.scope, 2));
            e.children.add(XmlNode.text(pick(TEXTS)));
        } else {
            inline(e, 2);
        }
        return e.build();
    }

    private XmlNode extension(Map<String, String> scope, int levels) {
        String[] ns = pick(EXTENSION_NAMESPACES);
        Element e = new Element(scope, ns[0], ns[1], pick(EXTENSION_NAMES));
        for (int i = random.nextInt(3); i > 0; i--) {
            if (chance(50)) {
                e.attribute(null, "", pick(PLAIN_ATTRIBUTES), pick(ATTRIBUTE_VALUES));
            } else {
                String[] a = pick(QUALIFIED_ATTRIBUTES);
                e.attribute(a[0], a[1], a[2], pick(ATTRIBUTE_VALUES));
            }
        }
        int shape = random.nextInt(10);
        if (shape == 0) {
            e.children.add(XmlNode.text("   "));
        } else if (shape > 2) {
            inline(e, levels - 1);
        }
        return e.build();
    }

    /** Some text, CDATA, comments, processing instructions and, while levels remain, extension children. */
    private void inline(Element e, int levels) {
        for (int i = random.nextInt(4); i > 0; i--) {
            int kind = random.nextInt(levels > 0 ? 7 : 5);
            if (kind < 2) {
                e.children.add(XmlNode.text(pick(TEXTS)));
            } else if (kind == 2) {
                e.children.add(XmlNode.cdata(pick(CDATAS)));
            } else if (kind == 3) {
                e.children.add(XmlNode.comment(pick(COMMENTS)));
            } else if (kind == 4) {
                e.children.add(XmlNode.processingInstruction("pi", pick("data", "")));
            } else {
                e.children.add(extension(e.scope, levels));
            }
        }
    }

    private void extraAttributes(Element e) {
        if (chance(30)) {
            e.attribute(null, "", pick(PLAIN_ATTRIBUTES), pick(ATTRIBUTE_VALUES));
        }
        if (chance(15)) {
            String[] a = pick(QUALIFIED_ATTRIBUTES);
            e.attribute(a[0], a[1], a[2], pick(ATTRIBUTE_VALUES));
        }
    }

    private String atomText() {
        return pick(TEXTS);
    }

    private String date() {
        if (chance(20)) {
            return pick(UNPARSABLE_DATES);
        }
        String zone = chance(50) ? "Z" : String.format(Locale.ROOT, "%s%02d:%02d", chance(50) ? "+" : "-",
            random.nextInt(15), pick(0, 30, 45));
        String fraction = chance(40) ? "." + (random.nextInt(999) + 1) : "";
        return String.format(Locale.ROOT, "%04d-%02d-%02dT%02d:%02d:%02d%s%s", 1970 + random.nextInt(60),
            1 + random.nextInt(12), 1 + random.nextInt(28), random.nextInt(24), random.nextInt(60),
            random.nextInt(60), fraction, zone);
    }

    private Element atomElement(Map<String, String> scope, String name) {
        // most elements share the document's prefix, some use another to exercise redeclarations
        return new Element(scope, ATOM, chance(85) ? atomPrefix : pick("", "a", "atom"), name);
    }

    private int count() {
        int r = random.nextInt(10);
        return r < 3 ? 0 : r < 8 ? 1 : 2;
    }

    private boolean chance(int percent) {
        return random.nextInt(100) < percent;
    }

    @SafeVarargs
    private final <T> T pick(T... values) {
        return values[random.nextInt(values.length)];
    }

    /** An element being built; binds the prefixes it uses, declaring them only when the scope differs. */
    private static final class Element {
        final Map<String, String> scope;
        final String namespace;
        final String prefix;
        final String name;
        final List<Attribute> attributes = new ArrayList<>();
        final List<Declaration> declarations = new ArrayList<>();
        final List<XmlNode> children = new ArrayList<>();
        /** Prefixes already used by this start tag and what they stand for. */
        private final Map<String, String> used = new HashMap<>();

        Element(Map<String, String> parentScope, String namespace, String prefix, String name) {
            this.scope = new HashMap<>(parentScope);
            this.namespace = namespace;
            this.prefix = namespace != null && redeclaresAmbiguously(parentScope, prefix, namespace) ? "z" : prefix;
            this.name = name;
            bind(this.prefix, namespace);
        }

        // Glassfish jaxb-runtime bug, issue #224: writes an attribute with the shadowed prefix when a prefix is
        // redeclared to another URI while its previous URI is also bound to a second prefix in scope.
        private static boolean redeclaresAmbiguously(Map<String, String> scope, String prefix, String uri) {
            String old = scope.get(prefix);
            return old != null && !old.isEmpty() && !old.equals(uri)
                && scope.entrySet().stream().anyMatch(b -> !b.getKey().equals(prefix) && b.getValue().equals(old));
        }

        private void bind(String prefix, String namespace) {
            String uri = namespace == null ? "" : namespace;
            used.put(prefix, uri);
            if (!scope.getOrDefault(prefix, "").equals(uri)) {
                declarations.add(new Declaration(prefix, uri));
                scope.put(prefix, uri);
            }
        }

        /** Adds an attribute unless its prefix or expanded name clashes with this start tag. */
        void attribute(String namespace, String prefix, String name, String value) {
            if (namespace != null && !namespace.equals(used.getOrDefault(prefix, namespace))) {
                return;
            }
            if (namespace != null && redeclaresAmbiguously(scope, prefix, namespace)) {
                return;
            }
            for (Attribute a : attributes) {
                if (a.name.equals(name) && java.util.Objects.equals(a.namespace, namespace)) {
                    return;
                }
            }
            if (namespace != null) {
                bind(prefix, namespace);
            }
            attributes.add(new Attribute(namespace, prefix, name, value));
        }

        XmlNode build() {
            return XmlNode.element(namespace, prefix, name, attributes, declarations, children);
        }
    }
}

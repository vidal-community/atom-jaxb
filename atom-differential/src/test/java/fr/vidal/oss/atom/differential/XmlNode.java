package fr.vidal.oss.atom.differential;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

/** Immutable XML tree that renders itself, so that a failing document can be shrunk node by node. */
public final class XmlNode {

    public enum Kind { ELEMENT, TEXT, CDATA, COMMENT, PROCESSING_INSTRUCTION }

    /** An attribute; {@code namespace} null means unqualified. */
    public static final class Attribute {
        public final String namespace;
        public final String prefix;
        public final String name;
        public final String value;

        public Attribute(String namespace, String prefix, String name, String value) {
            this.namespace = namespace;
            this.prefix = prefix;
            this.name = name;
            this.value = value;
        }
    }

    /** A namespace declaration; an empty prefix is the default namespace, an empty uri undeclares it. */
    public static final class Declaration {
        public final String prefix;
        public final String uri;

        public Declaration(String prefix, String uri) {
            this.prefix = prefix;
            this.uri = uri;
        }
    }

    public final Kind kind;
    /** Element namespace, null for none. */
    public final String namespace;
    /** Element prefix, empty for none. */
    public final String prefix;
    /** Element local name, or the target of a processing instruction. */
    public final String name;
    /** Text, CDATA or comment content, or the data of a processing instruction. */
    public final String text;
    public final List<Attribute> attributes;
    public final List<Declaration> declarations;
    public final List<XmlNode> children;

    private XmlNode(Kind kind, String namespace, String prefix, String name, String text,
                    List<Attribute> attributes, List<Declaration> declarations, List<XmlNode> children) {
        this.kind = kind;
        this.namespace = namespace;
        this.prefix = prefix;
        this.name = name;
        this.text = text;
        this.attributes = Collections.unmodifiableList(new ArrayList<>(attributes));
        this.declarations = Collections.unmodifiableList(new ArrayList<>(declarations));
        this.children = Collections.unmodifiableList(new ArrayList<>(children));
    }

    public static XmlNode element(String namespace, String prefix, String name, List<Attribute> attributes,
                                  List<Declaration> declarations, List<XmlNode> children) {
        return new XmlNode(Kind.ELEMENT, namespace, prefix, name, null, attributes, declarations, children);
    }

    public static XmlNode text(String text) {
        return leaf(Kind.TEXT, null, text);
    }

    public static XmlNode cdata(String text) {
        if (text.contains("]]>")) {
            throw new IllegalArgumentException("CDATA cannot hold ]]>: " + text);
        }
        return leaf(Kind.CDATA, null, text);
    }

    public static XmlNode comment(String text) {
        if (text.contains("--") || text.endsWith("-")) {
            throw new IllegalArgumentException("Illegal comment: " + text);
        }
        return leaf(Kind.COMMENT, null, text);
    }

    public static XmlNode processingInstruction(String target, String data) {
        if (data.contains("?>") || target.equalsIgnoreCase("xml")) {
            throw new IllegalArgumentException("Illegal processing instruction: " + target + " " + data);
        }
        return leaf(Kind.PROCESSING_INSTRUCTION, target, data);
    }

    private static XmlNode leaf(Kind kind, String name, String text) {
        return new XmlNode(kind, null, "", name, text, List.of(), List.of(), List.of());
    }

    public boolean isElement() {
        return kind == Kind.ELEMENT;
    }

    /** This node and all its descendants, in document order. */
    public Stream<XmlNode> walk() {
        return Stream.concat(Stream.of(this), children.stream().flatMap(XmlNode::walk));
    }

    public String render() {
        StringBuilder out = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        render(out);
        return out.toString();
    }

    private void render(StringBuilder out) {
        switch (kind) {
            case TEXT:
                escape(out, text, false);
                return;
            case CDATA:
                out.append("<![CDATA[").append(text).append("]]>");
                return;
            case COMMENT:
                out.append("<!--").append(text).append("-->");
                return;
            case PROCESSING_INSTRUCTION:
                out.append("<?").append(name).append(text.isEmpty() ? "" : " " + text).append("?>");
                return;
            default:
        }
        String qname = prefix.isEmpty() ? name : prefix + ":" + name;
        out.append('<').append(qname);
        for (Declaration d : declarations) {
            out.append(d.prefix.isEmpty() ? " xmlns" : " xmlns:" + d.prefix).append("=\"");
            escape(out, d.uri, true);
            out.append('"');
        }
        for (Attribute a : attributes) {
            out.append(' ').append(a.prefix.isEmpty() ? a.name : a.prefix + ":" + a.name).append("=\"");
            escape(out, a.value, true);
            out.append('"');
        }
        if (children.isEmpty()) {
            out.append("/>");
            return;
        }
        out.append('>');
        children.forEach(c -> c.render(out));
        out.append("</").append(qname).append('>');
    }

    private static void escape(StringBuilder out, String s, boolean attribute) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '&') {
                out.append("&amp;");
            } else if (c == '<') {
                out.append("&lt;");
            } else if (c == '>') {
                out.append("&gt;");
            } else if (c == '"' && attribute) {
                out.append("&quot;");
            } else {
                out.append(c);
            }
        }
    }

    /**
     * Every tree obtained by removing exactly one attribute or one child node (with its subtree) anywhere
     * below the root. Namespace declarations stay, so what remains is still well-formed.
     */
    public List<XmlNode> withoutOneNode() {
        List<XmlNode> out = new ArrayList<>();
        if (!isElement()) {
            return out;
        }
        for (int i = 0; i < attributes.size(); i++) {
            List<Attribute> rest = new ArrayList<>(attributes);
            rest.remove(i);
            out.add(element(namespace, prefix, name, rest, declarations, children));
        }
        for (int i = 0; i < children.size(); i++) {
            List<XmlNode> rest = new ArrayList<>(children);
            rest.remove(i);
            out.add(element(namespace, prefix, name, attributes, declarations, rest));
        }
        for (int i = 0; i < children.size(); i++) {
            for (XmlNode smaller : children.get(i).withoutOneNode()) {
                List<XmlNode> rest = new ArrayList<>(children);
                rest.set(i, smaller);
                out.add(element(namespace, prefix, name, attributes, declarations, rest));
            }
        }
        return out;
    }
}

package fr.vidal.oss.jaxb.atom.core;

import static javax.xml.stream.XMLStreamConstants.CDATA;
import static javax.xml.stream.XMLStreamConstants.CHARACTERS;
import static javax.xml.stream.XMLStreamConstants.END_ELEMENT;
import static javax.xml.stream.XMLStreamConstants.SPACE;
import static javax.xml.stream.XMLStreamConstants.START_ELEMENT;

import java.time.DateTimeException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.xml.XMLConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

// Reads what atom-jaxb's Unmarshaller reads, extension elements as its
// ExtensionElementStreamReader does: a top-level extension carries every
// namespace in scope as an xmlns attribute, a nested one only those it declares
// anew, attributes sorted by qualified name, and an extension holding an element
// without namespace, or empty without attribute, is dropped. Atom fields are lenient.
final class AtomReader {

    private static final String ATOM = "http://www.w3.org/2005/Atom";
    private static final Comparator<Attribute> DOM_ORDER = Comparator.comparing(AtomReader::qualifiedName);

    private AtomReader() {
    }

    static Object read(XMLStreamReader reader) throws XMLStreamException {
        int event = reader.getEventType();
        while (event != START_ELEMENT) {
            if (!reader.hasNext()) {
                throw new XMLStreamException("No root element");
            }
            event = reader.next();
        }
        Map<String, String> scope = declarations(reader);
        if (isAtom(reader, "feed")) {
            return feed(reader, scope);
        }
        if (isAtom(reader, "entry")) {
            return entry(reader, scope);
        }
        throw new XMLStreamException("Expected an Atom feed or entry, got " + reader.getName(), reader.getLocation());
    }

    private static Feed feed(XMLStreamReader reader, Map<String, String> scope) throws XMLStreamException {
        Feed.Builder feed = Feed.builder();
        for (int event = reader.next(); event != END_ELEMENT; event = reader.next()) {
            if (event != START_ELEMENT) {
                continue;
            }
            String name = ATOM.equals(reader.getNamespaceURI()) ? reader.getLocalName() : "";
            switch (name) {
                case "title": feed.withTitle(text(reader)); break;
                case "subtitle": feed.withSubtitle(text(reader)); break;
                case "link": feed.addLink(link(reader)); break;
                case "id": feed.withId(text(reader)); break;
                case "author": feed.withAuthor(author(reader)); break;
                case "contributor": feed.addContributor(contributor(reader)); break;
                case "updated": { Date date = date(reader); if (date != null) feed.withUpdateDate(date); } break;
                case "entry": feed.addEntry(entry(reader, withDeclarations(scope, reader))); break;
                default:
                    ExtensionElement extension = topLevelExtension(reader, scope);
                    if (extension != null) {
                        feed.addExtensionElement(extension);
                    }
            }
        }
        return feed.buildUnchecked();
    }

    private static Entry entry(XMLStreamReader reader, Map<String, String> scope) throws XMLStreamException {
        Entry.Builder entry = Entry.builder();
        for (int i = 0; i < reader.getAttributeCount(); i++) {
            // The JAXB runtime drops the xsi:* attributes of an entry, but not those of extension elements.
            if (!XMLConstants.W3C_XML_SCHEMA_INSTANCE_NS_URI.equals(reader.getAttributeNamespace(i))) {
                entry.addAttribute(attribute(reader, i));
            }
        }
        for (int event = reader.next(); event != END_ELEMENT; event = reader.next()) {
            if (event != START_ELEMENT) {
                continue;
            }
            String name = ATOM.equals(reader.getNamespaceURI()) ? reader.getLocalName() : "";
            switch (name) {
                case "title": entry.withTitle(text(reader)); break;
                case "link": entry.addLink(link(reader)); break;
                case "category": entry.addCategory(category(reader)); break;
                case "author": entry.withAuthor(author(reader)); break;
                case "contributor": entry.addContributor(contributor(reader)); break;
                case "id": entry.withId(text(reader)); break;
                case "published": { Date date = date(reader); if (date != null) entry.withPublishedDate(date); } break;
                case "updated": { Date date = date(reader); if (date != null) entry.withUpdateDate(date); } break;
                case "summary": entry.withSummary(summary(reader)); break;
                case "content": entry.withContents(contents(reader)); break;
                default:
                    ExtensionElement extension = topLevelExtension(reader, scope);
                    if (extension != null) {
                        entry.addExtensionElement(extension);
                    }
            }
        }
        return entry.buildUnchecked();
    }

    private static Link link(XMLStreamReader reader) throws XMLStreamException {
        Link.Builder link = Link.builder(attribute(reader, "href"))
            .withRel(rel(attribute(reader, "rel")))
            .withType(attribute(reader, "type"))
            .withTitle(attribute(reader, "title"));
        text(reader);
        return link.buildUnchecked();
    }

    // JAXB reads a value outside the enum as no rel at all.
    private static LinkRel rel(String rel) {
        if (rel == null) {
            return null;
        }
        try {
            return LinkRel.valueOf(rel);
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }

    private static Category category(XMLStreamReader reader) throws XMLStreamException {
        // JAXB starts from a Category with term "", kept when the attribute is missing.
        String term = attribute(reader, "term");
        Category.Builder category = Category.builder(term == null ? "" : term).withScheme(attribute(reader, "scheme"));
        text(reader);
        return category.build();
    }

    private static Summary summary(XMLStreamReader reader) throws XMLStreamException {
        String type = attribute(reader, "type");
        return Summary.builder().withType(type).withValue(text(reader)).build();
    }

    private static Contents contents(XMLStreamReader reader) throws XMLStreamException {
        String type = attribute(reader, "type");
        return Contents.builder()
            .withType(type == null ? null : ContentType.builder(type).build())
            .withContents(text(reader))
            .build();
    }

    private static Author author(XMLStreamReader reader) throws XMLStreamException {
        String[] person = person(reader);
        return Author.builder(person[0]).withEmail(person[1]).buildUnchecked();
    }

    private static Contributor contributor(XMLStreamReader reader) throws XMLStreamException {
        String[] person = person(reader);
        return Contributor.builder(person[0]).withEmail(person[1]).buildUnchecked();
    }

    // name and email; any other child is ignored.
    private static String[] person(XMLStreamReader reader) throws XMLStreamException {
        String[] person = new String[2];
        for (int event = reader.next(); event != END_ELEMENT; event = reader.next()) {
            if (event != START_ELEMENT) {
                continue;
            }
            if (isAtom(reader, "name")) {
                person[0] = text(reader);
            } else if (isAtom(reader, "email")) {
                person[1] = text(reader);
            } else {
                text(reader);
            }
        }
        return person;
    }

    // JAXB reports an unparsable date to its event handler, which goes on: no date, and a
    // date read before from the same element stays.
    private static Date date(XMLStreamReader reader) throws XMLStreamException {
        try {
            return AtomDates.parse(text(reader));
        } catch (DateTimeException | IllegalArgumentException unparsable) {
            return null;
        }
    }

    // The text directly under the current element after its last child element, as JAXB
    // keeps it; child elements are skipped.
    private static String text(XMLStreamReader reader) throws XMLStreamException {
        StringBuilder text = new StringBuilder();
        int depth = 0;
        for (int event = reader.next(); depth > 0 || event != END_ELEMENT; event = reader.next()) {
            if (event == START_ELEMENT) {
                if (depth == 0) {
                    text.setLength(0);
                }
                depth++;
            } else if (event == END_ELEMENT) {
                depth--;
            } else if (depth == 0 && isText(event)) {
                text.append(reader.getTextCharacters(), reader.getTextStart(), reader.getTextLength());
            }
        }
        return text.toString();
    }

    private static ExtensionElement topLevelExtension(XMLStreamReader reader, Map<String, String> scope) throws XMLStreamException {
        Map<String, String> inScope = withDeclarations(scope, reader);
        Map<String, String> declared = new HashMap<>(inScope);
        // The DOM root JAXB builds never carries an empty default namespace declaration.
        declared.remove("", "");
        return extension(reader, inScope, declared);
    }

    // At a START_ELEMENT, reads up to its END_ELEMENT. scope holds the namespaces
    // in effect, declared those written as xmlns attributes. Returns null when the
    // element or one of its descendants has no namespace or is empty without
    // attribute: JAXB drops the outermost extension then.
    private static ExtensionElement extension(XMLStreamReader reader, Map<String, String> scope, Map<String, String> declared) throws XMLStreamException {
        String tagName = reader.getLocalName();
        String uri = emptyToNull(reader.getNamespaceURI());
        Namespace namespace = uri == null ? null : Namespace.builder(uri).withPrefix(emptyToNull(reader.getPrefix())).build();
        List<Attribute> attributes = attributes(reader, declared);
        boolean dropped = namespace == null;

        List<ExtensionElement> children = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        for (int event = reader.next(); event != END_ELEMENT; event = reader.next()) {
            if (event == START_ELEMENT) {
                Map<String, String> own = declarations(reader);
                Map<String, String> childScope = scope;
                if (!own.isEmpty()) {
                    childScope = new HashMap<>(scope);
                    childScope.putAll(own);
                }
                ExtensionElement child = extension(reader, childScope, newlyDeclared(scope, own));
                dropped |= child == null;
                children.add(child);
            } else if (isText(event)) {
                text.append(reader.getTextCharacters(), reader.getTextStart(), reader.getTextLength());
            }
        }

        if (children.isEmpty() && text.length() == 0 && attributes.isEmpty()) {
            dropped = true;
        }
        if (dropped) {
            return null;
        }
        ExtensionElement.Builder<?, ?> builder = children.isEmpty() && text.length() > 0
            ? ExtensionElements.simpleElement(tagName, text.toString())
            : ExtensionElements.structuredElement(tagName, children);
        return builder.withNamespace(namespace).addAttributes(attributes).build();
    }

    // Like the DOM serializer, skips a declaration repeating the binding in effect.
    private static Map<String, String> newlyDeclared(Map<String, String> scope, Map<String, String> own) {
        Map<String, String> declared = new HashMap<>();
        for (Map.Entry<String, String> binding : own.entrySet()) {
            String inScope = scope.get(binding.getKey());
            if (!binding.getValue().equals(inScope == null ? "" : inScope)) {
                declared.put(binding.getKey(), binding.getValue());
            }
        }
        return declared;
    }

    private static List<Attribute> attributes(XMLStreamReader reader, Map<String, String> declared) {
        List<Attribute> attributes = new ArrayList<>();
        for (Map.Entry<String, String> binding : declared.entrySet()) {
            String prefix = binding.getKey();
            attributes.add(prefix.isEmpty()
                ? Attribute.builder(XMLConstants.XMLNS_ATTRIBUTE, binding.getValue())
                    .withNamespace(Namespace.builder(XMLConstants.XMLNS_ATTRIBUTE_NS_URI).build()).build()
                : Attribute.builder(prefix, binding.getValue())
                    .withNamespace(Namespace.builder(XMLConstants.XMLNS_ATTRIBUTE_NS_URI).withPrefix(XMLConstants.XMLNS_ATTRIBUTE).build()).build());
        }
        for (int i = 0; i < reader.getAttributeCount(); i++) {
            attributes.add(attribute(reader, i));
        }
        attributes.sort(DOM_ORDER);
        return attributes;
    }

    private static Attribute attribute(XMLStreamReader reader, int index) {
        Attribute.Builder attribute = Attribute.builder(reader.getAttributeLocalName(index), reader.getAttributeValue(index));
        String uri = emptyToNull(reader.getAttributeNamespace(index));
        if (uri != null) {
            attribute.withNamespace(Namespace.builder(uri).withPrefix(emptyToNull(reader.getAttributePrefix(index))).build());
        }
        return attribute.build();
    }

    // An attribute without namespace, as JAXB maps them.
    private static String attribute(XMLStreamReader reader, String name) {
        for (int i = 0; i < reader.getAttributeCount(); i++) {
            if (name.equals(reader.getAttributeLocalName(i)) && emptyToNull(reader.getAttributeNamespace(i)) == null) {
                return reader.getAttributeValue(i);
            }
        }
        return null;
    }

    private static Map<String, String> withDeclarations(Map<String, String> scope, XMLStreamReader reader) {
        Map<String, String> own = declarations(reader);
        if (own.isEmpty()) {
            return scope;
        }
        Map<String, String> inScope = new HashMap<>(scope);
        inScope.putAll(own);
        return inScope;
    }

    private static Map<String, String> declarations(XMLStreamReader reader) {
        int count = reader.getNamespaceCount();
        if (count == 0) {
            return Collections.emptyMap();
        }
        Map<String, String> declarations = new HashMap<>();
        for (int i = 0; i < count; i++) {
            String prefix = reader.getNamespacePrefix(i);
            String uri = reader.getNamespaceURI(i);
            declarations.put(prefix == null ? "" : prefix, uri == null ? "" : uri);
        }
        return declarations;
    }

    private static boolean isAtom(XMLStreamReader reader, String localName) {
        return ATOM.equals(reader.getNamespaceURI()) && localName.equals(reader.getLocalName());
    }

    private static boolean isText(int event) {
        return event == CHARACTERS || event == CDATA || event == SPACE;
    }

    private static String qualifiedName(Attribute attribute) {
        Namespace namespace = attribute.getNamespace();
        return namespace == null || namespace.prefix() == null ? attribute.getName() : namespace.prefix() + ":" + attribute.getName();
    }

    private static String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
}

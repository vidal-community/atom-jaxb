package fr.vidal.oss.jaxb.atom.core;

import static javax.xml.XMLConstants.XMLNS_ATTRIBUTE;
import static javax.xml.XMLConstants.XMLNS_ATTRIBUTE_NS_URI;
import static javax.xml.XMLConstants.XML_NS_PREFIX;
import static javax.xml.XMLConstants.XML_NS_URI;

import com.ctc.wstx.io.WstxInputData;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.xml.namespace.QName;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

/** Writes the model as atom-jaxb does, on a non-repairing writer. */
final class AtomWriter {

    private static final String ATOM_NAMESPACE_URI = "http://www.w3.org/2005/Atom";
    // JAXB writes an attribute namespace without prefix as prefix "null".
    private static final String NULL_PREFIX = "null";
    private static final Comparator<Attribute> BY_QUALIFIED_NAME = Comparator.comparing(attribute ->
        attribute.getNamespace() == null ? attribute.getName() : attribute.getNamespace().prefix() + ":" + attribute.getName());

    private final XMLStreamWriter writer;
    // Prefixes each open feed, entry or extension element uses or declares, the current one
    // first: to refuse binding one twice on a tag, and to know what is in scope, which the
    // writer's NamespaceContext does not tell (the JDK's reports bindings it never wrote).
    private final Deque<Map<String, String>> bindings = new ArrayDeque<>();
    // Prefixes and URIs the open start tag declares, in turn: JAXB writes them after the attributes.
    private final List<String> declarations = new ArrayList<>();
    private String startTag;

    AtomWriter(XMLStreamWriter writer) {
        this.writer = writer;
    }

    void write(Object feedOrEntry) throws XMLStreamException {
        if (!(feedOrEntry instanceof Feed || feedOrEntry instanceof Entry)) {
            throw new IllegalArgumentException("Expected a Feed or an Entry, got " + feedOrEntry);
        }
        writer.writeStartDocument("UTF-8", "1.0");
        if (feedOrEntry instanceof Feed) {
            feed((Feed) feedOrEntry);
        } else {
            entry((Entry) feedOrEntry);
        }
        writer.writeEndDocument();
        writer.flush();
    }

    private void feed(Feed feed) throws XMLStreamException {
        atomStart("feed");
        writeDeclarations();
        textElement("title", feed.getTitle());
        textElement("subtitle", feed.getSubtitle());
        for (Link link : feed.getLinks()) {
            if (link != null) {
                link(link);
            }
        }
        textElement("id", feed.getId());
        if (feed.getAuthor() != null) {
            person("author", feed.getAuthor().getName(), feed.getAuthor().getEmail());
        }
        for (Contributor contributor : feed.getContributors()) {
            if (contributor != null) {
                person("contributor", contributor.getName(), contributor.getEmail());
            }
        }
        dateElement("updated", feed.getUpdateDate());
        extensionElements(feed.getExtensionElements());
        for (Entry entry : feed.getEntries()) {
            if (entry != null) {
                entry(entry);
            }
        }
        endTag();
    }

    private void entry(Entry entry) throws XMLStreamException {
        atomStart("entry");
        for (QName name : entry.getAdditionalAttributes().keySet()) {
            declareAttributePrefix(name.getPrefix(), name.getNamespaceURI());
        }
        for (Map.Entry<QName, String> attribute : entry.getAdditionalAttributes().entrySet()) {
            QName name = attribute.getKey();
            namespacedAttribute(name.getPrefix(), name.getNamespaceURI(), name.getLocalPart(), attribute.getValue());
        }
        writeDeclarations();
        textElement("title", entry.getTitle());
        for (Link link : entry.getLinks()) {
            if (link != null) {
                link(link);
            }
        }
        for (Category category : entry.getCategories()) {
            if (category != null) {
                writer.writeStartElement(ATOM_NAMESPACE_URI, "category");
                attribute("term", category.getTerm());
                attribute("scheme", category.getScheme());
                writer.writeEndElement();
            }
        }
        if (entry.getAuthor() != null) {
            person("author", entry.getAuthor().getName(), entry.getAuthor().getEmail());
        }
        for (Contributor contributor : entry.getContributors()) {
            if (contributor != null) {
                person("contributor", contributor.getName(), contributor.getEmail());
            }
        }
        textElement("id", entry.getId());
        dateElement("published", entry.getPublishedDate());
        dateElement("updated", entry.getUpdateDate());
        Summary summary = entry.getSummary();
        if (summary != null) {
            typedText("summary", summary.getType(), summary.getValue());
        }
        Contents contents = entry.getContents();
        if (contents != null) {
            typedText("content", contents.getType() == null ? null : contents.getType().getType(), contents.getContents());
        }
        extensionElements(entry.getExtensionElements());
        endTag();
    }

    // The root binds Atom as default namespace; an entry inside a feed finds it in scope.
    private void atomStart(String localName) throws XMLStreamException {
        writer.writeStartElement("", localName, ATOM_NAMESPACE_URI);
        startTag(localName);
        declare("", ATOM_NAMESPACE_URI);
    }

    private void link(Link link) throws XMLStreamException {
        writer.writeStartElement(ATOM_NAMESPACE_URI, "link");
        // The order JAXB writes them in: clients may match the text.
        attribute("rel", link.getRel() == null ? null : link.getRel().name());
        attribute("type", link.getType());
        attribute("href", link.getHref());
        attribute("title", link.getTitle());
        writer.writeEndElement();
    }

    private void person(String localName, String name, String email) throws XMLStreamException {
        writer.writeStartElement(ATOM_NAMESPACE_URI, localName);
        textElement("name", name);
        textElement("email", email);
        writer.writeEndElement();
    }

    private void typedText(String localName, String type, String value) throws XMLStreamException {
        writer.writeStartElement(ATOM_NAMESPACE_URI, localName);
        attribute("type", type);
        if (value != null) {
            writer.writeCharacters(value);
        }
        writer.writeEndElement();
    }

    private void dateElement(String localName, Date date) throws XMLStreamException {
        if (date != null) {
            textElement(localName, AtomDates.format(date));
        }
    }

    private void textElement(String localName, String value) throws XMLStreamException {
        if (value != null) {
            writer.writeStartElement(ATOM_NAMESPACE_URI, localName);
            writer.writeCharacters(value);
            writer.writeEndElement();
        }
    }

    private void attribute(String localName, String value) throws XMLStreamException {
        if (value != null) {
            writer.writeAttribute(localName, value);
        }
    }

    private void extensionElements(Collection<ExtensionElement> extensionElements) throws XMLStreamException {
        for (ExtensionElement extensionElement : extensionElements) {
            if (extensionElement != null) {
                extensionElement(extensionElement);
            }
        }
    }

    // Follows atom-jaxb's ExtensionElementAdapter: an unprefixed namespace becomes the
    // default one, an element without namespace undeclares the default with xmlns="".
    private void extensionElement(ExtensionElement extensionElement) throws XMLStreamException {
        // Other subclasses only write through toJAXBElement, in atom-jaxb. Untested here:
        // a subclass cannot compile without JAXBElement, kept off this module's classpath.
        if (!(extensionElement instanceof SimpleElement || extensionElement instanceof StructuredElement)) {
            throw new XMLStreamException("Unsupported extension element " + extensionElement.getClass().getName()
                + ": only SimpleElement and StructuredElement can be written without JAXB");
        }
        QName name = extensionElement.qualifiedName();
        requireName(name.getLocalPart());
        writer.writeStartElement(name.getPrefix(), name.getLocalPart(), name.getNamespaceURI());
        startTag(name.getPrefix().isEmpty() ? name.getLocalPart() : name.getPrefix() + ":" + name.getLocalPart());
        declare(name.getPrefix(), name.getNamespaceURI());
        // As in the DOM of atom-jaxb, an attribute replaces an earlier one with the same name.
        Map<String, Attribute> attributes = new LinkedHashMap<>();
        for (Attribute attribute : extensionElement.attributes()) {
            Namespace namespace = attribute.getNamespace();
            attributes.put((namespace == null ? "" : namespace.uri()) + " " + attribute.getName(), attribute);
        }
        // That DOM also sorts them by qualified name.
        List<Attribute> sorted = new ArrayList<>(attributes.values());
        sorted.sort(BY_QUALIFIED_NAME);
        // Before any attribute, as JAXB does on an OutputStream.
        for (Attribute attribute : sorted) {
            extensionDeclaration(attribute);
        }
        for (Attribute attribute : sorted) {
            extensionAttribute(attribute);
        }
        writeDeclarations();
        if (extensionElement instanceof SimpleElement) {
            writer.writeCharacters(((SimpleElement) extensionElement).value());
        } else if (extensionElement instanceof StructuredElement) {
            extensionElements(((StructuredElement) extensionElement).getExtensionElements());
        }
        endTag();
    }

    private void extensionAttribute(Attribute attribute) throws XMLStreamException {
        Namespace namespace = attribute.getNamespace();
        String uri = namespace == null ? "" : namespace.uri();
        boolean declaration = XMLNS_ATTRIBUTE_NS_URI.equals(uri) || uri.isEmpty() && XMLNS_ATTRIBUTE.equals(attribute.getName());
        if (!declaration) {
            namespacedAttribute(namespace == null ? null : namespace.prefix(), uri, attribute.getName(), attribute.getValue());
        }
    }

    // What the attribute declares: itself when it is an xmlns one, the prefix it needs otherwise.
    private void extensionDeclaration(Attribute attribute) throws XMLStreamException {
        Namespace namespace = attribute.getNamespace();
        String uri = namespace == null ? "" : namespace.uri();
        if (uri.isEmpty() && XMLNS_ATTRIBUTE.equals(attribute.getName())) {
            // As atom-jaxb does: a default namespace declaration, left out when the element has its own.
            if (!bindings.peek().containsKey("")) {
                declare("", attribute.getValue());
            }
        } else if (!XMLNS_ATTRIBUTE_NS_URI.equals(uri)) {
            declareAttributePrefix(namespace == null ? null : namespace.prefix(), uri);
        } else if (XMLNS_ATTRIBUTE.equals(attribute.getName()) && (namespace.prefix() == null || namespace.prefix().isEmpty())) {
            declare("", attribute.getValue());
        } else if (XMLNS_ATTRIBUTE.equals(namespace.prefix())) {
            // declare takes an empty name for the default namespace
            requireName(attribute.getName());
            declare(attribute.getName(), attribute.getValue());
        } else {
            // The DOM of atom-jaxb refuses it too (NAMESPACE_ERR): only xmlns may bind the xmlns namespace.
            throw new XMLStreamException("Attribute " + namespace.prefix() + ":" + attribute.getName()
                + " cannot be in namespace " + XMLNS_ATTRIBUTE_NS_URI + ": only xmlns declarations can");
        }
    }

    private void namespacedAttribute(String prefix, String uri, String localName, String value) throws XMLStreamException {
        requireName(localName);
        if (uri.isEmpty()) {
            if (XMLNS_ATTRIBUTE.equals(localName)) {
                throw new XMLStreamException("An attribute without namespace cannot be named 'xmlns'");
            }
            writer.writeAttribute(localName, value);
            return;
        }
        writer.writeAttribute(attributePrefix(prefix, uri), uri, localName, value);
    }

    private void declareAttributePrefix(String prefix, String uri) throws XMLStreamException {
        if (!uri.isEmpty()) {
            declare(attributePrefix(prefix, uri), uri);
        }
    }

    // XML allows no other prefix for its own namespace, and JAXB writes this one whatever the model says.
    private static String attributePrefix(String prefix, String uri) {
        return XML_NS_URI.equals(uri) ? XML_NS_PREFIX
            : prefix == null || prefix.isEmpty() ? NULL_PREFIX : prefix;
    }

    // The builders do not check names and the writer copies them. XML 1.1 rules, the wider
    // ones: AtomWoodstox.read accepts names of an XML 1.1 document that 1.0 refuses.
    private static void requireName(String name) throws XMLStreamException {
        boolean valid = !name.isEmpty() && WstxInputData.findIllegalNameChar(name, true, true) < 0;
        // Woodstox checks surrogates one by one: codePointAt returns an unpaired one as is.
        for (int i = 0; valid && i < name.length(); i += Character.charCount(name.codePointAt(i))) {
            int codePoint = name.codePointAt(i);
            valid = codePoint < Character.MIN_SURROGATE || codePoint > Character.MAX_SURROGATE;
        }
        if (!valid) {
            throw new XMLStreamException("Invalid XML name '" + name + "'");
        }
    }

    private void startTag(String name) {
        startTag = name;
        bindings.push(new HashMap<>());
    }

    private void endTag() throws XMLStreamException {
        writer.writeEndElement();
        bindings.pop();
    }

    // Prefix "" is the default namespace; a binding already in scope is not repeated.
    // A prefix the start tag already uses for another URI is refused: rebinding it would
    // write a duplicate declaration or move the element to another namespace.
    private void declare(String prefix, String uri) throws XMLStreamException {
        String used = bindings.peek().putIfAbsent(prefix, uri);
        if (used != null) {
            if (used.equals(uri)) {
                return;
            }
            throw new XMLStreamException("Prefix '" + prefix + "' of " + startTag + " is bound to " + used
                + ", cannot bind it to " + uri + " too");
        }
        if (uri.equals(inScope(prefix))) {
            return;
        }
        if (!prefix.isEmpty()) {
            requireName(prefix);
        }
        declarations.add(prefix);
        declarations.add(uri);
    }

    private void writeDeclarations() throws XMLStreamException {
        for (int i = 0; i < declarations.size(); i += 2) {
            String prefix = declarations.get(i);
            String uri = declarations.get(i + 1);
            if (prefix.isEmpty()) {
                writer.writeDefaultNamespace(uri);
                writer.setDefaultNamespace(uri);
            } else {
                writer.writeNamespace(prefix, uri);
                writer.setPrefix(prefix, uri);
            }
        }
        declarations.clear();
    }

    // The URI the enclosing tags bind the prefix to.
    private String inScope(String prefix) {
        Iterator<Map<String, String>> enclosing = bindings.iterator();
        enclosing.next();
        while (enclosing.hasNext()) {
            String uri = enclosing.next().get(prefix);
            if (uri != null) {
                return uri;
            }
        }
        if (XML_NS_PREFIX.equals(prefix)) {
            return XML_NS_URI;
        }
        return prefix.isEmpty() ? "" : null;
    }
}

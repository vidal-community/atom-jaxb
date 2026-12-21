package fr.vidal.oss.jaxb.atom.core;

import javax.xml.bind.Unmarshaller;
import javax.xml.bind.annotation.XmlElement;
import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.xml.XMLConstants;
import javax.xml.namespace.QName;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.stream.util.StreamReaderDelegate;

import static javax.xml.stream.XMLStreamConstants.CDATA;
import static javax.xml.stream.XMLStreamConstants.CHARACTERS;
import static javax.xml.stream.XMLStreamConstants.END_ELEMENT;
import static javax.xml.stream.XMLStreamConstants.SPACE;
import static javax.xml.stream.XMLStreamConstants.START_ELEMENT;

// Hides the extension elements of feeds and entries from JAXB and reads them
// itself, so JAXB never creates the TransformerHandler and DOM it builds for
// each @XmlAnyElement element. What it reads matches ExtensionElementAdapter
// reading that DOM: a top-level element carries every namespace in scope as
// an xmlns attribute, a nested one only those it declares anew, attributes
// come in DOM order, and an element with neither children nor text is an
// empty structured element.
class ExtensionElementStreamReader extends StreamReaderDelegate {

    private static final String ATOM = "http://www.w3.org/2005/Atom";
    private static final QName FEED = new QName(ATOM, "feed");
    private static final QName ENTRY = new QName(ATOM, "entry");
    private static final Set<QName> FEED_ELEMENTS = mappedElements(Feed.class);
    private static final Set<QName> ENTRY_ELEMENTS = mappedElements(Entry.class);
    private static final Comparator<Attribute> DOM_ORDER = Comparator.comparing(ExtensionElementStreamReader::qualifiedName);

    private final Deque<Frame> open = new ArrayDeque<>();
    private List<ExtensionElement> closed;

    ExtensionElementStreamReader(XMLStreamReader reader) {
        super(reader);
        if (reader.getEventType() == START_ELEMENT) {
            open.push(frame());
        }
    }

    Unmarshaller.Listener listener() {
        return new Unmarshaller.Listener() {
            @Override
            public void afterUnmarshal(Object target, Object parent) {
                if (closed == null) {
                    // A feed or an entry this reader does not track: JAXB read its extensions.
                    return;
                }
                if (target instanceof Feed) {
                    ((Feed) target).addExtensionElements(closed);
                } else if (target instanceof Entry) {
                    ((Entry) target).addExtensionElements(closed);
                }
            }
        };
    }

    @Override
    public int next() throws XMLStreamException {
        int event = super.next();
        while (event == START_ELEMENT && isExtension()) {
            Map<String, String> scope = inScope();
            Map<String, String> declared = new HashMap<>(scope);
            // The DOM root JAXB builds never carries an empty default namespace declaration.
            declared.remove("", "");
            ExtensionElement extension = read(scope, declared);
            if (extension != null) {
                open.peek().extensions.add(extension);
            }
            event = super.next();
        }
        if (event == START_ELEMENT) {
            open.push(frame());
        } else if (event == END_ELEMENT && !open.isEmpty()) {
            // JAXB steps past the root's end tag: an enclosing element may end there.
            closed = open.pop().extensions;
        }
        return event;
    }

    private boolean isExtension() {
        Frame parent = open.peek();
        return parent != null && parent.mapped != null && !parent.mapped.contains(getName());
    }

    private Frame frame() {
        Frame parent = open.peek();
        QName name = getName();
        Set<QName> mapped = null;
        if (parent == null || parent.mapped != null) {
            mapped = FEED.equals(name) ? FEED_ELEMENTS : ENTRY.equals(name) ? ENTRY_ELEMENTS : null;
        }
        return new Frame(mapped, declarations());
    }

    private Map<String, String> inScope() {
        Map<String, String> scope = new HashMap<>();
        for (Iterator<Frame> frames = open.descendingIterator(); frames.hasNext(); ) {
            scope.putAll(frames.next().declarations);
        }
        scope.putAll(declarations());
        return scope;
    }

    // At a START_ELEMENT, reads up to its END_ELEMENT. scope holds the
    // namespaces in effect, declared those written as xmlns attributes.
    // Returns null when the element or one of its descendants has no
    // namespace or is empty without attribute, as ExtensionElementAdapter
    // fails on it and JAXB drops the outermost extension.
    private ExtensionElement read(Map<String, String> scope, Map<String, String> declared) throws XMLStreamException {
        String tagName = getLocalName();
        String uri = emptyToNull(getNamespaceURI());
        Namespace namespace = uri == null ? null : Namespace.builder(uri).withPrefix(emptyToNull(getPrefix())).build();
        List<Attribute> attributes = attributes(declared);
        boolean dropped = namespace == null;

        List<ExtensionElement> children = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        for (int event = super.next(); event != END_ELEMENT; event = super.next()) {
            if (event == START_ELEMENT) {
                Map<String, String> own = declarations();
                Map<String, String> childScope = scope;
                if (!own.isEmpty()) {
                    childScope = new HashMap<>(scope);
                    childScope.putAll(own);
                }
                ExtensionElement child = read(childScope, newlyDeclared(scope, own));
                dropped |= child == null;
                children.add(child);
            } else if (event == CHARACTERS || event == CDATA || event == SPACE) {
                text.append(getTextCharacters(), getTextStart(), getTextLength());
            }
        }

        // A structured element with no child and no attribute cannot be built: the DOM
        // path fails on it too (a nested element only carries the xmlns it declares anew).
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
        own.forEach((prefix, uri) -> {
            if (!uri.equals(scope.getOrDefault(prefix, ""))) {
                declared.put(prefix, uri);
            }
        });
        return declared;
    }

    private List<Attribute> attributes(Map<String, String> declared) {
        List<Attribute> attributes = new ArrayList<>();
        declared.forEach((prefix, uri) -> attributes.add(prefix.isEmpty()
            ? Attribute.builder(XMLConstants.XMLNS_ATTRIBUTE, uri).withNamespace(Namespace.builder(XMLConstants.XMLNS_ATTRIBUTE_NS_URI).build()).build()
            : Attribute.builder(prefix, uri).withNamespace(Namespace.builder(XMLConstants.XMLNS_ATTRIBUTE_NS_URI).withPrefix(XMLConstants.XMLNS_ATTRIBUTE).build()).build()));
        for (int i = 0; i < getAttributeCount(); i++) {
            Attribute.Builder attribute = Attribute.builder(getAttributeLocalName(i), getAttributeValue(i));
            String uri = emptyToNull(getAttributeNamespace(i));
            if (uri != null) {
                attribute.withNamespace(Namespace.builder(uri).withPrefix(emptyToNull(getAttributePrefix(i))).build());
            }
            attributes.add(attribute.build());
        }
        attributes.sort(DOM_ORDER);
        return attributes;
    }

    private Map<String, String> declarations() {
        int count = getNamespaceCount();
        if (count == 0) {
            return Collections.emptyMap();
        }
        Map<String, String> declarations = new HashMap<>();
        for (int i = 0; i < count; i++) {
            String prefix = getNamespacePrefix(i);
            String uri = getNamespaceURI(i);
            declarations.put(prefix == null ? "" : prefix, uri == null ? "" : uri);
        }
        return declarations;
    }

    private static String qualifiedName(Attribute attribute) {
        Namespace namespace = attribute.getNamespace();
        return namespace == null || namespace.prefix() == null ? attribute.getName() : namespace.prefix() + ":" + attribute.getName();
    }

    private static String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }

    private static Set<QName> mappedElements(Class<?> type) {
        Set<QName> names = new HashSet<>();
        for (Field field : type.getDeclaredFields()) {
            XmlElement element = field.getAnnotation(XmlElement.class);
            if (element != null) {
                names.add(new QName(ATOM, element.name()));
            }
        }
        return names;
    }

    private static final class Frame {
        // Elements JAXB maps under a feed or an entry, null under any other element.
        final Set<QName> mapped;
        final Map<String, String> declarations;
        final List<ExtensionElement> extensions;

        Frame(Set<QName> mapped, Map<String, String> declarations) {
            this.mapped = mapped;
            this.declarations = declarations;
            this.extensions = mapped == null ? null : new ArrayList<>();
        }
    }
}

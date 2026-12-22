package fr.vidal.oss.jaxb.atom.core;

import static javax.xml.XMLConstants.XMLNS_ATTRIBUTE;
import static javax.xml.XMLConstants.XMLNS_ATTRIBUTE_NS_URI;

import java.util.Collection;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBElement;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.annotation.adapters.XmlAdapter;
import javax.xml.namespace.QName;
import org.w3c.dom.Attr;
import org.w3c.dom.Document;
import org.w3c.dom.DocumentFragment;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.w3c.dom.Text;

/**
 * Not thread-safe: an instance builds its elements in one shared DOM document.
 * JAXB creates one per {@code Marshaller}; an instance given to
 * {@code Marshaller.setAdapter} must not be shared between threads.
 */
public class ExtensionElementAdapter extends XmlAdapter<Object, ExtensionElement> {

    private static final String ATOM_NAMESPACE_URI = "http://www.w3.org/2005/Atom";

    // JAXB creates one adapter per Marshaller, which is used by one thread at a
    // time, so its elements can share a document: creating one reads a system
    // property under doPrivileged, which was the top cost of writing a feed.
    private Document document;

    // A JAXBElement is written by JAXB itself, while a DOM element goes through
    // an identity transformer, which cost about half of writing a feed. The DOM
    // stays for what JAXB would write differently: attribute prefixes (it picks
    // its own), empty values (no self-closing tag), namespaces without prefix.
    // The DOM is built directly: going through a JAXB marshaller cost a new
    // Marshaller and a DOM per extension element, nested ones included.
    @Override
    public Object marshal(ExtensionElement extensionElement) {
        if (extensionElement == null) {
            return null;
        }
        if (isWrittenAlikeByJaxb(extensionElement)) {
            return new JAXBElement<>(extensionElement.qualifiedName(), String.class, ((SimpleElement) extensionElement).value());
        }
        if (document == null) {
            document = ExtensionElementDomHandler.newDocument();
        }
        return element(document, extensionElement);
    }

    private static boolean isWrittenAlikeByJaxb(ExtensionElement extensionElement) {
        if (!(extensionElement instanceof SimpleElement)
            || !extensionElement.attributes().isEmpty()
            || ((SimpleElement) extensionElement).value().isEmpty()) {
            return false;
        }
        Namespace namespace = extensionElement.namespace();
        // JAXB drops the prefix of a URI already bound in scope, as Atom is by default on feed and entry.
        return namespace == null
            || (namespace.prefix() != null && !namespace.prefix().isEmpty() && !ATOM_NAMESPACE_URI.equals(namespace.uri()));
    }

    private Element element(Document document, ExtensionElement extensionElement) {
        if (!(extensionElement instanceof SimpleElement || extensionElement instanceof StructuredElement)) {
            Element element = marshalled(document, extensionElement);
            addAttributes(element, extensionElement);
            return element;
        }
        QName name = extensionElement.qualifiedName();
        String uri = name.getNamespaceURI();
        String prefix = name.getPrefix();
        Element element = document.createElementNS(
            uri.isEmpty() ? null : uri,
            prefix.isEmpty() ? name.getLocalPart() : prefix + ":" + name.getLocalPart()
        );

        if (extensionElement instanceof SimpleElement) {
            String value = ((SimpleElement) extensionElement).value();
            if (!value.isEmpty()) {
                element.appendChild(document.createTextNode(value));
            }
        } else {
            for (ExtensionElement child : ((StructuredElement) extensionElement).getExtensionElements()) {
                if (child != null) {
                    element.appendChild(element(document, child));
                }
            }
        }

        addAttributes(element, extensionElement);
        return element;
    }

    private void addAttributes(Element element, ExtensionElement extensionElement) {
        for (Attribute attribute : extensionElement.attributes()) {
            addAttribute(element, attribute);
        }
    }

    private void addAttribute(Element element, Attribute attribute) {
        Namespace namespace = attribute.getNamespace();
        String attributeName = attribute.getName();
        String attributeValue = attribute.getValue();

        if (namespace == null) {
            element.setAttribute(attributeName, attributeValue);
            return;
        }

        if (XMLNS_ATTRIBUTE.equals(attributeName) && namespace.prefix() == null && XMLNS_ATTRIBUTE_NS_URI.equals(namespace.uri())) {
            // A default namespace declaration is read as an attribute without prefix: it is
            // written back as xmlns, not prefix:name, which gave null:xmlns.
            element.setAttributeNS(XMLNS_ATTRIBUTE_NS_URI, XMLNS_ATTRIBUTE, attributeValue);
            return;
        }
        element.setAttributeNS(
            namespace.uri(),
            namespace.prefix() + ":" + attributeName,
            attributeValue
        );
    }

    // A subclass of ExtensionElement defined outside this library is still
    // written through its toJAXBElement(), with the context it always used.
    @SuppressWarnings("deprecation")
    private static Element marshalled(Document document, ExtensionElement extensionElement) {
        try {
            DocumentFragment fragment = document.createDocumentFragment();
            LegacyContext.INSTANCE.createMarshaller().marshal(extensionElement.toJAXBElement(), fragment);
            return (Element) fragment.getFirstChild();
        } catch (JAXBException e) {
            throw new AtomExtensionException("Cannot write extension element " + extensionElement.tagName(), e);
        }
    }

    // Created on first use only: writing SimpleElement and StructuredElement does not need it.
    private static final class LegacyContext {
        private static final JAXBContext INSTANCE;

        static {
            try {
                INSTANCE = JAXBContext.newInstance(StructuredElement.class, SimpleElement.class);
            } catch (JAXBException e) {
                throw new AtomExtensionException("Cannot instantiate JAXBContext for extension elements.", e);
            }
        }
    }

    @Override
    public ExtensionElement unmarshal(Object element) {
        if (element == null) {
            return null;
        }
        if (element instanceof JAXBElement) {
            return simpleElement((JAXBElement<?>) element);
        }
        return extensionElement((Element) element);
    }

    // marshal hands a simple element over as a JAXBElement<String>.
    private static ExtensionElement simpleElement(JAXBElement<?> element) {
        QName name = element.getName();
        ExtensionElement.Builder builder = ExtensionElements.simpleElement(name.getLocalPart(), (String) element.getValue());
        if (!name.getNamespaceURI().isEmpty()) {
            builder.withNamespace(Namespace.builder(name.getNamespaceURI()).withPrefix(name.getPrefix()).build());
        }
        return builder.build();
    }

    private ExtensionElement extensionElement(Node node) {

        ExtensionElement.Builder elementBuilder;
        if (isSimpleElementNode(node)) {
            elementBuilder = ExtensionElements.simpleElement(node.getLocalName(), node.getTextContent());
        } else {
            elementBuilder = ExtensionElements.structuredElement(node.getLocalName(), children(node));
        }

        return elementBuilder
            .withNamespace(namespace(node))
            .addAttributes(attributes(node))
            .build();
    }

    private boolean isSimpleElementNode(Node node) {
        return node.getChildNodes().getLength() == 1
            && isTextualNode(node.getFirstChild());
    }

    private boolean isTextualNode(Node node) {
        return Text.class.isAssignableFrom(node.getClass());
    }

    private Collection<ExtensionElement> children(Node node) {
        return toElements(node.getChildNodes());
    }

    private Collection<ExtensionElement> toElements(NodeList nodes) {
        return IntStream.range(0, nodes.getLength())
            .mapToObj(nodes::item)
            .filter(n -> !isTextualNode(n))
            .map(this::extensionElement)
            .collect(Collectors.toList());
    }

    private Collection<Attribute> attributes(Node node) {
        NamedNodeMap attributes = node.getAttributes();

        return IntStream.range(0, attributes.getLength())
            .mapToObj(attributes::item)
            .map(Attr.class::cast)
            .map(ExtensionElementAdapter::attribute)
            .collect(Collectors.toList());
    }

    private static Attribute attribute(Attr attribute) {
        Attribute.Builder builder = Attribute.builder(attribute.getLocalName(), attribute.getTextContent());
        if (hasProperNamespace(attribute)) {
            builder.withNamespace(namespace(attribute));
        }
        return builder.build();
    }

    private static boolean hasProperNamespace(Attr attribute) {
        return attribute.getNamespaceURI() != null;
    }

    private static Namespace namespace(Node item) {
        return Namespace.builder(item.getNamespaceURI()).withPrefix(item.getPrefix()).build();
    }
}

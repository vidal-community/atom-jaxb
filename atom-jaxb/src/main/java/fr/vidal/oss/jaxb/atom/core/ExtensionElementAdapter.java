package fr.vidal.oss.jaxb.atom.core;

import static javax.xml.XMLConstants.XMLNS_ATTRIBUTE;
import static javax.xml.XMLConstants.XMLNS_ATTRIBUTE_NS_URI;

import java.util.Collection;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import jakarta.xml.bind.annotation.adapters.XmlAdapter;
import javax.xml.namespace.QName;
import org.w3c.dom.Attr;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.w3c.dom.Text;

public class ExtensionElementAdapter extends XmlAdapter<Element, ExtensionElement> {

    // JAXB creates one adapter per Marshaller, which is used by one thread at a
    // time, so its elements can share a document: creating one reads a system
    // property under doPrivileged, which was the top cost of writing a feed.
    private Document document;

    // Builds the DOM directly: going through a JAXB marshaller cost a new
    // Marshaller and a DOM per extension element, nested ones included.
    @Override
    public Element marshal(ExtensionElement extensionElement) {
        if (extensionElement == null) {
            return null;
        }
        if (document == null) {
            document = ExtensionElementDomHandler.newDocument();
        }
        return element(document, extensionElement);
    }

    private Element element(Document document, ExtensionElement extensionElement) {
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

        if (namespace.prefix() == null && XMLNS_ATTRIBUTE_NS_URI.equals(namespace.uri())) {
            // #206: a default namespace declaration is read back without prefix. The DOM refuses
            // null:xmlns except as a rename of an existing xmlns node, which JAXB used to declare.
            element.setAttributeNS(XMLNS_ATTRIBUTE_NS_URI, XMLNS_ATTRIBUTE, attributeValue);
        }
        element.setAttributeNS(
            namespace.uri(),
            namespace.prefix() + ":" + attributeName,
            attributeValue
        );
    }

    @Override
    public ExtensionElement unmarshal(Element element) {
        if (element == null) {
            return null;
        }
        return extensionElement(element);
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

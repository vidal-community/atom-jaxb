package fr.vidal.oss.jaxb.atom.core;

import static org.assertj.core.api.Assertions.assertThat;

import javax.xml.transform.dom.DOMResult;
import org.junit.Test;
import org.w3c.dom.Document;

public class ExtensionElementDomHandlerTest {

    private final ExtensionElementDomHandler handler = new ExtensionElementDomHandler();

    @Test
    public void hands_a_new_empty_document_for_each_element() {
        DOMResult first = handler.createUnmarshaller(null);
        Document firstDocument = (Document) first.getNode();
        firstDocument.appendChild(firstDocument.createElementNS("http://example.org/", "p:first"));

        DOMResult second = handler.createUnmarshaller(null);
        Document secondDocument = (Document) second.getNode();

        assertThat(secondDocument).isNotSameAs(firstDocument);
        assertThat(secondDocument.getFirstChild()).isNull();
        assertThat(firstDocument.getDocumentElement().getLocalName()).isEqualTo("first");
    }
}

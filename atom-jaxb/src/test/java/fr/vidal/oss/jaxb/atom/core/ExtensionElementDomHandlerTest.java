package fr.vidal.oss.jaxb.atom.core;

import static org.assertj.core.api.Assertions.assertThat;

import javax.xml.transform.dom.DOMResult;
import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.DocumentFragment;

public class ExtensionElementDomHandlerTest {

    private final ExtensionElementDomHandler handler = new ExtensionElementDomHandler();

    @Test
    public void hands_a_new_empty_fragment_for_each_element() {
        DOMResult first = handler.createUnmarshaller(null);
        DocumentFragment firstFragment = (DocumentFragment) first.getNode();
        firstFragment.appendChild(firstFragment.getOwnerDocument().createElementNS("http://example.org/", "p:first"));

        DOMResult second = handler.createUnmarshaller(null);
        DocumentFragment secondFragment = (DocumentFragment) second.getNode();

        assertThat(secondFragment).isNotSameAs(firstFragment);
        assertThat(secondFragment.getFirstChild()).isNull();
        assertThat(handler.getElement(first).getLocalName()).isEqualTo("first");
    }

    @Test
    public void gives_each_thread_its_own_document() throws InterruptedException {
        Document[] other = new Document[1];
        Thread thread = new Thread(() -> other[0] = handler.createUnmarshaller(null).getNode().getOwnerDocument());
        thread.start();
        thread.join();

        Document own = handler.createUnmarshaller(null).getNode().getOwnerDocument();

        assertThat(own).isNotNull().isNotSameAs(other[0]);
        assertThat(own).isSameAs(handler.createUnmarshaller(null).getNode().getOwnerDocument());
    }
}

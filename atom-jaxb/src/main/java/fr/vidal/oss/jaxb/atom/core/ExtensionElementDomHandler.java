package fr.vidal.oss.jaxb.atom.core;

import jakarta.xml.bind.ValidationEventHandler;
import jakarta.xml.bind.annotation.W3CDomHandler;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.dom.DOMResult;
import org.w3c.dom.DOMImplementation;
import org.w3c.dom.Document;

// The default W3CDomHandler hands JAXB an empty DOMResult, and the identity
// transformer then builds a new DocumentBuilder, a whole parser configuration,
// for every extension element it reads. Handing it a fragment of a document
// kept per thread avoids that, and the system property read that creating a
// document costs. The document comes from the JDK's own DOM implementation, so
// what a pooled server thread keeps holds no class of a redeployed webapp, even
// when the webapp bundles its own parser.
public class ExtensionElementDomHandler extends W3CDomHandler {

    private static final ThreadLocal<Document> documents = ThreadLocal.withInitial(() -> domImplementation().createDocument(null, null, null));

    @Override
    public DOMResult createUnmarshaller(ValidationEventHandler errorHandler) {
        return new DOMResult(documents.get().createDocumentFragment());
    }

    private static DOMImplementation domImplementation() {
        try {
            return DocumentBuilderFactory.newDefaultInstance().newDocumentBuilder().getDOMImplementation();
        } catch (ParserConfigurationException e) {
            throw new AtomExtensionException("Cannot instantiate DocumentBuilder.", e);
        }
    }
}

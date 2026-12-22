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
// for every extension element it reads. Handing it a document instead makes
// that a plain object allocation. A DOMImplementation creates it without
// per-thread state, which would outlive a redeployed webapp's classloader.
public class ExtensionElementDomHandler extends W3CDomHandler {

    private static final DOMImplementation domImplementation;

    static {
        try {
            domImplementation = DocumentBuilderFactory.newInstance().newDocumentBuilder().getDOMImplementation();
        } catch (ParserConfigurationException e) {
            throw new AtomExtensionException("Cannot instantiate DocumentBuilder.", e);
        }
    }

    @Override
    public DOMResult createUnmarshaller(ValidationEventHandler errorHandler) {
        return new DOMResult(newDocument());
    }

    static Document newDocument() {
        return domImplementation.createDocument(null, null, null);
    }
}

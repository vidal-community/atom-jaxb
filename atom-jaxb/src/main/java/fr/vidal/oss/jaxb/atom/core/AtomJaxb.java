package fr.vidal.oss.jaxb.atom.core;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.Unmarshaller;
import javax.xml.stream.XMLStreamReader;

public class AtomJaxb {

    public static JAXBContext newContext() throws JAXBException {
        return JAXBContext.newInstance(Feed.class.getPackage().getName(), AtomJaxb.class.getClassLoader());
    }

    /**
     * Reads a feed or an entry as an {@link Unmarshaller} of {@link #newContext()} does,
     * faster when it carries many extension elements: they are read from the
     * stream instead of through the DOM JAXB builds for each of them.
     *
     * @param context a context from {@link #newContext()}
     * @param reader  positioned at the start of the document or of its root element; the
     *                caller configures its factory, against external entities in particular
     * @return the {@link Feed} or the {@link Entry} read
     */
    public static Object unmarshal(JAXBContext context, XMLStreamReader reader) throws JAXBException {
        ExtensionElementStreamReader extensionReader = new ExtensionElementStreamReader(reader);
        Unmarshaller unmarshaller = context.createUnmarshaller();
        unmarshaller.setListener(extensionReader.listener());
        return unmarshaller.unmarshal(extensionReader);
    }

    private AtomJaxb() {
    }
}

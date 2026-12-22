package fr.vidal.oss.jaxb.atom.core;

import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.stream.XMLStreamWriter;

/** Reads and writes Atom feeds and entries on Woodstox (Stax2), without JAXB. */
public final class AtomWoodstox {

    private AtomWoodstox() {
    }

    /**
     * Reads a feed or an entry as {@code AtomJaxb.unmarshal} of atom-jaxb does. Stateless, safe
     * from concurrent threads; leaves the reader on the end tag of the element read.
     *
     * @param reader positioned at the start of the document or of its root element; the
     *               caller configures its factory, against external entities in particular
     * @return the {@link Feed} or the {@link Entry} read
     * @throws XMLStreamException on malformed XML, or a root element other than an Atom feed or entry
     */
    public static Object read(XMLStreamReader reader) throws XMLStreamException {
        try {
            return AtomReader.read(reader);
        } catch (RuntimeException lazy) {
            // Woodstox parses text lazily and wraps its parse error in a WstxLazyException
            if (lazy.getCause() instanceof XMLStreamException) {
                throw (XMLStreamException) lazy.getCause();
            }
            throw lazy;
        }
    }

    /**
     * Writes a whole document, a {@link Feed} or an {@link Entry}, then flushes the writer.
     * The XML declaration always names UTF-8: create the writer for UTF-8, or on a character
     * {@link java.io.Writer}.
     *
     * @throws IllegalArgumentException if the writer is namespace-repairing: namespaces are declared here
     */
    public static void write(Object feedOrEntry, XMLStreamWriter writer) throws XMLStreamException {
        if (isRepairing(writer)) {
            throw new IllegalArgumentException("The writer must not be namespace-repairing");
        }
        new AtomWriter(writer).write(feedOrEntry);
    }

    private static boolean isRepairing(XMLStreamWriter writer) {
        try {
            return Boolean.TRUE.equals(writer.getProperty(XMLOutputFactory.IS_REPAIRING_NAMESPACES));
        } catch (IllegalArgumentException unsupported) {
            return false;
        }
    }
}

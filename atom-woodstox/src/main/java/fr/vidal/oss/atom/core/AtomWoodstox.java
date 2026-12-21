package fr.vidal.oss.atom.core;

import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

/** Reads and writes Atom feeds and entries on Woodstox (Stax2), without JAXB. */
public final class AtomWoodstox {

    private AtomWoodstox() {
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

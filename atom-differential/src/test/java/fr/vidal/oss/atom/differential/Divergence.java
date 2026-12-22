package fr.vidal.oss.atom.differential;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.regex.Pattern;
import javax.xml.namespace.QName;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/** Where atom-jaxb and atom-woodstox disagree on a document: what they read, then what they write. */
final class Divergence {

    private static final Pattern DECLARATION_BEFORE_ATTRIBUTE =
        Pattern.compile("<[^<>]*\\sxmlns(:[^\\s=]+)?=\"[^\"]*\"\\s+(?!xmlns[:=])[^\\s=<>/]+=\"");

    private Divergence() {
    }

    /** Empty when both implementations agree, otherwise a report naming the property and both results. */
    static Optional<String> of(String xml) {
        Outcome jaxb = Outcome.of(() -> Implementations.readJaxb(xml));
        Outcome woodstox = Outcome.of(() -> Implementations.readWoodstox(xml));
        if (jaxb.failure != null && woodstox.failure != null) {
            return Optional.empty();
        }
        Optional<String> readDifference = readDifference(jaxb, woodstox);
        if (readDifference.isPresent()) {
            return readDifference;
        }

        Object bean = jaxb.value;
        Outcome writtenByJaxb = Outcome.of(() -> Implementations.writeJaxb(bean));
        Outcome writtenByWoodstox = Outcome.of(() -> Implementations.writeWoodstox(bean));
        return writeDifference(writtenByJaxb, writtenByWoodstox);
    }

    /** Both reads, strictly: a thrown exception on one side only, or beans that differ in any field. */
    static Optional<String> readDifference(Outcome jaxb, Outcome woodstox) {
        if (jaxb.failure != null || woodstox.failure != null) {
            return jaxb.failure != null && woodstox.failure != null
                ? Optional.empty()
                : Optional.of("Read: one side throws\n  jaxb: " + jaxb + "\n  woodstox: " + woodstox);
        }
        return BeanComparison.difference(jaxb.value, woodstox.value, false)
            .map(d -> "Read: beans differ\n" + d + "\n  jaxb: " + jaxb + "\n  woodstox: " + woodstox);
    }

    /** Both writes: agreement when both throw, or Woodstox hits the prefix conflict; else read back and compared, attribute order included. */
    static Optional<String> writeDifference(Outcome writtenByJaxb, Outcome writtenByWoodstox) {
        if (writtenByJaxb.failure != null || writtenByWoodstox.failure != null) {
            if (writtenByJaxb.failure != null && writtenByWoodstox.failure != null) {
                return Optional.empty();
            }
            if (writtenByJaxb.failure == null && isPrefixConflict(writtenByWoodstox.failure)) {
                return Optional.empty();
            }
            return Optional.of("Write: one side throws\n  jaxb: " + writtenByJaxb + "\n  woodstox: " + writtenByWoodstox);
        }
        // Prefixes are not content: the two documents are compared by what JAXB reads back from them.
        Optional<String> difference = readBackDifference((String) writtenByJaxb.value, (String) writtenByWoodstox.value);
        if (difference.isPresent()) {
            return Optional.of("Write: documents read back differently\n" + difference.get()
                + "\n  jaxb wrote:\n" + writtenByJaxb.value + "\n  woodstox wrote:\n" + writtenByWoodstox.value);
        }
        List<String> jaxbAttributes = attributeNames((String) writtenByJaxb.value);
        List<String> woodstoxAttributes = attributeNames((String) writtenByWoodstox.value);
        if (!jaxbAttributes.equals(woodstoxAttributes)) {
            return Optional.of("Write: attributes in another order\n  jaxb: " + jaxbAttributes + "\n  woodstox: " + woodstoxAttributes
                + "\n  jaxb wrote:\n" + writtenByJaxb.value + "\n  woodstox wrote:\n" + writtenByWoodstox.value);
        }
        if (DECLARATION_BEFORE_ATTRIBUTE.matcher((String) writtenByJaxb.value).find()
            != DECLARATION_BEFORE_ATTRIBUTE.matcher((String) writtenByWoodstox.value).find()) {
            return Optional.of("Write: xmlns declarations placed differently\n  jaxb wrote:\n" + writtenByJaxb.value
                + "\n  woodstox wrote:\n" + writtenByWoodstox.value);
        }
        return Optional.empty();
    }

    /** Each element followed by its attributes as written, xmlns declarations and prefixes left out. */
    private static List<String> attributeNames(String xml) {
        List<String> names = new ArrayList<>();
        try {
            XMLStreamReader reader = XMLInputFactory.newDefaultFactory().createXMLStreamReader(new StringReader(xml));
            while (reader.hasNext()) {
                if (reader.next() == XMLStreamConstants.START_ELEMENT) {
                    names.add("<" + reader.getLocalName());
                    for (int i = 0; i < reader.getAttributeCount(); i++) {
                        names.add(new QName(reader.getAttributeNamespace(i), reader.getAttributeLocalName(i)).toString());
                    }
                }
            }
        } catch (XMLStreamException unreadable) {
            // readBackDifference already reports a document only one side can read.
            return List.of();
        }
        return names;
    }

    /** Empty when JAXB reads both written documents into the same beans, prefixes aside. */
    static Optional<String> readBackDifference(String writtenByJaxb, String writtenByWoodstox) {
        Outcome a = Outcome.of(() -> Implementations.readJaxb(writtenByJaxb));
        Outcome b = Outcome.of(() -> Implementations.readJaxb(writtenByWoodstox));
        if (a.failure != null && b.failure != null) {
            return Optional.empty();
        }
        if (a.failure != null || b.failure != null) {
            return Optional.of("one read throws\n  jaxb: " + a + "\n  woodstox: " + b);
        }
        return BeanComparison.difference(a.value, b.value, true);
    }

    // Intentional (spec non-goal): see AtomWriter.declare.
    private static boolean isPrefixConflict(Throwable failure) {
        return failure instanceof XMLStreamException
            && failure.getMessage() != null
            && failure.getMessage().matches("Prefix .* is bound to (.*), cannot bind it to (?!\\1 too$).* too");
    }

    static final class Outcome {
        final Object value;
        final Throwable failure;

        private Outcome(Object value, Throwable failure) {
            this.value = value;
            this.failure = failure;
        }

        static Outcome of(Callable<Object> call) {
            try {
                return new Outcome(call.call(), null);
            } catch (Throwable t) {
                return new Outcome(null, t);
            }
        }

        @Override
        public String toString() {
            return failure != null ? "throws " + failure.getClass().getName() + ": " + failure.getMessage() : String.valueOf(value);
        }
    }
}

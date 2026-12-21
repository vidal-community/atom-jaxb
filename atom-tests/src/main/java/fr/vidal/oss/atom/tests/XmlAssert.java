package fr.vidal.oss.atom.tests;

import org.w3c.dom.Node;
import org.xmlunit.builder.DiffBuilder;
import org.xmlunit.diff.ComparisonType;
import org.xmlunit.diff.Diff;
import org.xmlunit.diff.DifferenceEvaluators;
import org.xmlunit.diff.NodeFilters;

public final class XmlAssert {

    private XmlAssert() {
    }

    /** XML equivalence: the XML declaration (standalone, encoding) and indentation do not count. */
    public static void assertXmlEquivalent(String expected, String actual) {
        Diff diff = DiffBuilder.compare(expected)
            .withTest(actual)
            .withNodeFilter(node -> NodeFilters.Default.test(node) && !isIndentation(node))
            .withDifferenceEvaluator(DifferenceEvaluators.chain(
                DifferenceEvaluators.Default,
                DifferenceEvaluators.downgradeDifferencesToEqual(ComparisonType.XML_STANDALONE, ComparisonType.XML_ENCODING)))
            .checkForIdentical()
            .build();
        if (diff.hasDifferences()) {
            throw new AssertionError(diff + "\nActual output:\n" + actual);
        }
    }

    // Whitespace-only text next to an element; the text of a leaf, blank or not, still counts.
    private static boolean isIndentation(Node node) {
        if (node.getNodeType() != Node.TEXT_NODE || !node.getNodeValue().trim().isEmpty()) {
            return false;
        }
        for (Node sibling = node.getParentNode().getFirstChild(); sibling != null; sibling = sibling.getNextSibling()) {
            if (sibling.getNodeType() == Node.ELEMENT_NODE) {
                return true;
            }
        }
        return false;
    }
}

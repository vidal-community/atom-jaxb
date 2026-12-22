package fr.vidal.oss.atom.differential;

import static org.assertj.core.api.Assertions.assertThat;

import fr.vidal.oss.jaxb.atom.core.Attribute;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;
import javax.xml.namespace.QName;
import org.assertj.core.api.recursive.comparison.RecursiveComparisonConfiguration;

/**
 * Deep comparison of atom-model beans: Feed and Entry compare their id only in {@code equals}, which the
 * recursive comparison ignores. A lenient comparison ignores what a writer is free to choose: prefixes, the
 * order of attributes and xmlns declaration attributes.
 */
final class BeanComparison {

    private static final String XMLNS = "http://www.w3.org/2000/xmlns/";

    private BeanComparison() {
    }

    /** Empty when the beans are deeply equal, otherwise AssertJ's report with the differing field paths. */
    static Optional<String> difference(Object expected, Object actual, boolean lenient) {
        StringBuilder nested = new StringBuilder();
        RecursiveComparisonConfiguration.Builder config = RecursiveComparisonConfiguration.builder()
            .withIgnoredFieldsMatchingRegexes(lenient ? new String[] {".*hash", ".*prefix"} : new String[] {".*hash"});
        // The beans hold unmodifiable views of LinkedHashSet, which AssertJ compares unordered: compare them in order.
        // AssertJ calls the predicate with (actual, expected).
        BiPredicate<Object, Object> inOrder = (actualItems, expectedItems) -> {
            Optional<String> difference = difference(new ArrayList<>((Collection<?>) expectedItems), new ArrayList<>((Collection<?>) actualItems), lenient);
            difference.ifPresent(d -> nested.append("\n").append(d));
            return !difference.isPresent();
        };
        config.withEqualsForType(inOrder, Collections.unmodifiableCollection(new ArrayList<>()).getClass())
            .withEqualsForType(inOrder, Collections.unmodifiableSet(new LinkedHashSet<>()).getClass());
        if (lenient) {
            config.withEqualsForFieldsMatchingRegexes(BeanComparison::sameAttributes, ".*attributes");
        }
        // QName.equals ignores the prefix and AssertJ matches map entries by key: compare the entries as written.
        config.withEqualsForFields(lenient ? BeanComparison::sameQualifiedValues : BeanComparison::sameQualifiedEntries,
            "additionalAttributes");
        try {
            assertThat(actual).usingRecursiveComparison(config.build()).isEqualTo(expected);
            return Optional.empty();
        } catch (AssertionError difference) {
            return Optional.of(difference.getMessage() + nested);
        }
    }

    /** Attributes compared as a set, without the xmlns declarations. */
    @SuppressWarnings("unchecked")
    private static boolean sameAttributes(Object a, Object b) {
        try {
            assertThat(withoutDeclarations((Collection<Attribute>) a))
                .usingRecursiveComparison(RecursiveComparisonConfiguration.builder()
                    .withIgnoredFieldsMatchingRegexes(".*hash", ".*prefix")
                    .build())
                .ignoringCollectionOrder()
                .isEqualTo(withoutDeclarations((Collection<Attribute>) b));
            return true;
        } catch (AssertionError difference) {
            return false;
        }
    }

    /** Entries in iteration order, key prefix included. */
    private static boolean sameQualifiedEntries(Object a, Object b) {
        return entries((Map<?, ?>) a, true).equals(entries((Map<?, ?>) b, true));
    }

    /** Entries without the key prefix, whatever the order. */
    private static boolean sameQualifiedValues(Object a, Object b) {
        return new HashSet<>(entries((Map<?, ?>) a, false)).equals(new HashSet<>(entries((Map<?, ?>) b, false)));
    }

    private static List<String> entries(Map<?, ?> attributes, boolean withPrefix) {
        return attributes.entrySet().stream().map(e -> {
            QName name = (QName) e.getKey();
            return (withPrefix ? name.getPrefix() + ":" : "") + name.getNamespaceURI() + "|" + name.getLocalPart() + "=" + e.getValue();
        }).collect(Collectors.toList());
    }

    private static List<Attribute> withoutDeclarations(Collection<Attribute> attributes) {
        return attributes.stream().filter(x -> x.getNamespace() == null || !XMLNS.equals(x.getNamespace().uri()))
            .collect(Collectors.toList());
    }
}

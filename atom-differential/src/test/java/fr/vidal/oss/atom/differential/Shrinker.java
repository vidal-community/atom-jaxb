package fr.vidal.oss.atom.differential;

import java.util.function.Predicate;

final class Shrinker {

    private Shrinker() {
    }

    /** Greedy: keeps taking the first smaller tree that still fails, until none does. */
    static XmlNode shrink(XmlNode failing, Predicate<XmlNode> stillFails) {
        XmlNode current = failing;
        boolean smaller = true;
        while (smaller) {
            smaller = false;
            for (XmlNode candidate : current.withoutOneNode()) {
                if (stillFails.test(candidate)) {
                    current = candidate;
                    smaller = true;
                    break;
                }
            }
        }
        return current;
    }
}

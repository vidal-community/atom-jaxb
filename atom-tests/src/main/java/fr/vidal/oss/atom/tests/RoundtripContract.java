package fr.vidal.oss.atom.tests;

import static fr.vidal.oss.atom.tests.XmlAssert.assertXmlEquivalent;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Scanner;
import java.util.TimeZone;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameter;
import org.junit.runners.Parameterized.Parameters;

/** What an Atom implementation writes back after reading each fixture. */
@RunWith(Parameterized.class)
public abstract class RoundtripContract {

    private static final String DIRECTORY = "/fr/vidal/oss/atom/tests/fixtures/";

    @Parameter
    public String fixture;

    private TimeZone previous;

    @Parameters(name = "{0}")
    public static List<String> fixtures() {
        List<String> names = new ArrayList<>(Arrays.asList(
            "standard-feed", "vendor-elements", "extended-elements", "entry-attributes", "entry-root",
            "extension-elements", "default-namespace-out-of-scope", "prefixed-atom-root",
            "edge-cases", "prefixed", "entry-with-extension", "every-mapped-child"));
        for (int i = 1; i <= 7; i++) {
            names.add("empty-nested-" + i);
        }
        names.addAll(Arrays.asList("dates", "escaping", "missing-mandatory", "unknown-rel", "lenient-children", "bad-date", "text-with-children"));
        return names;
    }

    /** Reads {@code xml} as a feed or an entry, writes it back and returns the document. */
    protected abstract String roundtrip(String xml) throws Exception;

    @Before
    public void parisTimeZone() {
        previous = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris"));
    }

    @After
    public void restoreTimeZone() {
        TimeZone.setDefault(previous);
    }

    @Test
    public void roundtrips_fixture() throws Exception {
        String actual = roundtrip(read(fixture + ".xml"));

        String expected;
        try {
            expected = read(fixture + ".expected.xml");
        } catch (IOException missing) {
            throw new AssertionError("Missing " + fixture + ".expected.xml, actual output:\n" + actual, missing);
        }
        assertXmlEquivalent(expected, actual);
    }

    @Test
    public void fails_on_truncated_xml() {
        assertThatThrownBy(() -> roundtrip("<feed xmlns=\"http://www.w3.org/2005/Atom\"><title>t</title>"))
            .isInstanceOf(Exception.class);
    }

    private static String read(String name) throws IOException {
        try (InputStream in = RoundtripContract.class.getResourceAsStream(DIRECTORY + name)) {
            if (in == null) {
                throw new IOException("No resource " + DIRECTORY + name);
            }
            try (Scanner scanner = new Scanner(in, StandardCharsets.UTF_8.name()).useDelimiter("\\A")) {
                return scanner.hasNext() ? scanner.next() : "";
            }
        }
    }
}

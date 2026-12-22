package fr.vidal.oss.atom.differential;

import static org.junit.Assert.fail;

import java.util.TimeZone;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;

/** Random documents, skipped unless -Ddifferential.tries is set. Seed: -Ddifferential.seed. */
public class DifferentialTest {

    private TimeZone previous;

    @Before
    public void parisTimeZone() {
        Assume.assumeTrue(System.getProperty("differential.tries") != null);
        previous = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris"));
    }

    @After
    public void restoreTimeZone() {
        if (previous != null) {
            TimeZone.setDefault(previous);
        }
    }

    @Test
    public void generated_documents_agree() {
        long seed = Long.getLong("differential.seed", 20261222L);
        int tries = Integer.getInteger("differential.tries");
        AtomDocumentGenerator generator = new AtomDocumentGenerator(seed);
        for (int i = 0; i < tries; i++) {
            XmlNode document = generator.next();
            if (Divergence.of(document.render()).isPresent()) {
                XmlNode shrunk = Shrinker.shrink(document, node -> Divergence.of(node.render()).isPresent());
                String xml = shrunk.render();
                fail("seed " + seed + ", try " + i + "\nShrunk document:\n" + xml + "\n" + Divergence.of(xml).get());
            }
        }
    }
}

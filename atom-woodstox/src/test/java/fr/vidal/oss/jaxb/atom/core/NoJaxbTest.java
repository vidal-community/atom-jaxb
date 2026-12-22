package fr.vidal.oss.jaxb.atom.core;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.Test;

public class NoJaxbTest {

    // The other tests of this module show the annotated model works without JAXB only while this holds.
    @Test
    public void runs_without_jaxb_on_the_classpath() {
        assertThatThrownBy(() -> Class.forName("jakarta.xml.bind.annotation.adapters.XmlAdapter"))
            .isInstanceOf(ClassNotFoundException.class);
    }
}

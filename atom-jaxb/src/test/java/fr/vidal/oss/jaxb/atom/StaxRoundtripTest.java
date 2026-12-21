package fr.vidal.oss.jaxb.atom;

import fr.vidal.oss.atom.tests.RoundtripContract;
import fr.vidal.oss.jaxb.atom.core.AtomJaxb;
import jakarta.xml.bind.JAXBContext;
import java.io.StringReader;
import javax.xml.stream.XMLInputFactory;

public class StaxRoundtripTest extends RoundtripContract {

    @Override
    protected String roundtrip(String xml) throws Exception {
        XMLInputFactory factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        JAXBContext context = AtomJaxb.newContext();
        return JaxbRoundtripTest.write(context,
            AtomJaxb.unmarshal(context, factory.createXMLStreamReader(new StringReader(xml))));
    }
}

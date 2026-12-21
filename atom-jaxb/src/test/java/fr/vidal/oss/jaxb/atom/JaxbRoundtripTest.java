package fr.vidal.oss.jaxb.atom;

import fr.vidal.oss.atom.tests.RoundtripContract;
import fr.vidal.oss.jaxb.atom.core.AtomJaxb;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.Marshaller;
import java.io.StringReader;
import java.io.StringWriter;
import org.xml.sax.InputSource;

public class JaxbRoundtripTest extends RoundtripContract {

    @Override
    protected String roundtrip(String xml) throws Exception {
        JAXBContext context = AtomJaxb.newContext();
        return write(context, context.createUnmarshaller().unmarshal(new InputSource(new StringReader(xml))));
    }

    static String write(JAXBContext context, Object read) throws Exception {
        Marshaller marshaller = context.createMarshaller();
        marshaller.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, true);
        marshaller.setProperty(Marshaller.JAXB_ENCODING, "UTF-8");
        StringWriter writer = new StringWriter();
        marshaller.marshal(read, writer);
        return writer.toString();
    }
}

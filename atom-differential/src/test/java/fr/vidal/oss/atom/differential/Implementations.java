package fr.vidal.oss.atom.differential;

import com.ctc.wstx.stax.WstxInputFactory;
import com.ctc.wstx.stax.WstxOutputFactory;
import fr.vidal.oss.jaxb.atom.core.AtomJaxb;
import fr.vidal.oss.jaxb.atom.core.AtomWoodstox;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.Marshaller;
import java.io.StringReader;
import java.io.StringWriter;
import javax.xml.stream.XMLInputFactory;

/** The four calls under comparison, configured as the roundtrip tests of each implementation do. */
final class Implementations {

    private Implementations() {
    }

    static Object readJaxb(String xml) throws Exception {
        XMLInputFactory factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        return AtomJaxb.unmarshal(AtomJaxb.newContext(), factory.createXMLStreamReader(new StringReader(xml)));
    }

    static Object readWoodstox(String xml) throws Exception {
        XMLInputFactory factory = new WstxInputFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        return AtomWoodstox.read(factory.createXMLStreamReader(new StringReader(xml)));
    }

    static String writeJaxb(Object bean) throws Exception {
        JAXBContext context = AtomJaxb.newContext();
        Marshaller marshaller = context.createMarshaller();
        marshaller.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, true);
        marshaller.setProperty(Marshaller.JAXB_ENCODING, "UTF-8");
        StringWriter out = new StringWriter();
        marshaller.marshal(bean, out);
        return out.toString();
    }

    static String writeWoodstox(Object bean) throws Exception {
        StringWriter out = new StringWriter();
        AtomWoodstox.write(bean, new WstxOutputFactory().createXMLStreamWriter(out));
        return out.toString();
    }
}

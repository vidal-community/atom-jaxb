package fr.vidal.oss.jaxb.atom.core;

import com.ctc.wstx.stax.WstxInputFactory;
import com.ctc.wstx.stax.WstxOutputFactory;
import fr.vidal.oss.atom.tests.RoundtripContract;
import java.io.StringReader;
import java.io.StringWriter;
import javax.xml.stream.XMLInputFactory;

public class WoodstoxRoundtripTest extends RoundtripContract {

    @Override
    protected String roundtrip(String xml) throws Exception {
        XMLInputFactory factory = new WstxInputFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        Object read = AtomWoodstox.read(factory.createXMLStreamReader(new StringReader(xml)));

        StringWriter out = new StringWriter();
        AtomWoodstox.write(read, new WstxOutputFactory().createXMLStreamWriter(out));
        return out.toString();
    }
}

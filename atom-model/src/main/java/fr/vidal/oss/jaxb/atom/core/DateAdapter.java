package fr.vidal.oss.jaxb.atom.core;

import jakarta.xml.bind.annotation.adapters.XmlAdapter;
import java.util.Date;

public class DateAdapter extends XmlAdapter<String, Date> {

    @Override
    public String marshal(Date date) throws Exception {
        return AtomDates.format(date);
    }

    @Override
    public Date unmarshal(String xmlDate) throws Exception {
        return AtomDates.parse(xmlDate);
    }
}

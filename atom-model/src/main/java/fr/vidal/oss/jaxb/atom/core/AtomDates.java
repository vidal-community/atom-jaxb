package fr.vidal.oss.jaxb.atom.core;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;

// Apart from DateAdapter: loading DateAdapter loads XmlAdapter, absent without JAXB.
final class AtomDates {

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'");
    private static final ZoneId UTC = ZoneId.of("UTC");

    private AtomDates() {
    }

    static String format(Date date) {
        return LocalDateTime.ofInstant(date.toInstant(), UTC).format(FORMATTER);
    }

    static Date parse(String xmlDate) {
        return Date.from(OffsetDateTime.parse(xmlDate).toInstant());
    }
}

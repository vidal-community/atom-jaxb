package fr.vidal.oss.atom.core;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;

public final class DateAdapter {

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'");
    private static final ZoneId UTC = ZoneId.of("UTC");

    private DateAdapter() {
    }

    public static String format(Date date) {
        return LocalDateTime.ofInstant(date.toInstant(), UTC).format(FORMATTER);
    }

    public static Date parse(String xmlDate) {
        return Date.from(OffsetDateTime.parse(xmlDate).toInstant());
    }
}

package fr.vidal.oss.jaxb.atom.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.DateTimeException;
import java.time.Instant;
import java.util.Date;
import java.util.TimeZone;

import org.junit.Test;

public class ModelTest {

    @Test
    public void refuses_a_feed_without_title() {
        assertThatThrownBy(() -> Feed.builder().withId("i").withUpdateDate(new Date(0)).addLink(Link.builder("/").build()).build())
            .isInstanceOf(IllegalStateException.class).hasMessage("title is mandatory");
    }

    @Test
    public void builds_a_read_feed_without_title() {
        assertThat(Feed.builder().buildUnchecked().getTitle()).isNull();
    }

    @Test
    public void formats_dates_in_utc() {
        TimeZone previous = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris"));
        try {
            assertThat(AtomDates.format(new Date(510278400000L))).isEqualTo("1986-03-04T00:00:00Z");
            assertThat(AtomDates.parse("2023-10-15T09:30:00-05:00")).isEqualTo(Date.from(Instant.parse("2023-10-15T14:30:00Z")));
        } finally {
            TimeZone.setDefault(previous);
        }
    }

    @Test
    public void refuses_a_date_without_offset_or_with_blanks_around_it() {
        assertThatThrownBy(() -> AtomDates.parse("2023-10-15T14:30:00")).isInstanceOf(DateTimeException.class);
        assertThatThrownBy(() -> AtomDates.parse(" 2023-10-15T14:30:00Z ")).isInstanceOf(DateTimeException.class);
    }

    @Test
    public void keeps_the_milliseconds_of_a_date() {
        assertThat(AtomDates.parse("2023-10-15T14:30:00.123Z")).isEqualTo(Date.from(Instant.parse("2023-10-15T14:30:00.123Z")));
    }
}

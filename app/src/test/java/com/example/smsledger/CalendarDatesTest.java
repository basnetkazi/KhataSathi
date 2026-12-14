package com.example.smsledger;

import org.junit.Test;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import io.github.aagitoex.nepdate.NepDate;
import static org.junit.Assert.*;

public class CalendarDatesTest {
    @Test public void convertsKnownNewYears() {
        assertEquals("2080-01-01 BS", CalendarDates.dateLabel(LocalDate.of(2023, 4, 14), true));
        assertEquals("2081-01-01 BS", CalendarDates.dateLabel(LocalDate.of(2024, 4, 13), true));
        assertEquals("2082-01-01 BS", CalendarDates.dateLabel(LocalDate.of(2025, 4, 14), true));
        assertEquals("2083-01-01 BS", CalendarDates.dateLabel(LocalDate.of(2026, 4, 14), true));
    }

    @Test public void handlesBoundsAndGregorianLeapYear() {
        assertEquals("1900-01-01 AD (BS unavailable)",
                CalendarDates.dateLabel(LocalDate.of(1900, 1, 1), true));
        LocalDate first = LocalDate.of(1918, 4, 13);
        assertEquals("1975-01-01 BS", CalendarDates.dateLabel(first, true));
        assertEquals("2100-12-30 BS", CalendarDates.dateLabel(NepDate.MAX.getAD(), true));
        assertEquals(NepDate.MAX.getAD().plusDays(1) + " AD (BS unavailable)",
                CalendarDates.dateLabel(NepDate.MAX.getAD().plusDays(1), true));
        assertEquals("2024-02-29 AD", CalendarDates.dateLabel(LocalDate.of(2024, 2, 29), false));
    }

    @Test public void usesDeviceTimeZoneForTheCalendarDay() {
        long timestamp = Instant.parse("2025-04-13T20:00:00Z").toEpochMilli();
        assertEquals("2082-01-01 BS", CalendarDates.dateLabel(
                CalendarDates.localDate(timestamp, ZoneId.of("Asia/Kathmandu")), true));
        assertEquals("2025-04-13 AD", CalendarDates.dateLabel(
                CalendarDates.localDate(timestamp, ZoneId.of("UTC")), false));
    }
}

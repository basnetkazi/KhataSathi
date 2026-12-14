package com.example.smsledger;

import org.junit.Test;
import java.time.LocalDate;
import static org.junit.Assert.*;

public class DashboardRangeTest {
    @Test public void usesNepaliMonthAndYearAndSundayWeek() {
        LocalDate today = LocalDate.of(2026, 4, 15);
        assertEquals(LocalDate.of(2026, 4, 14), DashboardRange.forPeriod(
                DashboardRange.Period.MONTH, today, null, null).start);
        assertEquals(LocalDate.of(2026, 4, 14), DashboardRange.forPeriod(
                DashboardRange.Period.YEAR, today, null, null).start);
        assertEquals(LocalDate.of(2026, 4, 12), DashboardRange.forPeriod(
                DashboardRange.Period.WEEK, today, null, null).start);
    }

    @Test public void rollingAndCustomRangesIncludeBothCalendarDays() {
        LocalDate today = LocalDate.of(2026, 4, 15);
        for (int days : new int[]{15, 30, 60, 90, 120}) {
            DashboardRange.Period period = days == 15 ? DashboardRange.Period.DAYS_15 :
                    days == 30 ? DashboardRange.Period.DAYS_30 : days == 60 ? DashboardRange.Period.DAYS_60 :
                            days == 90 ? DashboardRange.Period.DAYS_90 : DashboardRange.Period.DAYS_120;
            DashboardRange range = DashboardRange.forPeriod(period, today, null, null);
            assertTrue(range.contains(today.minusDays(days - 1)));
            assertFalse(range.contains(today.minusDays(days)));
            assertFalse(range.contains(today.plusDays(1)));
        }
        DashboardRange range = new DashboardRange(today.minusDays(2), today);
        assertTrue(range.contains(today.minusDays(2)));
        assertTrue(range.contains(today));
        assertFalse(range.contains(today.plusDays(1)));
        assertThrows(IllegalArgumentException.class, () -> new DashboardRange(today, today.minusDays(1)));
    }

    @Test public void previousNepaliMonthHandlesNewYearAndIncludesItsLastDay() {
        LocalDate today = LocalDate.of(2026, 4, 15);
        DashboardRange range = DashboardRange.forPeriod(DashboardRange.Period.LAST_MONTH, today, null, null);
        assertEquals("2082-12-01 BS", CalendarDates.dateLabel(range.start, true));
        assertEquals(LocalDate.of(2026, 4, 13), range.end);
        assertTrue(range.contains(range.end));
        assertFalse(range.contains(range.end.plusDays(1)));
    }
}

package com.example.smsledger;

import org.junit.Test;

import java.math.BigInteger;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;

import static org.junit.Assert.*;

public class MonthlyActivityTest {
    private static LedgerDatabase.Entry entry(long id, LocalDate date, ZoneId zone, boolean deposit,
                                               long amount, boolean included, boolean known,
                                               Long loan, String currency) {
        return new LedgerDatabase.Entry(id, "A", deposit, amount, "", "Uncategorized",
                date.atStartOfDay(zone).toInstant().toEpochMilli(), "", known, included,
                loan, null, currency);
    }

    @Test public void gregorianMonthsIncludeCurrentDayAndAggregateOnlyEligibleNonLoanAmounts() {
        LocalDate today = LocalDate.of(2026, 4, 15);
        ZoneId zone = ZoneId.of("America/New_York");
        MonthlyActivity history = MonthlyActivity.forDate(today, false);
        assertEquals(6, history.months.size());
        assertEquals(LocalDate.of(2025, 11, 1), history.months.get(0).start);
        assertEquals(LocalDate.of(2026, 4, 1), history.months.get(5).start);
        assertEquals(today, history.months.get(5).end);
        history.addAll(Arrays.asList(
                entry(1, LocalDate.of(2025, 11, 1), zone, true, 1000, true, true, null, "NPR"),
                entry(2, LocalDate.of(2026, 4, 15), zone, false, 300, true, true, null, "NPR"),
                entry(3, today, zone, true, 600, true, true, null, "USD"),
                entry(4, today, zone, true, 5000, true, true, 1L, "NPR"),
                entry(5, today, zone, false, 900, false, true, null, "NPR"),
                entry(6, today, zone, true, 900, true, false, null, "NPR"),
                entry(7, today, zone, true, 900, true, true, null, "UNKNOWN"),
                entry(8, today.plusDays(1), zone, true, 900, true, true, null, "NPR"),
                entry(9, LocalDate.of(2025, 10, 31), zone, true, 900, true, true, null, "NPR")), zone);
        assertEquals(BigInteger.valueOf(1000), history.months.get(0).npr.income());
        assertEquals(BigInteger.valueOf(300), history.months.get(5).npr.expenses());
        assertEquals(BigInteger.ZERO, history.months.get(5).npr.income());
        assertEquals(BigInteger.valueOf(600), history.months.get(5).usd.income());
        assertEquals(BigInteger.valueOf(1000), history.maximum("NPR"));
        assertEquals(BigInteger.valueOf(600), history.maximum("USD"));
    }

    @Test public void nepaliMonthsCrossNewYearAndFallbackWhenOutOfRange() {
        MonthlyActivity history = MonthlyActivity.forDate(LocalDate.of(2026, 4, 15), true);
        assertTrue(history.nepali);
        assertEquals("2083-01", history.months.get(5).label);
        assertEquals(LocalDate.of(2026, 4, 14), history.months.get(5).start);
        assertEquals("2082-12", history.months.get(4).label);
        assertEquals(LocalDate.of(2026, 4, 13), history.months.get(4).end);
        MonthlyActivity fallback = MonthlyActivity.forDate(LocalDate.of(1900, 1, 15), true);
        assertTrue(fallback.calendarFallback);
        assertFalse(fallback.nepali);
        assertEquals(6, fallback.months.size());
    }

    @Test public void barScalingHandlesZeroAndVeryLargeTotals() {
        BigInteger huge = BigInteger.valueOf(Long.MAX_VALUE).multiply(BigInteger.valueOf(2));
        assertEquals(0, MonthlyActivity.barHeight(BigInteger.ZERO, huge, 130));
        assertEquals(1, MonthlyActivity.barHeight(BigInteger.ONE, huge, 130));
        assertEquals(65, MonthlyActivity.barHeight(huge.divide(BigInteger.TWO), huge, 130));
        assertEquals(130, MonthlyActivity.barHeight(huge, huge, 130));
        assertEquals(0, MonthlyActivity.barHeight(BigInteger.ZERO, BigInteger.ZERO, 130));
    }
}

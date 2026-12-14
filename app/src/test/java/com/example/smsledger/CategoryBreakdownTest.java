package com.example.smsledger;

import org.junit.Test;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.*;

public class CategoryBreakdownTest {
    private static LedgerDatabase.Entry entry(long id, boolean deposit, long amount, String category,
                                               boolean included, boolean known, Long loan,
                                               String currency, Integer color) {
        return new LedgerDatabase.Entry(id, "A", deposit, amount, "", category, 0, "",
                known, included, loan, null, currency, "", color);
    }

    @Test public void groupsCategoriesLikeDashboardTotalsWithoutMixingDirectionCurrencyOrLoans() {
        CategoryBreakdown chart = CategoryBreakdown.from(Arrays.asList(
                entry(1, true, 1000, "Salary", true, true, null, "NPR", CategoryColors.VALUES[6]),
                entry(2, true, 500, "salary", true, true, null, "NPR", CategoryColors.VALUES[6]),
                entry(3, true, 500, "Uncategorized", true, true, null, "NPR", null),
                entry(4, true, 2000, "Salary", false, true, null, "NPR", null),
                entry(5, true, 2000, "Salary", true, false, null, "NPR", null),
                entry(6, true, 2000, "Salary", true, true, 1L, "NPR", null),
                entry(7, false, 2000, "Salary", true, true, null, "NPR", null),
                entry(8, true, 2000, "Salary", true, true, null, "USD", null),
                entry(9, true, 2000, "Salary", true, true, null, "UNKNOWN", null),
                entry(10, true, 0, "Salary", true, true, null, "NPR", null)), true, "NPR");
        assertEquals(BigInteger.valueOf(2000), chart.total);
        assertEquals(2, chart.slices.size());
        assertEquals("Salary", chart.slices.get(0).name);
        assertEquals(BigInteger.valueOf(1500), chart.slices.get(0).amount);
        assertEquals(CategoryColors.VALUES[6].intValue(), chart.slices.get(0).color);
        assertEquals("Uncategorized", chart.slices.get(1).name);
        assertEquals("75.0%", CategoryBreakdown.percentage(chart.slices.get(0).amount, chart.total));
        assertEquals("25.0%", CategoryBreakdown.percentage(chart.slices.get(1).amount, chart.total));
    }

    @Test public void largeTotalsAndFallbackColorsRemainUsable() {
        CategoryBreakdown chart = CategoryBreakdown.from(Arrays.asList(
                entry(1, false, Long.MAX_VALUE, "Food", true, true, null, "USD", null),
                entry(2, false, Long.MAX_VALUE, "Food", true, true, null, "USD", null),
                entry(3, false, 1, "Bills", true, true, null, "USD", null)), false, "USD");
        assertEquals(BigInteger.valueOf(Long.MAX_VALUE).multiply(BigInteger.valueOf(2)).add(BigInteger.ONE),
                chart.total);
        assertNotEquals(chart.slices.get(0).color, chart.slices.get(1).color);
        assertEquals("100.0%", CategoryBreakdown.percentage(chart.slices.get(0).amount, chart.total));
        CategoryBreakdown empty = CategoryBreakdown.from(Collections.emptyList(), true, "NPR");
        assertTrue(empty.slices.isEmpty());
        assertEquals("0.0%", CategoryBreakdown.percentage(BigInteger.ZERO, BigInteger.ZERO));
    }
}

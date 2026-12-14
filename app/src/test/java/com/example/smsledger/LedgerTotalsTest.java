package com.example.smsledger;

import org.junit.Test;
import static org.junit.Assert.*;

public class LedgerTotalsTest {
    @Test public void onlyIncludedValidRecordsAffectTotals() {
        LedgerTotals totals = new LedgerTotals();
        totals.add(true, true, true, 10050, false);
        totals.add(true, true, false, 15075, false);
        totals.add(false, true, true, 99999, false);
        totals.add(true, false, true, 99999, false);
        totals.add(true, true, true, 0, false);
        assertEquals("Included deposits: NPR 100.50   Withdrawals: NPR 150.75\n" +
                "Net movement: NPR -50.25", totals.display());
    }

    @Test public void totalsDoNotOverflow() {
        LedgerTotals totals = new LedgerTotals();
        totals.add(true, true, true, Long.MAX_VALUE, false);
        totals.add(true, true, true, Long.MAX_VALUE, false);
        assertTrue(totals.display().contains("184467440737095516.14"));
    }

    @Test public void dashboardSeparatesLoanTransfers() {
        LedgerTotals totals = new LedgerTotals();
        totals.add(true, true, true, 10000, false);
        totals.add(true, true, false, 3000, false);
        totals.add(true, true, true, 8000, true);
        totals.add(true, true, false, 5000, true);
        totals.add(false, true, true, 99999, true);
        assertEquals("Income: NPR 100.00\nExpenses: NPR 30.00\nIncome minus expenses: NPR 70.00" +
                "\n\nLoan money in: NPR 80.00\nLoan money out: NPR 50.00", totals.dashboard());
    }

    @Test public void separatesCurrenciesAndLoanTransfers() {
        java.util.List<LedgerDatabase.Entry> records = java.util.Arrays.asList(
                new LedgerDatabase.Entry(1, "A", true, 10000, "", "", 0, "", true, true, null, null, "NPR"),
                new LedgerDatabase.Entry(2, "A", false, 2500, "", "", 0, "", true, true, null, null, "USD"),
                new LedgerDatabase.Entry(3, "A", true, 500, "", "", 0, "", true, true, 1L, null, "USD"),
                new LedgerDatabase.Entry(4, "A", true, 900, "", "", 0, "", true, false, null, null, "USD"));
        LedgerTotals npr = LedgerTotals.forCurrency(records, "NPR");
        LedgerTotals usd = LedgerTotals.forCurrency(records, "USD");
        assertEquals("100.00", LedgerTotals.format(npr.income()));
        assertEquals("0.00", LedgerTotals.format(npr.expenses()));
        assertEquals("0.00", LedgerTotals.format(usd.income()));
        assertEquals("25.00", LedgerTotals.format(usd.expenses()));
        assertEquals("5.00", LedgerTotals.format(usd.loanDeposits()));
    }
}

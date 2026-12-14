package com.example.smsledger;

import org.junit.Test;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.*;

public class LoanOverviewTest {
    private static LedgerDatabase.Entry entry(long id, boolean deposit, long amount, boolean included,
                                               boolean known, Long loanId, String currency) {
        return new LedgerDatabase.Entry(id, "A", deposit, amount, "", "Uncategorized",
                0, "", known, included, loanId, null, currency);
    }

    private static LedgerDatabase.LoanAdjustment adjustment(long id, long loanId, boolean increase,
                                                             long amount, String currency) {
        return new LedgerDatabase.LoanAdjustment(id, loanId, increase, amount, currency, "", 0);
    }

    @Test public void totalsOpenLoanBalancesIncludingAdjustmentsAndOverpayments() {
        LoanOverview overview = LoanOverview.from(Arrays.asList(
                        new LedgerDatabase.Loan(1, "Lent", true, false),
                        new LedgerDatabase.Loan(2, "Borrowed", false, false),
                        new LedgerDatabase.Loan(3, "Closed", true, true),
                        new LedgerDatabase.Loan(4, "Overpaid", true, false)),
                Arrays.asList(
                        entry(1, false, 10000, true, true, 1L, "NPR"),
                        entry(2, true, 3000, true, true, 1L, "NPR"),
                        entry(3, false, 5000, true, true, 1L, "USD"),
                        entry(4, true, 1000, true, true, 1L, "USD"),
                        entry(5, true, 20000, true, true, 2L, "NPR"),
                        entry(6, false, 8000, true, true, 2L, "NPR"),
                        entry(7, false, 99999, true, true, 3L, "NPR"),
                        entry(8, true, 200, true, true, 4L, "NPR"),
                        entry(9, false, 99999, false, true, 1L, "NPR"),
                        entry(10, false, 99999, true, false, 1L, "NPR"),
                        entry(11, false, 99999, true, true, 1L, "UNKNOWN"),
                        entry(12, false, 99999, true, true, null, "NPR")),
                Arrays.asList(adjustment(1, 1, true, 1000, "NPR"),
                        adjustment(2, 1, false, 2000, "NPR"),
                        adjustment(3, 2, false, 2000, "NPR"),
                        adjustment(4, 3, true, 90000, "NPR")));
        assertEquals(BigInteger.valueOf(5800), overview.npr.lent);
        assertEquals(BigInteger.valueOf(10000), overview.npr.borrowed);
        assertEquals(BigInteger.valueOf(4000), overview.usd.lent);
        assertEquals(BigInteger.ZERO, overview.usd.borrowed);
        assertTrue(overview.npr.needsReview);
        assertFalse(overview.usd.needsReview);
    }

    @Test public void totalsDoNotOverflowWhenAddingLargeLoans() {
        LoanOverview overview = LoanOverview.from(Collections.singletonList(
                        new LedgerDatabase.Loan(1, "Lent", true, false)),
                Arrays.asList(entry(1, false, Long.MAX_VALUE, true, true, 1L, "NPR"),
                        entry(2, false, Long.MAX_VALUE, true, true, 1L, "NPR")),
                Collections.emptyList());
        assertEquals(BigInteger.valueOf(Long.MAX_VALUE).multiply(BigInteger.valueOf(2)), overview.npr.lent);
    }
}

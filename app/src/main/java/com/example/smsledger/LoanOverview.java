package com.example.smsledger;

import java.math.BigInteger;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class LoanOverview {
    static final class CurrencyTotals {
        BigInteger lent = BigInteger.ZERO;
        BigInteger borrowed = BigInteger.ZERO;
        boolean needsReview;
    }

    private static final class Balances {
        final boolean lent;
        final LoanBalance npr;
        final LoanBalance usd;

        Balances(boolean lent) {
            this.lent = lent;
            npr = new LoanBalance(lent);
            usd = new LoanBalance(lent);
        }

        LoanBalance forCurrency(String currency) {
            return "NPR".equals(currency) ? npr : "USD".equals(currency) ? usd : null;
        }
    }

    final CurrencyTotals npr = new CurrencyTotals();
    final CurrencyTotals usd = new CurrencyTotals();

    static LoanOverview from(List<LedgerDatabase.Loan> loans, List<LedgerDatabase.Entry> records,
                             List<LedgerDatabase.LoanAdjustment> adjustments) {
        Map<Long, Balances> balances = new HashMap<>();
        for (LedgerDatabase.Loan loan : loans) {
            if (!loan.settled) balances.put(loan.id, new Balances(loan.lent));
        }
        for (LedgerDatabase.Entry record : records) {
            Balances account = balances.get(record.loanId);
            if (account == null) continue;
            LoanBalance balance = account.forCurrency(record.currency);
            if (balance != null) balance.add(record.countsForTotals, record.directionKnown, record.deposit, record.paisa);
        }
        for (LedgerDatabase.LoanAdjustment adjustment : adjustments) {
            Balances account = balances.get(adjustment.loanId);
            if (account == null) continue;
            LoanBalance balance = account.forCurrency(adjustment.currency);
            if (balance != null) balance.addAdjustment(adjustment.increase, adjustment.paisa);
        }
        LoanOverview overview = new LoanOverview();
        for (Balances account : balances.values()) {
            add(overview.npr, account.lent, account.npr.outstanding());
            add(overview.usd, account.lent, account.usd.outstanding());
        }
        return overview;
    }

    private static void add(CurrencyTotals totals, boolean lent, BigInteger outstanding) {
        if (lent) totals.lent = totals.lent.add(outstanding);
        else totals.borrowed = totals.borrowed.add(outstanding);
        if (outstanding.signum() < 0) totals.needsReview = true;
    }
}

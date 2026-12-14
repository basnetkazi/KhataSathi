package com.example.smsledger;

import java.math.BigInteger;
import java.util.Locale;
import java.util.List;

final class LedgerTotals {
    private BigInteger deposits = BigInteger.ZERO;
    private BigInteger withdrawals = BigInteger.ZERO;
    private BigInteger loanDeposits = BigInteger.ZERO;
    private BigInteger loanWithdrawals = BigInteger.ZERO;

    void add(boolean included, boolean directionKnown, boolean deposit, long paisa, boolean loan) {
        if (!included || !directionKnown || paisa <= 0) return;
        BigInteger amount = BigInteger.valueOf(paisa);
        if (deposit) {
            deposits = deposits.add(amount);
            if (loan) loanDeposits = loanDeposits.add(amount);
        } else {
            withdrawals = withdrawals.add(amount);
            if (loan) loanWithdrawals = loanWithdrawals.add(amount);
        }
    }

    String display() {
        return display("NPR");
    }

    String display(String currency) {
        return "Included deposits: " + currency + " " + format(deposits) +
                "   Withdrawals: " + currency + " " + format(withdrawals) +
                "\nNet movement: " + currency + " " + format(deposits.subtract(withdrawals));
    }

    static LedgerTotals forCurrency(List<LedgerDatabase.Entry> records, String currency) {
        LedgerTotals totals = new LedgerTotals();
        for (LedgerDatabase.Entry record : records) {
            if (currency.equals(record.currency)) {
                totals.add(record.countsForTotals, record.directionKnown, record.deposit, record.paisa,
                        record.loanId != null);
            }
        }
        return totals;
    }

    String dashboard() {
        BigInteger income = income();
        BigInteger expenses = expenses();
        return "Income: NPR " + format(income) + "\nExpenses: NPR " + format(expenses) +
                "\nIncome minus expenses: NPR " + format(income.subtract(expenses)) +
                "\n\nLoan money in: NPR " + format(loanDeposits) +
                "\nLoan money out: NPR " + format(loanWithdrawals);
    }

    BigInteger income() {
        return deposits.subtract(loanDeposits);
    }

    BigInteger expenses() {
        return withdrawals.subtract(loanWithdrawals);
    }

    BigInteger loanDeposits() {
        return loanDeposits;
    }

    BigInteger loanWithdrawals() {
        return loanWithdrawals;
    }

    static String format(BigInteger paisa) {
        BigInteger[] parts = paisa.abs().divideAndRemainder(BigInteger.valueOf(100));
        return (paisa.signum() < 0 ? "-" : "") + parts[0] + "." +
                String.format(Locale.US, "%02d", parts[1].intValue());
    }
}

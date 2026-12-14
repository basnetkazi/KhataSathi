package com.example.smsledger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class TransactionSearch {
    private final Map<Long, LedgerDatabase.Account> accounts = new HashMap<>();
    private final Map<Long, LedgerDatabase.Loan> loans = new HashMap<>();

    TransactionSearch(List<LedgerDatabase.Account> accounts, List<LedgerDatabase.Loan> loans) {
        for (LedgerDatabase.Account account : accounts) this.accounts.put(account.id, account);
        for (LedgerDatabase.Loan loan : loans) this.loans.put(loan.id, loan);
    }

    List<LedgerDatabase.Entry> filter(List<LedgerDatabase.Entry> records, String text) {
        return filter(records, text, -1, -1);
    }

    List<LedgerDatabase.Entry> filter(List<LedgerDatabase.Entry> records, String text, long minimum, long maximum) {
        String query = text.trim().toLowerCase(Locale.ROOT);
        if (query.isEmpty() && minimum < 0 && maximum < 0) return records;
        List<LedgerDatabase.Entry> matches = new ArrayList<>();
        for (LedgerDatabase.Entry record : records) {
            if ((minimum >= 0 || maximum >= 0) && (record.paisa <= 0 ||
                    (minimum >= 0 && record.paisa < minimum) ||
                    (maximum >= 0 && record.paisa > maximum))) continue;
            if (query.isEmpty() || matches(record, query)) matches.add(record);
        }
        return matches;
    }

    private boolean matches(LedgerDatabase.Entry record, String query) {
        if (contains(record.account, query) || contains(record.category, query) || contains(record.remark, query) ||
                contains(record.userRemark, query)) return true;
        if (record.paisa > 0) {
            String amount = String.format(Locale.US, "%d.%02d", record.paisa / 100, record.paisa % 100);
            String amountQuery = query.replace(",", "");
            if (!amountQuery.isEmpty() && amount.contains(amountQuery)) return true;
        }
        LedgerDatabase.Account account = accounts.get(record.accountId);
        if (account != null) {
            for (String identifier : account.identifiers) {
                if (contains(identifier, query)) return true;
            }
        }
        LedgerDatabase.Loan loan = loans.get(record.loanId);
        return loan != null && contains(loan.name, query);
    }

    private static boolean contains(String value, String query) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(query);
    }
}

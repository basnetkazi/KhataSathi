package com.example.smsledger;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class TransactionSearchTest {
    @Test public void searchesAmountAccountIdentifiersLoanOwnerAndCategory() {
        LedgerDatabase.Account account = new LedgerDatabase.Account(1, "Savings", "bank", "11###2345", true);
        account.identifiers.add("22##6789");
        LedgerDatabase.Loan loan = new LedgerDatabase.Loan(2, "Morgan", true, false);
        LedgerDatabase.Entry entry = new LedgerDatabase.Entry(1, "Savings", false, 123456,
                "Utilities payment", "House Rent", 0, "", true, true, 2L, 1L, "NPR");
        LedgerDatabase.Entry other = new LedgerDatabase.Entry(2, "Wallet", true, 0,
                "", "Salary", 0, "", false, true, null, null, "USD");
        TransactionSearch search = new TransactionSearch(Collections.singletonList(account),
                Collections.singletonList(loan));
        List<LedgerDatabase.Entry> records = Arrays.asList(entry, other);
        for (String query : new String[]{"1,234.56", "234.5", "sAvInGs", "6789", "MORGAN", "rent", "utilities"}) {
            assertEquals(query, Collections.singletonList(entry), search.filter(records, query));
        }
        assertEquals(Collections.singletonList(other), search.filter(records, "wallet"));
        assertTrue(search.filter(records, "not found").isEmpty());
        assertTrue(search.filter(records, ",").isEmpty());
        assertEquals(records, search.filter(records, "  "));
    }

    @Test public void amountBoundsAreInclusiveCombineWithSearchAndExcludeUnknownAmounts() {
        LedgerDatabase.Entry below = new LedgerDatabase.Entry(1, "Savings", false, 9999,
                "", "Food", 0, "", true, true, null, null, "NPR");
        LedgerDatabase.Entry lower = new LedgerDatabase.Entry(2, "Savings", false, 10000,
                "", "Food", 0, "", true, true, null, null, "NPR");
        LedgerDatabase.Entry upper = new LedgerDatabase.Entry(3, "Wallet", true, 20000,
                "", "Food", 0, "", true, true, null, null, "USD");
        LedgerDatabase.Entry above = new LedgerDatabase.Entry(4, "Savings", false, 20001,
                "", "Food", 0, "", true, true, null, null, "NPR");
        LedgerDatabase.Entry unknown = new LedgerDatabase.Entry(5, "Savings", false, 0,
                "", "Food", 0, "", true, true, null, null, "NPR");
        List<LedgerDatabase.Entry> records = Arrays.asList(below, lower, upper, above, unknown);
        TransactionSearch search = new TransactionSearch(Collections.emptyList(), Collections.emptyList());
        assertEquals(Arrays.asList(lower, upper), search.filter(records, "", 10000, 20000));
        assertEquals(Collections.singletonList(lower), search.filter(records, "savings", 10000, 20000));
        assertEquals(Collections.singletonList(upper), search.filter(records, "", 20000, 20000));
        assertEquals(Arrays.asList(below, lower), search.filter(records, "", -1, 10000));
        assertEquals(Arrays.asList(upper, above), search.filter(records, "", 20000, -1));
        assertEquals(Arrays.asList(below, lower, upper, above), search.filter(records, "", 0, -1));
        assertEquals(records, search.filter(records, "", -1, -1));
    }
}

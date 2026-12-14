package com.example.smsledger;

import org.junit.Test;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class AccountRecordsTest {
    private LedgerDatabase.Entry entry(long id, Long accountId, String body) {
        return new LedgerDatabase.Entry(id, "account", true, 100, "", "", id, body,
                true, false, null, accountId);
    }

    @Test public void filtersByLinkedAccountAndKeepsStatementOrder() {
        List<LedgerDatabase.Entry> all = Arrays.asList(entry(3, 10L, "Bank: Nabil Bank"),
                entry(2, 20L, "Bank: Other Bank"), entry(1, 10L, "- Nabil Bank"),
                entry(0, null, "Bank: Other Bank"));
        List<LedgerDatabase.Entry> linked = AccountRecords.forAccount(all, 10);
        assertEquals(2, linked.size());
        assertEquals(3, linked.get(0).id);
        assertEquals(1, linked.get(1).id);
        assertEquals("Nabil Bank", AccountRecords.bankName(linked));
    }

    @Test public void requiresExplicitUnambiguousBankName() {
        assertNull(AccountRecords.bankName(Arrays.asList(entry(1, 1L, "Dear customer, your account 1234 was deposited."))));
        assertNull(AccountRecords.bankName(Arrays.asList(entry(1, 1L, "Transfer to Nabil Bank account"))));
        assertNull(AccountRecords.bankName(Arrays.asList(entry(1, 1L, "Your bank"))));
        assertNull(AccountRecords.bankName(Arrays.asList(entry(1, 1L, "Bank: Nabil Bank"),
                entry(2, 1L, "Bank: Other Bank"))));
        assertEquals("Example Bank Ltd.", AccountRecords.bankName(Arrays.asList(
                entry(1, 1L, "Dear customer, deposited NPR 100.\n- Example Bank Ltd."))));
        assertEquals("Example Bank", AccountRecords.bankNameFromMessage("Deposit NPR 1\nBank: Example Bank"));
        assertNull(AccountRecords.bankNameFromMessage("Deposit NPR 1\nBank: First Bank\n- Other Bank"));
        assertEquals("1234 - Example Bank", AccountRecords.displayName("1234", "Example Bank"));
        assertEquals("My Example Bank", AccountRecords.displayName("My Example Bank", "Example Bank"));
    }

    @Test public void collectsDistinctSendersFromLinkedRecords() {
        List<LedgerDatabase.Entry> all = Arrays.asList(
                new LedgerDatabase.Entry(3, "A", true, 100, "", "", 3, "", true, true, null, 1L, "NPR", "BANKSMS"),
                new LedgerDatabase.Entry(2, "A", true, 100, "", "", 2, "", true, true, null, 1L, "NPR", "banksms"),
                new LedgerDatabase.Entry(4, "A", true, 100, "", "", 4, "", true, true, null, 1L, "NPR", " +123 "),
                entry(5, 1L, ""),
                new LedgerDatabase.Entry(1, "B", true, 100, "", "", 1, "", true, true, null, 2L, "NPR", "OTHER"));
        assertEquals(Arrays.asList("BANKSMS", "+123"), AccountRecords.senderNames(AccountRecords.forAccount(all, 1)));
        assertEquals(Arrays.asList("OTHER"), AccountRecords.senderNames(AccountRecords.forAccount(all, 2)));
    }

    @Test public void displayKeepsSenderNamesWithoutSmsAndAlertSuffixes() {
        assertEquals("1234 - Nabil", AccountRecords.displayName("1234", null,
                Arrays.asList("NabilSMS", "NabilALERT", "nabil")));
        assertEquals("1234 - Nabil", AccountRecords.displayName("1234", null,
                Arrays.asList("NabilSMSALERT", "NabilAlertSMS", "SMS", "ALERT")));
        assertEquals("1234 - Nabil", AccountRecords.displayName("1234", null,
                Arrays.asList("Nabil-SMS_ALERT")));
        assertEquals("1234 - SMSBank - +12345", AccountRecords.displayName("1234", null,
                Arrays.asList("SMSBank", "+12345")));
        assertEquals("1234 - Example Bank", AccountRecords.displayName("1234", "Example Bank",
                Arrays.asList("ExampleSMS")));
        assertEquals("1234", AccountRecords.displayName("1234", null, Arrays.asList("SMS", "ALERT")));
    }
}

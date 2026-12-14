package com.example.smsledger;

import org.junit.Test;
import static org.junit.Assert.*;

public class TransactionParserTest {
    @Test public void nonnegativeFilterAmountsKeepCurrencyPrecisionAndRejectInvalidInput() {
        assertEquals(0, TransactionParser.parseNonnegativeAmount("0.00"));
        assertEquals(123456, TransactionParser.parseNonnegativeAmount("1,234.56"));
        for (String invalid : new String[]{"", "-1", "1.234", "99999999999999999999"}) {
            try {
                TransactionParser.parseNonnegativeAmount(invalid);
                fail("Invalid amount accepted: " + invalid);
            } catch (IllegalArgumentException expected) {
                assertNotNull(expected.getMessage());
            }
        }
        try {
            TransactionParser.parseAmount("0");
            fail("Transaction amounts must remain positive");
        } catch (IllegalArgumentException expected) {
            assertNotNull(expected.getMessage());
        }
    }

    @Test public void parsesDepositWithRemark() {
        TransactionParser.Transaction t = TransactionParser.parse(
                "Dear customer, your 1111#####2222 has been deposited by nrs 1,250.50 on today\nremark: sent to xyz");
        assertNotNull(t);
        assertEquals("1111#####2222", t.account);
        assertTrue(t.deposit);
        assertTrue(t.directionKnown);
        assertEquals(125050, t.paisa);
        assertEquals("sent to xyz", t.remark);
    }

    @Test public void extractsInlineAndTransferRemarksWithoutIncludingOtherFields() {
        assertEquals("Groceries", TransactionParser.parse(
                "Your 1234 was debited NPR 50. Remarks: Groceries; Balance: 900").remark);
        assertEquals("School fee", TransactionParser.parse(
                "Your 1234 was debited NPR 50 | Rmark=School fee | Ref No: 123").remark);
        assertEquals("dinner, \"food\"", TransactionParser.parse(
                "Withdrawal NPR 10\nremark: dinner, \"food\"").remark);
        assertEquals("Get wel", TransactionParser.parse(
                "C#008XX4321 Dr by NPR 10000 on 28Nov26 01:29:24 - FT,176887226,Get wel").remark);
        assertEquals("", TransactionParser.extractRemark("Withdrawal NPR 10. Transaction reference: 123"));
        assertEquals("", TransactionParser.extractRemark("Withdrawal NPR 10\nRemark:\nBalance: NPR 50"));
        assertEquals("", TransactionParser.extractRemark("Withdrawal NPR 10 - FT,123,"));
    }

    @Test public void parsesWithdrawalSpelling() {
        TransactionParser.Transaction t = TransactionParser.parse(
                "Dear customer, your 1111#####2222 has been withdrawen by nrs 100 on today");
        assertNotNull(t);
        assertFalse(t.deposit);
        assertEquals(10000, t.paisa);
    }

    @Test public void keepsAmbiguousMessagesForReview() {
        TransactionParser.Transaction t = TransactionParser.parse(
                "your 1111#####2222 has been deposited/withdrawen by nrs 100");
        assertNotNull(t);
        assertFalse(t.directionKnown);
        assertEquals(10000, t.paisa);
    }

    @Test public void capturesKeywordWithoutRequiringARecognizedFormat() {
        TransactionParser.Transaction t = TransactionParser.parse("Withdrawal notice for account 1234");
        assertNotNull(t);
        assertTrue(t.directionKnown);
        assertFalse(t.deposit);
        assertEquals("1234", t.account);
        assertEquals(0, t.paisa);
    }

    @Test public void parsesCrAndDrByAmountsWithoutConfusingTheBalance() {
        TransactionParser.Transaction credit = TransactionParser.parse(
                "Account #1234 Cr by NPR 1,250.50. Balance NPR 9000");
        assertEquals("#1234", credit.account);
        assertTrue(credit.directionKnown);
        assertTrue(credit.deposit);
        assertEquals(125050, credit.paisa);
        assertEquals("NPR", credit.currency);
        TransactionParser.Transaction debit = TransactionParser.parse("Account #1234 DR. by USD 20.25");
        assertTrue(debit.directionKnown);
        assertFalse(debit.deposit);
        assertEquals(2025, debit.paisa);
        assertEquals("USD", debit.currency);
        TransactionParser.Transaction unknown = TransactionParser.parse("Account #1234 Cr by 100. Balance NPR 9000");
        assertEquals(10000, unknown.paisa);
        assertEquals("UNKNOWN", unknown.currency);
        assertEquals(0, TransactionParser.parse("Account #1234 Cr by 1.234 Balance NPR 9000").paisa);
        TransactionParser.Transaction multiple = TransactionParser.parse("Account #1234 Cr by 100 Dr by 50");
        assertFalse(multiple.directionKnown);
        assertEquals(0, multiple.paisa);
        assertNull(TransactionParser.parse("Dr Smith has an appointment"));
    }

    @Test public void recognizesCreditedAndDebitedWithoutMistakingCreditCardForIncome() {
        TransactionParser.Transaction credit = TransactionParser.parse("Account 1234 CREDITED NPR 100");
        assertTrue(credit.directionKnown);
        assertTrue(credit.deposit);
        assertEquals(10000, credit.paisa);
        TransactionParser.Transaction debit = TransactionParser.parse("Credit card 1234 debited USD 20");
        assertTrue(debit.directionKnown);
        assertFalse(debit.deposit);
        assertEquals("USD", debit.currency);
        assertFalse(TransactionParser.parse("Account debiyted NPR 50").deposit);
        assertFalse(TransactionParser.parse("Account credited and debited NPR 50").directionKnown);
        assertNull(TransactionParser.parse("Your credit card offer is ready"));
    }

    @Test public void recognizesTaggedAccountBeforeAbbreviatedTransaction() {
        TransactionParser.Transaction debit = TransactionParser.parse(
                "C#008XX4321 Dr by NPR 10000 on 28Nov26 01:29:24 - FT,176887226,Get wel");
        assertEquals("C#008XX4321", debit.account);
        assertTrue(debit.directionKnown);
        assertFalse(debit.deposit);
        assertEquals(1000000, debit.paisa);
        assertEquals("NPR", debit.currency);
        assertEquals("AC#008XX4321", TransactionParser.parse(
                "AC#008XX4321 Dr by NPR 10000 on 28Nov26 01:29:24 - FT,176887226,Get wel").account);
        assertEquals("c#008xx4321", TransactionParser.parse("c#008xx4321 cr by USD 5").account);
        assertEquals("Unknown", TransactionParser.parse("XAC#008XX4321 Dr by NPR 5").account);
        assertEquals("Unknown", TransactionParser.parse("C#notice Dr by NPR 5").account);
        assertEquals("Unknown", TransactionParser.parse("C#008XX4321 was debited NPR 5").account);
        assertEquals("Unknown", TransactionParser.parse(
                "C#008XX4321 Dr by NPR 5 C#009XX1234 Cr by NPR 5").account);
    }

    @Test public void recognizesBareMaskedAccountBeforeAbbreviatedTransaction() {
        assertEquals("1###6789", TransactionParser.parse("1###6789 Dr by NPR 100").account);
        assertEquals("###6789", TransactionParser.parse("###6789 Cr by NPR 100").account);
        assertEquals("Unknown", TransactionParser.parse("X1###6789 Dr by NPR 100").account);
    }

    @Test public void leavesUncertainAmountsForReview() {
        assertEquals(0, TransactionParser.parse("Deposited nrs 0").paisa);
        assertEquals(0, TransactionParser.parse("Deposited nrs 1.234").paisa);
        assertEquals(0, TransactionParser.parse("Deposited nrs 12,34").paisa);
        assertEquals(0, TransactionParser.parse("Deposited NPR 100, balance NPR 200").paisa);
        assertEquals(10000, TransactionParser.parse("Withdrawal of NPR 100.").paisa);
    }

    @Test public void ignoresUnrelatedMessages() {
        assertNull(TransactionParser.parse("Your delivery cost is nrs 100"));
    }

    @Test public void detectsCurrencyOnlyForAnUnambiguousAmount() {
        assertEquals("NPR", TransactionParser.parse("Deposit NRs 100").currency);
        assertEquals("USD", TransactionParser.parse("Withdrawal USD 1,250.50").currency);
        assertEquals(125050, TransactionParser.parse("Withdrawal US$1,250.50").paisa);
        assertEquals("UNKNOWN", TransactionParser.parse("Deposit $12.30").currency);
        assertEquals(1230, TransactionParser.parse("Deposit $12.30").paisa);
        assertEquals("UNKNOWN", TransactionParser.parse("Deposit USD 100, balance NPR 200").currency);
        assertEquals("UNKNOWN", TransactionParser.parse("Deposit EUR 100").currency);
        assertEquals("UNKNOWN", TransactionParser.parse("Deposit USD 1.234").currency);
    }
}

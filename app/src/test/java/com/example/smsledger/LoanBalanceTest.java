package com.example.smsledger;

import org.junit.Test;
import java.math.BigInteger;
import static org.junit.Assert.*;

public class LoanBalanceTest {
    @Test public void lentLoanSubtractsRepayments() {
        LoanBalance balance = new LoanBalance(true);
        balance.add(true, true, false, 10000);
        balance.add(true, true, true, 4000);
        balance.add(false, true, true, 1000);
        balance.add(true, false, true, 1000);
        assertEquals(BigInteger.valueOf(6000), balance.outstanding());
    }

    @Test public void borrowedLoanSubtractsRepaymentsAndShowsOverpayment() {
        LoanBalance balance = new LoanBalance(false);
        balance.add(true, true, true, 10000);
        balance.add(true, true, false, 11000);
        assertEquals(BigInteger.valueOf(-1000), balance.outstanding());
    }

    @Test public void manualAdjustmentsIncreaseOrDecreaseOutstandingForEitherLoanType() {
        for (boolean lent : new boolean[]{true, false}) {
            LoanBalance balance = new LoanBalance(lent);
            balance.add(true, true, !lent, 10000);
            balance.addAdjustment(true, 5000);
            balance.addAdjustment(false, 3000);
            assertEquals(BigInteger.valueOf(12000), balance.outstanding());
        }
    }
}

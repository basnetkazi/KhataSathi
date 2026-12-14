package com.example.smsledger;

import java.math.BigInteger;

final class LoanBalance {
    private final boolean lent;
    private BigInteger outstanding = BigInteger.ZERO;

    LoanBalance(boolean lent) {
        this.lent = lent;
    }

    void add(boolean included, boolean directionKnown, boolean deposit, long paisa) {
        if (!included || !directionKnown || paisa <= 0) return;
        BigInteger amount = BigInteger.valueOf(paisa);
        outstanding = deposit == lent ? outstanding.subtract(amount) : outstanding.add(amount);
    }

    void addAdjustment(boolean increase, long paisa) {
        if (paisa <= 0) throw new IllegalArgumentException("Adjustment must be positive.");
        BigInteger amount = BigInteger.valueOf(paisa);
        outstanding = increase ? outstanding.add(amount) : outstanding.subtract(amount);
    }

    BigInteger outstanding() {
        return outstanding;
    }
}

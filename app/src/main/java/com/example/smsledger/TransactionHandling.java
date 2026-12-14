package com.example.smsledger;

enum TransactionHandling {
    RECORDS_ONLY("Show in records, hide on dashboard; don't count"),
    HIDDEN("Hide from dashboard and records; don't count"),
    COUNT("Show and count in calculations");

    final String label;

    TransactionHandling(String label) {
        this.label = label;
    }

    boolean counts(boolean included) {
        return included || this == COUNT;
    }
}

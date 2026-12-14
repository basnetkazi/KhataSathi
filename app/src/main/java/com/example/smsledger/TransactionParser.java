package com.example.smsledger;

import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class TransactionParser {
    private static final Pattern DEPOSIT = Pattern.compile("(?i)\\b(?:deposit(?:ed)?|credited)\\b");
    private static final Pattern WITHDRAWAL = Pattern.compile(
            "(?i)\\b(?:withdraw(?:al|n|en|ed)?|withdrew|debited|debiyted)\\b");
    private static final String NUMBER = "(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\\.[0-9]{1,2})?";
    private static final String CURRENCY = "(?:nrs\\.?|npr|rs\\.?|usd|us\\$|\\$)";
    private static final Pattern ABBREVIATION = Pattern.compile("(?i)\\b(cr|dr)\\.?\\s+by\\b");
    private static final Pattern ABBREVIATED_AMOUNT = Pattern.compile(
            "(?i)\\b(?:cr|dr)\\.?\\s+by\\s*(" + CURRENCY + ")?\\s*(" + NUMBER +
                    ")(?![0-9]|[.,][0-9])");
    private static final Pattern AMOUNT = Pattern.compile(
            "(?i)(?<![a-z0-9])(" + CURRENCY + ")\\s*(" +
                    NUMBER + ")(?![0-9]|[.,][0-9])");
    private static final Pattern ACCOUNT = Pattern.compile(
            "(?i)\\b(?:your\\s+(?:account\\s+)?|(?:account|a/c)\\s*(?:no\\.?\\s*|number\\s*)?[:\\-]?\\s*)" +
            "([a-z0-9*#-]+)");
    private static final Pattern TAGGED_ACCOUNT = Pattern.compile(
            "(?i)(?<![a-z0-9*#-])(a?c#[a-z0-9*#-]*[0-9][a-z0-9*#-]*)" +
                    "(?![a-z0-9*#-])(?=\\s+(?:cr|dr)\\.?\\s+by\\b)");
    private static final Pattern MASKED_ACCOUNT = Pattern.compile(
            "(?i)(?<![a-z0-9*#-])([0-9]*[#*]{2,}[0-9]{4,5})" +
                    "(?![a-z0-9*#-])(?=\\s+(?:cr|dr)\\.?\\s+by\\b)");
    private static final Pattern REMARK = Pattern.compile(
            "(?i)(?<![\\p{L}\\p{N}_])(?:remarks?|rmark|rem)[ \\t]*(?::|=|-(?=[ \\t]))[ \\t]*([^\\r\\n]*)");
    private static final Pattern TRANSFER_REMARK = Pattern.compile(
            "(?im)(?:^|[ \\t]+-[ \\t]*)FT[ \\t]*,[ \\t]*[a-z0-9-]+[ \\t]*,[ \\t]*([^\\r\\n]*)");
    private static final Pattern NEXT_FIELD = Pattern.compile(
            "(?i)(?:[;,|][ \\t]*|\\.[ \\t]+|[ \\t]{2,})" +
                    "(?:available[ \\t]+balance|balance|bal|date|time|" +
                    "(?:txn|transaction|ref|reference)[ \\t]*(?:id|no\\.?|number)?|bank)" +
                    "[ \\t]*[:=]");

    static Transaction parse(String body) {
        if (body == null) return null;
        boolean deposit = DEPOSIT.matcher(body).find();
        boolean withdrawal = WITHDRAWAL.matcher(body).find();
        Matcher abbreviations = ABBREVIATION.matcher(body);
        int abbreviationCount = 0;
        while (abbreviations.find()) {
            abbreviationCount++;
            if (abbreviations.group(1).equalsIgnoreCase("cr")) deposit = true;
            else withdrawal = true;
        }
        if (!deposit && !withdrawal) return null;

        long paisa = 0;
        String currency = "UNKNOWN";
        Matcher amounts = (abbreviationCount > 0 ? ABBREVIATED_AMOUNT : AMOUNT).matcher(body);
        if (abbreviationCount <= 1 && amounts.find()) {
            String marker = amounts.group(1);
            String amount = amounts.group(2);
            if (!amounts.find()) {
                try {
                    paisa = parseAmount(amount);
                    currency = currency(marker);
                } catch (IllegalArgumentException e) {
                    // Keep the message for review when its amount is not usable.
                }
            }
        }

        String account = "Unknown";
        Matcher accounts = ACCOUNT.matcher(body);
        while (accounts.find()) {
            String candidate = accounts.group(1);
            if (candidate.matches(".*[0-9*#].*")) {
                account = candidate;
                break;
            }
        }
        if (account.equals("Unknown")) {
            Matcher tagged = TAGGED_ACCOUNT.matcher(body);
            if (tagged.find()) {
                String candidate = tagged.group(1);
                if (!tagged.find()) account = candidate;
            }
        }
        if (account.equals("Unknown")) {
            Matcher masked = MASKED_ACCOUNT.matcher(body);
            if (masked.find()) {
                String candidate = masked.group(1);
                if (!masked.find()) account = candidate;
            }
        }
        return new Transaction(account, deposit, deposit != withdrawal, paisa, currency,
                extractRemark(body));
    }

    static String extractRemark(String body) {
        if (body == null || body.isEmpty()) return "";
        Matcher labeled = REMARK.matcher(body);
        while (labeled.find()) {
            String value = remarkValue(labeled.group(1));
            if (!value.isEmpty()) return value;
        }
        Matcher transfer = TRANSFER_REMARK.matcher(body);
        return transfer.find() ? remarkValue(transfer.group(1)) : "";
    }

    private static String remarkValue(String text) {
        Matcher nextField = NEXT_FIELD.matcher(text);
        return (nextField.find() ? text.substring(0, nextField.start()) : text).trim();
    }

    private static String currency(String marker) {
        if (marker == null || marker.equals("$")) return "UNKNOWN";
        String upper = marker.toUpperCase(java.util.Locale.ROOT);
        return upper.equals("USD") || upper.equals("US$") ? "USD" : "NPR";
    }

    static long parseAmount(String amount) {
        long paisa = parseNonnegativeAmount(amount);
        if (paisa <= 0) throw new IllegalArgumentException("Amount must be greater than zero");
        return paisa;
    }

    static long parseNonnegativeAmount(String amount) {
        if (amount == null || !amount.matches(NUMBER)) {
            throw new IllegalArgumentException("Enter a valid amount with at most two decimal places");
        }
        try {
            return new BigDecimal(amount.replace(",", "")).movePointRight(2).longValueExact();
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("Amount is too large", e);
        }
    }

    static final class Transaction {
        final String account;
        final boolean deposit;
        final boolean directionKnown;
        final long paisa;
        final String currency;
        final String remark;

        Transaction(String account, boolean deposit, boolean directionKnown, long paisa, String currency, String remark) {
            this.account = account;
            this.deposit = deposit;
            this.directionKnown = directionKnown;
            this.paisa = paisa;
            this.currency = currency;
            this.remark = remark;
        }
    }

    private TransactionParser() {}
}

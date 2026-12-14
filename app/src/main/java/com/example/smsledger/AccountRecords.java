package com.example.smsledger;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class AccountRecords {
    private static final Pattern LABELED_BANK = Pattern.compile(
            "(?im)^[ \\t]*bank(?:[ \\t]+name)?[ \\t]*:[ \\t]*([a-z][a-z .&'-]{1,79})[ \\t]*$");
    private static final Pattern BANK_SIGNATURE = Pattern.compile(
            "(?im)^[ \\t]*(?:-[ \\t]*)?([a-z][a-z.&'-]*(?:[ \\t]+[a-z][a-z.&'-]*){0,3}" +
                    "[ \\t]+bank(?:[ \\t]+(?:ltd\\.?|limited))?)[ \\t]*$");
    private static final Pattern SENDER_SUFFIX = Pattern.compile("(?i)(?:sms|alert)$");

    static List<LedgerDatabase.Entry> forAccount(List<LedgerDatabase.Entry> entries, long accountId) {
        List<LedgerDatabase.Entry> result = new ArrayList<>();
        for (LedgerDatabase.Entry entry : entries) {
            if (entry.accountId != null && entry.accountId == accountId) result.add(entry);
        }
        return result;
    }

    static String bankName(List<LedgerDatabase.Entry> entries) {
        Map<String, String> names = new LinkedHashMap<>();
        for (LedgerDatabase.Entry entry : entries) {
            collectNames(entry.body, LABELED_BANK, names);
            collectNames(entry.body, BANK_SIGNATURE, names);
        }
        return names.size() == 1 ? names.values().iterator().next() : null;
    }

    static String bankNameFromMessage(String body) {
        Map<String, String> names = new LinkedHashMap<>();
        collectNames(body, LABELED_BANK, names);
        collectNames(body, BANK_SIGNATURE, names);
        return names.size() == 1 ? names.values().iterator().next() : null;
    }

    static String displayName(String name, String bank) {
        return bank == null || name.toLowerCase(Locale.ROOT).contains(bank.toLowerCase(Locale.ROOT))
                ? name : name + " - " + bank;
    }

    static String displayName(String name, String bank, List<String> senders) {
        String label = displayName(name, bank);
        for (String sender : senders) {
            String cleaned = sender.trim();
            Matcher suffix = SENDER_SUFFIX.matcher(cleaned);
            while (suffix.find()) {
                cleaned = cleaned.substring(0, suffix.start()).replaceAll("[\\s_.-]+$", "");
                suffix = SENDER_SUFFIX.matcher(cleaned);
            }
            if (!cleaned.isEmpty()) label = displayName(label, cleaned);
        }
        return label;
    }

    static List<String> senderNames(List<LedgerDatabase.Entry> entries) {
        Map<String, String> senders = new LinkedHashMap<>();
        for (LedgerDatabase.Entry entry : entries) {
            String sender = entry.sender.trim().replaceAll("\\s+", " ");
            if (!sender.isEmpty()) senders.putIfAbsent(sender.toLowerCase(Locale.ROOT), sender);
        }
        return new ArrayList<>(senders.values());
    }

    private static void collectNames(String body, Pattern pattern, Map<String, String> names) {
        Matcher matcher = pattern.matcher(body);
        while (matcher.find()) {
            String name = matcher.group(1).trim().replaceAll("\\s+", " ");
            if (name.equalsIgnoreCase("your bank") || name.equalsIgnoreCase("the bank")) continue;
            names.put(name.toLowerCase(Locale.ROOT), name);
        }
    }

    private AccountRecords() {}
}

package com.example.smsledger;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

final class CategoryBreakdown {
    static final class Slice {
        final String name;
        final BigInteger amount;
        final int color;

        Slice(String name, BigInteger amount, int color) {
            this.name = name;
            this.amount = amount;
            this.color = color;
        }
    }

    private static final class Group {
        final String name;
        final Integer color;
        BigInteger amount = BigInteger.ZERO;

        Group(String name, Integer color) {
            this.name = name;
            this.color = color;
        }
    }

    final List<Slice> slices;
    final BigInteger total;

    private CategoryBreakdown(List<Slice> slices, BigInteger total) {
        this.slices = Collections.unmodifiableList(slices);
        this.total = total;
    }

    static CategoryBreakdown from(List<LedgerDatabase.Entry> records, boolean deposit, String currency) {
        if (!"NPR".equals(currency) && !"USD".equals(currency)) {
            throw new IllegalArgumentException("Invalid chart currency.");
        }
        Map<String, Group> groups = new TreeMap<>();
        BigInteger total = BigInteger.ZERO;
        for (LedgerDatabase.Entry record : records) {
            if (!record.countsForTotals || !record.readyForTotals() || record.loanId != null ||
                    record.deposit != deposit || !currency.equals(record.currency)) continue;
            String name = record.category == null ? "" : record.category.trim();
            if (name.isEmpty() || name.equalsIgnoreCase("Uncategorized")) name = "Uncategorized";
            String key = name.toLowerCase(Locale.ROOT);
            Group group = groups.get(key);
            if (group == null) {
                group = new Group(name, record.categoryColor);
                groups.put(key, group);
            }
            BigInteger amount = BigInteger.valueOf(record.paisa);
            group.amount = group.amount.add(amount);
            total = total.add(amount);
        }
        Set<Integer> used = new HashSet<>();
        for (Group group : groups.values()) if (group.color != null) used.add(group.color);
        List<Slice> slices = new ArrayList<>();
        for (Map.Entry<String, Group> entry : groups.entrySet()) {
            Group group = entry.getValue();
            int color;
            if (entry.getKey().equals("uncategorized")) {
                color = 0xff667c83;
            } else if (group.color != null) {
                color = group.color;
            } else {
                int count = CategoryColors.VALUES.length - 1;
                int start = (entry.getKey().hashCode() & 0x7fffffff) % count;
                int index = start;
                for (int i = 0; i < count; i++) {
                    index = (start + i) % count;
                    if (!used.contains(CategoryColors.VALUES[index + 1])) break;
                }
                color = CategoryColors.VALUES[index + 1];
                used.add(color);
            }
            slices.add(new Slice(group.name, group.amount, color));
        }
        slices.sort((a, b) -> {
            int byAmount = b.amount.compareTo(a.amount);
            return byAmount != 0 ? byAmount : a.name.compareToIgnoreCase(b.name);
        });
        return new CategoryBreakdown(slices, total);
    }

    static String percentage(BigInteger amount, BigInteger total) {
        if (total.signum() == 0) return "0.0%";
        return new BigDecimal(amount).multiply(BigDecimal.valueOf(100))
                .divide(new BigDecimal(total), 1, RoundingMode.HALF_UP).toPlainString() + "%";
    }
}

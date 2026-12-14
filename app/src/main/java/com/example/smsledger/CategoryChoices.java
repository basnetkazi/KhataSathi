package com.example.smsledger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class CategoryChoices {
    static final String CUSTOM = "Add custom category...";

    static List<String> forDirection(Boolean deposit, List<String> saved, String current) {
        List<String> result = new ArrayList<>();
        result.add("Uncategorized");
        if (deposit != null) {
            for (String value : saved) addUnique(result, value);
        }
        addUnique(result, current);
        result.add(CUSTOM);
        return result;
    }

    static List<String> defaults(boolean deposit) {
        return deposit
                ? Arrays.asList("Salary", "Business", "Gift", "Transfer", "Other income")
                : Arrays.asList("Food & dining", "Shopping", "Bills & utilities", "Transport",
                        "Transfer", "Other expense");
    }

    private static void addUnique(List<String> values, String value) {
        if (value == null || value.trim().isEmpty()) return;
        for (String existing : values) {
            if (existing.equalsIgnoreCase(value)) return;
        }
        values.add(value);
    }

    private CategoryChoices() {}
}

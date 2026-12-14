package com.example.smsledger;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;

public class CategoryChoicesTest {
    @Test public void choicesUseDirectionSpecificDefaultsAndSavedValues() {
        List<String> incomeSaved = new java.util.ArrayList<>(CategoryChoices.defaults(true));
        incomeSaved.addAll(Arrays.asList("Bonus", "salary"));
        List<String> expenseSaved = new java.util.ArrayList<>(CategoryChoices.defaults(false));
        expenseSaved.add("Rent");
        List<String> income = CategoryChoices.forDirection(true, incomeSaved, "Bonus");
        List<String> expenses = CategoryChoices.forDirection(false, expenseSaved, "Rent");
        assertTrue(income.contains("Salary"));
        assertTrue(income.contains("Bonus"));
        assertFalse(income.contains("Food & dining"));
        assertEquals(1, Collections.frequency(income, "Salary"));
        assertTrue(expenses.contains("Food & dining"));
        assertTrue(expenses.contains("Rent"));
        assertFalse(expenses.contains("Salary"));
    }

    @Test public void keepsLegacyAndCustomSentinelAsARealCategory() {
        List<String> choices = CategoryChoices.forDirection(null, Collections.emptyList(), CategoryChoices.CUSTOM);
        assertEquals(2, Collections.frequency(choices, CategoryChoices.CUSTOM));
        assertEquals("Uncategorized", choices.get(0));
    }
}

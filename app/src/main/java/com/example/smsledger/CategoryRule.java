package com.example.smsledger;

final class CategoryRule {
    final boolean deposit;
    final String currency;
    final long minimum;
    final long maximum;
    final String category;

    CategoryRule(boolean deposit, String currency, long minimum, long maximum, String category) {
        if (!"NPR".equals(currency) && !"USD".equals(currency)) {
            throw new IllegalArgumentException("Choose NPR or USD.");
        }
        if (minimum < 0 || maximum <= 0 || minimum > maximum) {
            throw new IllegalArgumentException("Enter a valid range with a positive maximum.");
        }
        if (category == null || category.trim().isEmpty() ||
                "Uncategorized".equalsIgnoreCase(category.trim())) {
            throw new IllegalArgumentException("Choose a category.");
        }
        this.deposit = deposit;
        this.currency = currency;
        this.minimum = minimum;
        this.maximum = maximum;
        this.category = category.trim();
    }

    boolean matches(TransactionParser.Transaction transaction) {
        return transaction.directionKnown && transaction.paisa > 0 && transaction.deposit == deposit &&
                currency.equals(transaction.currency) &&
                transaction.paisa >= minimum && transaction.paisa <= maximum;
    }

    boolean sameAs(CategoryRule other) {
        return other != null && deposit == other.deposit && currency.equals(other.currency) &&
                minimum == other.minimum && maximum == other.maximum &&
                category.equalsIgnoreCase(other.category);
    }
}

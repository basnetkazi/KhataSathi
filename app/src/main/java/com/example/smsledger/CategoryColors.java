package com.example.smsledger;

final class CategoryColors {
    static final String[] NAMES = {"None", "Red", "Orange", "Gold", "Green", "Teal", "Blue", "Purple", "Pink"};
    static final Integer[] VALUES = {null, 0xffb33e3e, 0xffac591c, 0xff8a6c00, 0xff247442,
            0xff087d73, 0xff315fb4, 0xff7048a5, 0xffab4276};

    static boolean valid(Integer color) {
        for (Integer value : VALUES) if (java.util.Objects.equals(value, color)) return true;
        return false;
    }

    static int indexOf(Integer color) {
        for (int i = 0; i < VALUES.length; i++) {
            if (java.util.Objects.equals(VALUES[i], color)) return i;
        }
        throw new IllegalArgumentException("Invalid category color.");
    }

    static int background(int color) {
        return background(color, android.graphics.Color.WHITE);
    }

    static int background(int color, int base) {
        int red = (android.graphics.Color.red(color) + 7 * android.graphics.Color.red(base)) / 8;
        int green = (android.graphics.Color.green(color) + 7 * android.graphics.Color.green(base)) / 8;
        int blue = (android.graphics.Color.blue(color) + 7 * android.graphics.Color.blue(base)) / 8;
        return android.graphics.Color.rgb(red, green, blue);
    }

    private CategoryColors() {}
}

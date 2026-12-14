package com.example.smsledger;

import android.graphics.Bitmap;
import android.graphics.Canvas;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class CategoryPieViewTest {
    @Test public void drawsColoredSlicesAtTheirProportions() {
        int red = CategoryColors.VALUES[1];
        int blue = CategoryColors.VALUES[6];
        CategoryBreakdown breakdown = CategoryBreakdown.from(Arrays.asList(
                new LedgerDatabase.Entry(1, "A", true, 300, "", "First", 0, "", true,
                        true, null, null, "NPR", "", red),
                new LedgerDatabase.Entry(2, "A", true, 100, "", "Second", 0, "", true,
                        true, null, null, "NPR", "", blue)), true, "NPR");
        CategoryPieView view = new CategoryPieView(
                InstrumentationRegistry.getInstrumentation().getTargetContext(), breakdown, "test chart");
        view.layout(0, 0, 200, 200);
        Bitmap bitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(bitmap));
        assertEquals(red, bitmap.getPixel(150, 100));
        assertEquals(blue, bitmap.getPixel(70, 70));
        bitmap.recycle();
    }
}

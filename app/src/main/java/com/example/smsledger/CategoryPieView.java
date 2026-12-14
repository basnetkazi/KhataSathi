package com.example.smsledger;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import java.math.BigDecimal;
import java.math.MathContext;

final class CategoryPieView extends View {
    private final CategoryBreakdown breakdown;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    CategoryPieView(Context context, CategoryBreakdown breakdown, String description) {
        super(context);
        this.breakdown = breakdown;
        setContentDescription(description);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (breakdown.total.signum() <= 0) return;
        float size = Math.min(getWidth() - getPaddingLeft() - getPaddingRight(),
                getHeight() - getPaddingTop() - getPaddingBottom());
        if (size <= 0) return;
        float left = (getWidth() - size) / 2f;
        float top = (getHeight() - size) / 2f;
        RectF bounds = new RectF(left, top, left + size, top + size);
        float start = -90f;
        float drawn = 0f;
        for (int i = 0; i < breakdown.slices.size(); i++) {
            CategoryBreakdown.Slice slice = breakdown.slices.get(i);
            float sweep = i == breakdown.slices.size() - 1 ? 360f - drawn :
                    new BigDecimal(slice.amount).multiply(BigDecimal.valueOf(360))
                            .divide(new BigDecimal(breakdown.total), MathContext.DECIMAL64).floatValue();
            sweep = Math.max(0, Math.min(360f - drawn, sweep));
            paint.setColor(slice.color);
            canvas.drawArc(bounds, start, sweep, true, paint);
            start += sweep;
            drawn += sweep;
        }
    }
}

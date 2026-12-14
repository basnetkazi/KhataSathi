package com.example.smsledger;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.TextView;

import java.time.LocalDate;
import java.util.function.Consumer;

import io.github.aagitoex.nepdate.NepDate;

final class NepaliDatePicker {
    static void show(Activity activity, String title, LocalDate initial, Consumer<LocalDate> onSelected) {
        NepDate date = CalendarDates.nepali(initial);
        boolean clamped = date == null;
        if (date == null) date = initial.isBefore(NepDate.MIN.getAD()) ? NepDate.MIN : NepDate.MAX;

        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        if (clamped) {
            TextView warning = new TextView(activity);
            warning.setText("The current date is outside the supported BS calendar. " +
                    "Choose a BS date, or use AD in Settings.");
            form.addView(warning);
        }
        LinearLayout wheels = new LinearLayout(activity);
        wheels.setGravity(Gravity.CENTER);
        LinearLayout headings = new LinearLayout(activity);
        for (String label : new String[]{"Year", "Month", "Day"}) {
            TextView heading = new TextView(activity);
            heading.setText(label);
            heading.setGravity(Gravity.CENTER);
            headings.addView(heading, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        }
        NumberPicker year = picker(activity, NepDate.MIN.getYear(), NepDate.MAX.getYear(), date.getYear());
        NumberPicker month = picker(activity, 1, 12, date.getMonth());
        NumberPicker day = picker(activity, 1,
                NepDate.getDaysInMonth(date.getYear(), date.getMonth()), date.getDay());
        for (NumberPicker wheel : new NumberPicker[]{year, month, day}) {
            wheels.addView(wheel, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        }
        year.setContentDescription("BS year");
        month.setContentDescription("BS month");
        day.setContentDescription("BS day");
        NumberPicker.OnValueChangeListener updateDays = (picker, oldValue, newValue) -> {
            int max = NepDate.getDaysInMonth(year.getValue(), month.getValue());
            if (day.getValue() > max) day.setValue(max);
            day.setMaxValue(max);
        };
        year.setOnValueChangedListener(updateDays);
        month.setOnValueChangedListener(updateDays);
        form.addView(headings);
        form.addView(wheels);
        new AlertDialog.Builder(activity).setTitle(title + " (BS)")
                .setView(form).setNegativeButton("Cancel", null)
                .setPositiveButton("Set date", (dialog, which) -> {
                    year.clearFocus();
                    month.clearFocus();
                    day.clearFocus();
                    onSelected.accept(new NepDate(year.getValue(), month.getValue(), day.getValue()).getAD());
                })
                .show();
    }

    private static NumberPicker picker(Activity activity, int min, int max, int selected) {
        NumberPicker picker = new NumberPicker(activity);
        picker.setMinValue(min);
        picker.setMaxValue(max);
        picker.setWrapSelectorWheel(false);
        picker.setValue(selected);
        return picker;
    }

    private NepaliDatePicker() {}
}

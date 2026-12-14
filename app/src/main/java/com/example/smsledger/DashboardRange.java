package com.example.smsledger;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;

import io.github.aagitoex.nepdate.NepDate;

final class DashboardRange {
    enum Period {
        ALL("All time"), WEEK("This week"), MONTH("This BS month"), LAST_MONTH("Last BS month"),
        YEAR("This BS year"), DAYS_15("Last 15 days"), DAYS_30("Last 30 days"),
        DAYS_60("Last 60 days"), DAYS_90("Last 90 days"), DAYS_120("Last 120 days"),
        CUSTOM("Custom dates");

        final String label;
        Period(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    final LocalDate start;
    final LocalDate end;

    DashboardRange(LocalDate start, LocalDate end) {
        if (start != null && end != null && start.isAfter(end)) {
            throw new IllegalArgumentException("Start date must not be after end date");
        }
        this.start = start;
        this.end = end;
    }

    static DashboardRange forPeriod(Period period, LocalDate today, LocalDate customStart, LocalDate customEnd) {
        if (period == Period.ALL) return new DashboardRange(null, null);
        if (period == Period.CUSTOM) return new DashboardRange(customStart, customEnd);
        LocalDate start;
        switch (period) {
            case WEEK: start = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY)); break;
            case MONTH:
            case LAST_MONTH:
            case YEAR:
                NepDate bs = CalendarDates.nepali(today);
                if (bs == null) throw new IllegalArgumentException("Today's date is outside the supported BS calendar.");
                start = new NepDate(bs.getYear(), period == Period.YEAR ? 1 : bs.getMonth(), 1).getAD();
                if (period == Period.LAST_MONTH) {
                    LocalDate end = start.minusDays(1);
                    NepDate previous = CalendarDates.nepali(end);
                    if (previous == null) throw new IllegalArgumentException("Previous month is outside the supported BS calendar.");
                    return new DashboardRange(new NepDate(previous.getYear(), previous.getMonth(), 1).getAD(), end);
                }
                break;
            case DAYS_15: start = today.minusDays(14); break;
            case DAYS_30: start = today.minusDays(29); break;
            case DAYS_60: start = today.minusDays(59); break;
            case DAYS_90: start = today.minusDays(89); break;
            case DAYS_120: start = today.minusDays(119); break;
            default: throw new IllegalArgumentException("Unknown period");
        }
        return new DashboardRange(start, today);
    }

    boolean contains(LocalDate date) {
        return (start == null || !date.isBefore(start)) && (end == null || !date.isAfter(end));
    }
}

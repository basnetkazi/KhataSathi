package com.example.smsledger;

import java.math.BigInteger;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import io.github.aagitoex.nepdate.NepDate;

final class MonthlyActivity {
    static final class Month {
        final LocalDate start;
        final LocalDate end;
        final String label;
        final LedgerTotals npr = new LedgerTotals();
        final LedgerTotals usd = new LedgerTotals();

        Month(LocalDate start, LocalDate end, String label) {
            this.start = start;
            this.end = end;
            this.label = label;
        }

        LedgerTotals totals(String currency) {
            if ("NPR".equals(currency)) return npr;
            if ("USD".equals(currency)) return usd;
            throw new IllegalArgumentException("Invalid chart currency.");
        }
    }

    final List<Month> months;
    final boolean nepali;
    final boolean calendarFallback;

    private MonthlyActivity(List<Month> months, boolean nepali, boolean calendarFallback) {
        this.months = Collections.unmodifiableList(months);
        this.nepali = nepali;
        this.calendarFallback = calendarFallback;
    }

    static MonthlyActivity forDate(LocalDate today, boolean useNepali) {
        List<Month> months = buildMonths(today, useNepali);
        if (months == null) return new MonthlyActivity(buildMonths(today, false), false, true);
        return new MonthlyActivity(months, useNepali, false);
    }

    private static List<Month> buildMonths(LocalDate today, boolean nepali) {
        List<Month> months = new ArrayList<>();
        LocalDate end = today;
        for (int i = 0; i < 6; i++) {
            LocalDate start;
            String label;
            if (nepali) {
                NepDate bs = CalendarDates.nepali(end);
                if (bs == null) return null;
                start = new NepDate(bs.getYear(), bs.getMonth(), 1).getAD();
                label = String.format(Locale.US, "%04d-%02d", bs.getYear(), bs.getMonth());
            } else {
                start = end.withDayOfMonth(1);
                label = String.format(Locale.US, "%04d-%02d", start.getYear(), start.getMonthValue());
            }
            months.add(new Month(start, end, label));
            end = start.minusDays(1);
        }
        Collections.reverse(months);
        return months;
    }

    void addAll(List<LedgerDatabase.Entry> records, ZoneId zone) {
        for (LedgerDatabase.Entry record : records) {
            if (!"NPR".equals(record.currency) && !"USD".equals(record.currency)) continue;
            LocalDate day = CalendarDates.localDate(record.timestamp, zone);
            for (Month month : months) {
                if (!day.isBefore(month.start) && !day.isAfter(month.end)) {
                    month.totals(record.currency).add(record.countsForTotals, record.directionKnown,
                            record.deposit, record.paisa, record.loanId != null);
                    break;
                }
            }
        }
    }

    BigInteger maximum(String currency) {
        BigInteger maximum = BigInteger.ZERO;
        for (Month month : months) {
            LedgerTotals totals = month.totals(currency);
            maximum = maximum.max(totals.income()).max(totals.expenses());
        }
        return maximum;
    }

    static int barHeight(BigInteger amount, BigInteger maximum, int height) {
        if (amount.signum() <= 0 || maximum.signum() <= 0 || height <= 0) return 0;
        return Math.max(1, amount.multiply(BigInteger.valueOf(height)).divide(maximum).intValue());
    }
}

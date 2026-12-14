package com.example.smsledger;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import io.github.aagitoex.nepdate.Converter;
import io.github.aagitoex.nepdate.NepDate;

final class CalendarDates {
    private static final LocalDate MIN_BS = NepDate.MIN.getAD();
    private static final LocalDate MAX_BS = NepDate.MAX.getAD();

    static boolean supportsNepali(LocalDate date) {
        return !date.isBefore(MIN_BS) && !date.isAfter(MAX_BS);
    }

    static LocalDate localDate(long timestamp, ZoneId zone) {
        return Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate();
    }

    static NepDate nepali(LocalDate date) {
        return supportsNepali(date) ? Converter.fromADToBS(date) : null;
    }

    static String dateLabel(LocalDate date, boolean useNepali) {
        if (!useNepali) return date + " AD";
        NepDate bs = nepali(date);
        return bs == null ? date + " AD (BS unavailable)" : bs + " BS";
    }

    private CalendarDates() {}
}

package com.example.smsledger;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

final class StatementSections {
    static List<Section> group(List<LedgerDatabase.Entry> records, ZoneId zone) {
        List<LedgerDatabase.Entry> sorted = new ArrayList<>(records);
        Collections.sort(sorted, (a, b) -> {
            int byTime = Long.compare(b.timestamp, a.timestamp);
            return byTime != 0 ? byTime : Long.compare(b.id, a.id);
        });
        Map<LocalDate, List<LedgerDatabase.Entry>> days = new TreeMap<>(Collections.reverseOrder());
        for (LedgerDatabase.Entry record : sorted) {
            LocalDate date = CalendarDates.localDate(record.timestamp, zone);
            List<LedgerDatabase.Entry> day = days.get(date);
            if (day == null) {
                day = new ArrayList<>();
                days.put(date, day);
            }
            day.add(record);
        }
        List<Section> sections = new ArrayList<>();
        for (Map.Entry<LocalDate, List<LedgerDatabase.Entry>> day : days.entrySet()) {
            sections.add(new Section(day.getKey(), day.getValue()));
        }
        return sections;
    }

    static final class Section {
        final LocalDate date;
        final List<LedgerDatabase.Entry> records;

        Section(LocalDate date, List<LedgerDatabase.Entry> records) {
            this.date = date;
            this.records = records;
        }
    }

    private StatementSections() {}
}

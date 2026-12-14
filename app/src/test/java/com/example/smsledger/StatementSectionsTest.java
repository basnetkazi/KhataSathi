package com.example.smsledger;

import org.junit.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class StatementSectionsTest {
    private LedgerDatabase.Entry entry(long id, String instant) {
        return new LedgerDatabase.Entry(id, "1234", true, 100, "", "Uncategorized",
                Instant.parse(instant).toEpochMilli(), "", true, false, null, null);
    }

    @Test public void groupsAndSortsDatesAndRecordsNewestFirst() {
        LedgerDatabase.Entry older = entry(1, "2025-04-13T17:59:00Z");
        LedgerDatabase.Entry first = entry(2, "2025-04-13T20:00:00Z");
        LedgerDatabase.Entry later = entry(3, "2025-04-14T00:01:00Z");
        LedgerDatabase.Entry sameTimeHigherId = entry(4, "2025-04-14T00:01:00Z");
        LedgerDatabase.Entry newest = entry(5, "2025-04-15T01:00:00Z");
        List<LedgerDatabase.Entry> input = Arrays.asList(first, older, sameTimeHigherId, newest, later);

        List<StatementSections.Section> sections = StatementSections.group(input, ZoneId.of("Asia/Kathmandu"));
        assertEquals(3, sections.size());
        assertEquals(LocalDate.of(2025, 4, 15), sections.get(0).date);
        assertEquals(Arrays.asList(newest), sections.get(0).records);
        assertEquals(LocalDate.of(2025, 4, 14), sections.get(1).date);
        assertEquals(Arrays.asList(sameTimeHigherId, later, first), sections.get(1).records);
        assertEquals(LocalDate.of(2025, 4, 13), sections.get(2).date);
        assertEquals(Arrays.asList(older), sections.get(2).records);
        assertEquals(first, input.get(0));
    }

    @Test public void groupsByTheSelectedTimeZone() {
        List<LedgerDatabase.Entry> records = Arrays.asList(
                entry(1, "2025-04-13T20:00:00Z"), entry(2, "2025-04-14T00:01:00Z"));
        assertEquals(1, StatementSections.group(records, ZoneId.of("Asia/Kathmandu")).size());
        assertEquals(2, StatementSections.group(records, ZoneId.of("UTC")).size());
        assertTrue(StatementSections.group(Arrays.asList(), ZoneId.of("UTC")).isEmpty());
    }
}

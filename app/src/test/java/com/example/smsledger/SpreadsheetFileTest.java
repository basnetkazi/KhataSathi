package com.example.smsledger;

import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class SpreadsheetFileTest {
    @Test public void csvPreservesQuotedAndFormulaLikeValues() throws Exception {
        List<List<String>> rows = Arrays.asList(Arrays.asList("header", "other"),
                Arrays.asList("=SUM(1,2)", "line 1\n\"line 2\""),
                Arrays.asList("'=literal", " normal"));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        SpreadsheetFile.writeCsv(rows, out);
        assertTrue(out.toString("UTF-8").contains("'=SUM"));
        assertEquals(rows, SpreadsheetFile.readCsv(new ByteArrayInputStream(out.toByteArray())));
    }

    @Test public void csvRejectsMalformedQuotes() throws Exception {
        try {
            SpreadsheetFile.readCsv(new ByteArrayInputStream("a,b\n\"unterminated".getBytes(StandardCharsets.UTF_8)));
            fail("Invalid CSV must be rejected");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("Unterminated"));
        }
    }
}

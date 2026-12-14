package com.example.smsledger;

import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

final class SpreadsheetFile {
    static final int MAX_BYTES = 32 * 1024 * 1024;
    private static final int MAX_ROWS = 100000;
    private static final int MAX_COLUMNS = 64;

    static void writeCsv(List<List<String>> rows, OutputStream output) throws IOException {
        StringBuilder text = new StringBuilder("\ufeff");
        for (int r = 0; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            for (int i = 0; i < row.size(); i++) {
                if (i > 0) text.append(',');
                String value = r == 0 ? row.get(i) : protectCsv(row.get(i));
                text.append('"').append(value.replace("\"", "\"\"")).append('"');
            }
            text.append("\r\n");
        }
        byte[] bytes = text.toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) throw new IOException("Spreadsheet exceeds the 32 MB limit.");
        output.write(bytes);
        output.flush();
    }

    private static String protectCsv(String value) {
        int i = 0;
        while (i < value.length() && Character.isWhitespace(value.charAt(i))) i++;
        if (value.startsWith("'") || (i < value.length() && "=+-@".indexOf(value.charAt(i)) >= 0) ||
                value.startsWith("\t") || value.startsWith("\r") || value.startsWith("\n")) return "'" + value;
        return value;
    }

    private static String unprotectCsv(String value) {
        if (!value.startsWith("'")) return value;
        String candidate = value.substring(1);
        return protectCsv(candidate).equals(value) ? candidate : value;
    }

    static List<List<String>> readCsv(InputStream input) throws IOException {
        String text = new String(LedgerBackup.readLimited(input, MAX_BYTES), StandardCharsets.UTF_8);
        if (text.startsWith("\ufeff")) text = text.substring(1);
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        boolean closedQuote = false;
        boolean started = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        quoted = false;
                        closedQuote = true;
                    }
                } else field.append(c);
            } else if (c == ',' || c == '\r' || c == '\n') {
                row.add(rows.isEmpty() ? field.toString() : unprotectCsv(field.toString()));
                if (row.size() > MAX_COLUMNS) throw new IOException("Too many spreadsheet columns.");
                field.setLength(0);
                closedQuote = false;
                started = false;
                if (c != ',') {
                    if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                    addRow(rows, row);
                    row = new ArrayList<>();
                }
            } else if (c == '"' && !started && !closedQuote) {
                quoted = true;
                started = true;
            } else {
                if (closedQuote || c == '"') throw new IOException("Invalid CSV quoting.");
                field.append(c);
                started = true;
            }
        }
        if (quoted) throw new IOException("Unterminated CSV field.");
        if (started || closedQuote || !row.isEmpty()) {
            row.add(rows.isEmpty() ? field.toString() : unprotectCsv(field.toString()));
            addRow(rows, row);
        }
        return rows;
    }

    static void writeXlsx(List<List<String>> rows, OutputStream output) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            entry(zip, "[Content_Types].xml", "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
                    "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                    "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                    "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                    "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>" +
                    "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" +
                    "</Types>");
            entry(zip, "_rels/.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
                    "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>" +
                    "</Relationships>");
            entry(zip, "xl/workbook.xml", "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
                    "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" " +
                    "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">" +
                    "<sheets><sheet name=\"Transactions\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
            entry(zip, "xl/_rels/workbook.xml.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
                    "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>" +
                    "</Relationships>");
            StringBuilder sheet = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
                    "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");
            for (int r = 0; r < rows.size(); r++) {
                sheet.append("<row r=\"").append(r + 1).append("\">");
                List<String> row = rows.get(r);
                for (int c = 0; c < row.size(); c++) {
                    sheet.append("<c r=\"").append(columnName(c)).append(r + 1)
                            .append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                            .append(xml(row.get(c))).append("</t></is></c>");
                }
                sheet.append("</row>");
                if (sheet.length() > MAX_BYTES) throw new IOException("Spreadsheet exceeds the 32 MB limit.");
            }
            sheet.append("</sheetData></worksheet>");
            if (sheet.toString().getBytes(StandardCharsets.UTF_8).length > MAX_BYTES - 65536) {
                throw new IOException("Spreadsheet exceeds the 32 MB limit.");
            }
            entry(zip, "xl/worksheets/sheet1.xml", sheet.toString());
            zip.finish();
        }
    }

    static List<List<String>> readXlsx(InputStream input) throws IOException {
        Map<String, byte[]> files = new HashMap<>();
        int total = 0;
        int count = 0;
        try (ZipInputStream zip = new ZipInputStream(input)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++count > 1000) throw new IOException("Too many spreadsheet files.");
                byte[] contents = LedgerBackup.readLimited(zip, MAX_BYTES - total);
                total += contents.length;
                if (files.put(entry.getName(), contents) != null) throw new IOException("Duplicate spreadsheet file.");
                zip.closeEntry();
            }
        }
        try {
            String relationship = firstSheetRelationship(required(files, "xl/workbook.xml"));
            String sheet = sheetPath(required(files, "xl/_rels/workbook.xml.rels"), relationship);
            List<String> shared = files.containsKey("xl/sharedStrings.xml")
                    ? sharedStrings(files.get("xl/sharedStrings.xml")) : new ArrayList<>();
            return sheetRows(required(files, sheet), shared);
        } catch (XmlPullParserException | NumberFormatException e) {
            throw new IOException("Invalid Excel spreadsheet.", e);
        }
    }

    private static byte[] required(Map<String, byte[]> files, String name) throws IOException {
        byte[] value = files.get(name);
        if (value == null) throw new IOException("Missing spreadsheet component: " + name);
        return value;
    }

    private static XmlPullParser parser(byte[] bytes) throws XmlPullParserException {
        XmlPullParser parser = Xml.newPullParser();
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false);
        parser.setInput(new ByteArrayInputStream(bytes), "UTF-8");
        return parser;
    }

    private static String firstSheetRelationship(byte[] bytes) throws IOException, XmlPullParserException {
        XmlPullParser p = parser(bytes);
        for (int event = p.next(); event != XmlPullParser.END_DOCUMENT; event = p.next()) {
            if (event == XmlPullParser.DOCDECL) throw new IOException("XML declarations are not supported.");
            if (event == XmlPullParser.START_TAG && p.getName().equals("sheet")) {
                String id = p.getAttributeValue("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id");
                if (id == null) throw new IOException("Missing worksheet relationship.");
                return id;
            }
        }
        throw new IOException("No worksheet found.");
    }

    private static String sheetPath(byte[] bytes, String id) throws IOException, XmlPullParserException {
        XmlPullParser p = parser(bytes);
        for (int event = p.next(); event != XmlPullParser.END_DOCUMENT; event = p.next()) {
            if (event == XmlPullParser.DOCDECL) throw new IOException("XML declarations are not supported.");
            if (event == XmlPullParser.START_TAG && p.getName().equals("Relationship") &&
                    id.equals(p.getAttributeValue(null, "Id"))) {
                String target = p.getAttributeValue(null, "Target");
                String mode = p.getAttributeValue(null, "TargetMode");
                if (target == null || "External".equalsIgnoreCase(mode) || target.contains("..") ||
                        target.contains("\\") || target.contains(":")) throw new IOException("Invalid worksheet path.");
                if (target.startsWith("/")) target = target.substring(1);
                if (!target.startsWith("xl/")) target = "xl/" + target;
                if (!target.startsWith("xl/worksheets/")) throw new IOException("Invalid worksheet path.");
                return target;
            }
        }
        throw new IOException("Worksheet relationship not found.");
    }

    private static List<String> sharedStrings(byte[] bytes) throws IOException, XmlPullParserException {
        List<String> strings = new ArrayList<>();
        XmlPullParser p = parser(bytes);
        StringBuilder value = null;
        for (int event = p.next(); event != XmlPullParser.END_DOCUMENT; event = p.next()) {
            if (event == XmlPullParser.DOCDECL) throw new IOException("XML declarations are not supported.");
            if (event == XmlPullParser.START_TAG && p.getName().equals("si")) value = new StringBuilder();
            else if (event == XmlPullParser.START_TAG && p.getName().equals("t") && value != null) value.append(p.nextText());
            else if (event == XmlPullParser.END_TAG && p.getName().equals("si")) {
                if (value == null || strings.size() >= MAX_ROWS * MAX_COLUMNS) throw new IOException("Invalid shared strings.");
                strings.add(value.toString());
                value = null;
            }
        }
        return strings;
    }

    private static List<List<String>> sheetRows(byte[] bytes, List<String> shared)
            throws IOException, XmlPullParserException {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = null;
        String type = null;
        StringBuilder value = null;
        int column = -1;
        XmlPullParser p = parser(bytes);
        for (int event = p.next(); event != XmlPullParser.END_DOCUMENT; event = p.next()) {
            if (event == XmlPullParser.DOCDECL) throw new IOException("XML declarations are not supported.");
            if (event == XmlPullParser.START_TAG) {
                String name = p.getName();
                if (name.equals("row")) row = new ArrayList<>();
                else if (name.equals("c") && row != null) {
                    String reference = p.getAttributeValue(null, "r");
                    column = reference == null ? row.size() : columnIndex(reference);
                    if (column < row.size() || column >= MAX_COLUMNS) throw new IOException("Invalid cell position.");
                    type = p.getAttributeValue(null, "t");
                    value = new StringBuilder();
                } else if (name.equals("f") && value != null) throw new IOException("Formula cells are not supported.");
                else if ((name.equals("v") || name.equals("t")) && value != null) value.append(p.nextText());
            } else if (event == XmlPullParser.END_TAG) {
                if (p.getName().equals("c") && row != null && value != null) {
                    while (row.size() < column) row.add("");
                    String cell = value.toString();
                    if ("s".equals(type)) {
                        int index = Integer.parseInt(cell);
                        if (index < 0 || index >= shared.size()) throw new IOException("Invalid shared string.");
                        cell = shared.get(index);
                    }
                    row.add(cell);
                    value = null;
                } else if (p.getName().equals("row") && row != null) {
                    addRow(rows, row);
                    row = null;
                }
            }
        }
        return rows;
    }

    private static int columnIndex(String reference) throws IOException {
        int result = 0;
        int i = 0;
        while (i < reference.length() && reference.charAt(i) >= 'A' && reference.charAt(i) <= 'Z') {
            result = result * 26 + reference.charAt(i++) - 'A' + 1;
            if (result > MAX_COLUMNS) throw new IOException("Too many spreadsheet columns.");
        }
        if (i == 0 || i == reference.length()) throw new IOException("Invalid cell reference.");
        return result - 1;
    }

    private static String columnName(int index) {
        StringBuilder result = new StringBuilder();
        for (int value = index + 1; value > 0; value = (value - 1) / 26) {
            result.insert(0, (char) ('A' + (value - 1) % 26));
        }
        return result.toString();
    }

    private static String xml(String value) throws IOException {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < value.length();) {
            int c = value.codePointAt(i);
            if ((c < 32 && c != '\n' && c != '\r' && c != '\t') ||
                    (c >= 0xd800 && c <= 0xdfff) || c == 0xfffe || c == 0xffff) {
                throw new IOException("Transaction contains characters unsupported by Excel.");
            }
            if (c == '&') result.append("&amp;");
            else if (c == '<') result.append("&lt;");
            else if (c == '>') result.append("&gt;");
            else result.appendCodePoint(c);
            i += Character.charCount(c);
        }
        return result.toString();
    }

    private static void entry(ZipOutputStream zip, String path, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static void addRow(List<List<String>> rows, List<String> row) throws IOException {
        if (rows.size() >= MAX_ROWS || row.size() > MAX_COLUMNS) throw new IOException("Spreadsheet is too large.");
        rows.add(row);
    }

    private SpreadsheetFile() {}
}

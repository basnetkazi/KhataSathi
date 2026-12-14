package com.example.smsledger;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

final class LedgerSpreadsheet {
    private static final List<String> OLD_HEADER = Arrays.asList("reference", "timestamp_utc", "account_name",
            "account_type", "account_identifier", "source_account", "direction", "amount_npr", "category",
            "remark", "included", "loan_person", "loan_type", "sms_body");
    private static final List<String> CURRENCY_HEADER = Arrays.asList("reference", "timestamp_utc", "account_name",
            "account_type", "account_identifier", "source_account", "direction", "amount", "category",
            "remark", "included", "loan_person", "loan_type", "sms_body", "currency");
    private static final List<String> SENDER_HEADER = Arrays.asList("reference", "timestamp_utc", "account_name",
            "account_type", "account_identifier", "source_account", "direction", "amount", "category",
            "remark", "included", "loan_person", "loan_type", "sms_body", "currency", "sms_sender");
    private static final List<String> HEADER = Arrays.asList("reference", "timestamp_utc", "account_name",
            "account_type", "account_identifier", "source_account", "direction", "amount", "category",
            "remark", "included", "loan_person", "loan_type", "sms_body", "currency", "sms_sender",
            "user_remark", "loan_color");

    static final class Result {
        final int imported;
        final int duplicates;
        Result(int imported, int duplicates) {
            this.imported = imported;
            this.duplicates = duplicates;
        }
    }

    static void exportFile(LedgerDatabase ledger, OutputStream output, boolean excel) throws IOException {
        List<List<String>> rows = new ArrayList<>();
        rows.add(HEADER);
        SQLiteDatabase db = ledger.getReadableDatabase();
        try (Cursor cursor = db.rawQuery("SELECT t.fingerprint, t.received_at, " +
                "COALESCE(a.name, t.account), COALESCE(a.kind, ''), COALESCE(a.sms_identifier, ''), " +
                "t.account, t.deposit, t.direction_known, t.paisa, t.category, t.remark, t.included, " +
                "COALESCE(l.name, ''), l.lent, t.body, t.currency, t.sms_sender, t.user_remark, l.color FROM transactions t " +
                "LEFT JOIN accounts a ON a.id = t.account_id LEFT JOIN loan_accounts l ON l.id = t.loan_id " +
                "ORDER BY t.received_at DESC, t.id DESC", null)) {
            while (cursor.moveToNext()) {
                long paisa = cursor.getLong(8);
                rows.add(Arrays.asList(cursor.getString(0), Instant.ofEpochMilli(cursor.getLong(1)).toString(),
                        cursor.getString(2), cursor.getString(3), cursor.getString(4), cursor.getString(5),
                        cursor.getInt(7) == 0 ? "unknown" : cursor.getInt(6) == 1 ? "deposit" : "withdrawal",
                        paisa == 0 ? "" : String.format(Locale.US, "%d.%02d", paisa / 100, paisa % 100),
                        cursor.getString(9), cursor.getString(10), cursor.getInt(11) == 1 ? "true" : "false",
                        cursor.getString(12), cursor.isNull(13) ? "" : cursor.getInt(13) == 1 ? "lent" : "borrowed",
                        cursor.getString(14), cursor.getString(15), cursor.getString(16), cursor.getString(17),
                        cursor.isNull(18) ? "" : CategoryColors.NAMES[CategoryColors.indexOf(cursor.getInt(18))]));
            }
        }
        if (excel) SpreadsheetFile.writeXlsx(rows, output);
        else SpreadsheetFile.writeCsv(rows, output);
    }

    static Result importFile(LedgerDatabase ledger, InputStream input, boolean excel) throws IOException {
        List<List<String>> rows = excel ? SpreadsheetFile.readXlsx(input) : SpreadsheetFile.readCsv(input);
        if (rows.isEmpty() || (!rows.get(0).equals(HEADER) && !rows.get(0).equals(SENDER_HEADER) && !rows.get(0).equals(CURRENCY_HEADER) &&
                !rows.get(0).equals(OLD_HEADER))) {
            throw new IOException("Incorrect spreadsheet columns. Start with an exported template.");
        }
        boolean legacy = rows.get(0).equals(OLD_HEADER);
        boolean hasExtras = rows.get(0).equals(HEADER);
        boolean hasSender = hasExtras || rows.get(0).equals(SENDER_HEADER);
        int columnCount = rows.get(0).size();
        int imported = 0;
        int duplicates = 0;
        SQLiteDatabase db = ledger.getWritableDatabase();
        db.beginTransaction();
        try {
            for (int i = 1; i < rows.size(); i++) {
                List<String> row = rows.get(i);
                boolean blank = true;
                for (String value : row) if (!value.isEmpty()) blank = false;
                if (blank) continue;
                if (row.size() != columnCount) {
                    throw rowError(i, "Incorrect number of columns.");
                }
                String reference = row.get(0).trim();
                if (reference.isEmpty() || reference.length() > 256) throw rowError(i, "Reference is required (maximum 256 characters).");
                try (Cursor cursor = db.query("transactions", new String[]{"id"}, "fingerprint = ?",
                        new String[]{reference}, null, null, null)) {
                    if (cursor.moveToFirst()) {
                        duplicates++;
                        continue;
                    }
                }
                long timestamp;
                try {
                    timestamp = Instant.parse(row.get(1)).toEpochMilli();
                } catch (DateTimeParseException | ArithmeticException e) {
                    throw rowError(i, "Timestamp must be an ISO 8601 UTC timestamp.");
                }
                Long accountId = resolveAccount(db, row, i);
                String source = row.get(5);
                if (source.trim().isEmpty()) throw rowError(i, "Source account is required.");
                String direction = row.get(6).trim().toLowerCase(Locale.ROOT);
                boolean known = !direction.equals("unknown");
                if (!direction.equals("deposit") && !direction.equals("withdrawal") && known) {
                    throw rowError(i, "Direction must be deposit, withdrawal or unknown.");
                }
                long paisa = 0;
                String amount = row.get(7).trim();
                if (!amount.isEmpty() && !amount.matches("0+(\\.0{1,2})?")) {
                    try {
                        paisa = TransactionParser.parseAmount(amount);
                    } catch (IllegalArgumentException e) {
                        throw rowError(i, e.getMessage());
                    }
                }
                String category = row.get(8).trim();
                if (category.isEmpty()) throw rowError(i, "Category is required.");
                String includedText = row.get(10).trim().toLowerCase(Locale.ROOT);
                boolean included = includedText.equals("true") || includedText.equals("1");
                if (!included && !includedText.equals("false") && !includedText.equals("0")) {
                    throw rowError(i, "Included must be true or false.");
                }
                String currency = legacy ? "NPR" : row.get(14).trim().toUpperCase(Locale.ROOT);
                if (!currency.equals("NPR") && !currency.equals("USD") && !currency.equals("UNKNOWN")) {
                    throw rowError(i, "Currency must be NPR, USD or UNKNOWN.");
                }
                Long loanId = resolveLoan(db, row, i);
                if (loanId != null && !"NPR".equals(currency)) {
                    throw rowError(i, "Loan links are limited to NPR transactions.");
                }
                ContentValues values = new ContentValues();
                values.put("fingerprint", reference);
                values.put("received_at", timestamp);
                values.put("account", source);
                if (accountId != null) values.put("account_id", accountId);
                values.put("deposit", direction.equals("deposit") ? 1 : 0);
                values.put("direction_known", known ? 1 : 0);
                values.put("paisa", paisa);
                values.put("currency", currency);
                values.put("category", category);
                values.put("remark", row.get(9));
                values.put("included", included ? 1 : 0);
                if (loanId != null) values.put("loan_id", loanId);
                values.put("body", row.get(13));
                values.put("sms_sender", hasSender ? row.get(15).trim() : "");
                if (hasExtras) {
                    values.put("user_remark", row.get(16));
                    String colorName = row.get(17).trim();
                    if (!colorName.isEmpty() && !colorName.equalsIgnoreCase("None")) {
                        Integer color = null;
                        for (int c = 1; c < CategoryColors.NAMES.length; c++) {
                            if (CategoryColors.NAMES[c].equalsIgnoreCase(colorName)) color = CategoryColors.VALUES[c];
                        }
                        if (color == null) throw rowError(i, "Invalid loan color.");
                        if (loanId == null) throw rowError(i, "A loan color requires a linked loan account.");
                        try (Cursor loan = db.query("loan_accounts", new String[]{"color"}, "id = ?",
                                new String[]{Long.toString(loanId)}, null, null, null)) {
                            if (!loan.moveToFirst() || loan.isNull(0) || loan.getInt(0) != color) {
                                throw rowError(i, "Set the matching color on the loan account before importing, " +
                                        "or clear the loan_color cell.");
                            }
                        }
                    }
                }
                db.insertOrThrow("transactions", null, values);
                if (known && !category.equalsIgnoreCase("Uncategorized")) {
                    values.clear();
                    values.put("name", category);
                    values.put("deposit", direction.equals("deposit") ? 1 : 0);
                    db.insertWithOnConflict("categories", null, values, SQLiteDatabase.CONFLICT_IGNORE);
                }
                imported++;
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return new Result(imported, duplicates);
    }

    private static Long resolveAccount(SQLiteDatabase db, List<String> row, int index) throws IOException {
        String name = row.get(2).trim();
        String type = row.get(3).trim();
        String identifier = row.get(4).trim();
        if (type.isEmpty()) {
            if (!identifier.isEmpty()) throw rowError(index, "Unassigned accounts cannot have an identifier.");
            return null;
        }
        if (name.isEmpty() || (!type.equals("bank") && !type.equals("wallet") && !type.equals("other"))) {
            throw rowError(index, "Invalid account name or type.");
        }
        String selection = "name = ? COLLATE NOCASE AND kind = ? AND " +
                (identifier.isEmpty() ? "sms_identifier IS NULL" : "sms_identifier = ? COLLATE NOCASE");
        String[] args = identifier.isEmpty() ? new String[]{name, type} : new String[]{name, type, identifier};
        try (Cursor cursor = db.query("accounts", new String[]{"id"}, selection, args, null, null, null)) {
            if (!cursor.moveToFirst()) throw rowError(index, "Matching account profile not found.");
            long id = cursor.getLong(0);
            if (cursor.moveToNext()) throw rowError(index, "Account profile is ambiguous.");
            return id;
        }
    }

    private static Long resolveLoan(SQLiteDatabase db, List<String> row, int index) throws IOException {
        String person = row.get(11).trim();
        String type = row.get(12).trim();
        if (person.isEmpty() && type.isEmpty()) return null;
        if (person.isEmpty() || (!type.equals("lent") && !type.equals("borrowed"))) {
            throw rowError(index, "Invalid loan person or type.");
        }
        try (Cursor cursor = db.query("loan_accounts", new String[]{"id", "settled"},
                "name = ? COLLATE NOCASE AND lent = ?", new String[]{person, type.equals("lent") ? "1" : "0"},
                null, null, null)) {
            if (!cursor.moveToFirst()) throw rowError(index, "Matching loan profile not found.");
            long id = cursor.getLong(0);
            boolean settled = cursor.getInt(1) == 1;
            if (cursor.moveToNext()) throw rowError(index, "Loan profile is ambiguous.");
            if (settled) throw rowError(index, "Reopen the settled loan before importing.");
            return id;
        }
    }

    private static IOException rowError(int index, String message) {
        return new IOException("Row " + (index + 1) + ": " + message);
    }

    private LedgerSpreadsheet() {}
}

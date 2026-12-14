package com.example.smsledger;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

final class LedgerBackup {
    private static final int MAX_BYTES = 32 * 1024 * 1024;
    private static final String[][] COLUMNS = {
            {"id", "name", "kind", "sms_identifier", "import_enabled"},
            {"id", "name", "lent", "settled", "color"},
            {"name", "deposit", "color"},
            {"key", "value"},
            {"id", "fingerprint", "account", "deposit", "paisa", "remark", "category",
                    "received_at", "body", "direction_known", "included", "loan_id", "account_id", "currency", "sms_sender",
                    "user_remark", "loan_color"},
            {"account_id", "identifier"},
            {"deposit", "currency", "minimum", "maximum", "category"},
            {"id", "loan_id", "increase", "paisa", "currency", "remark", "created_at"}
    };
    private static final String[] TABLES = {
            "accounts", "loan_accounts", "categories", "app_settings", "transactions", "account_identifiers",
            "category_rules", "loan_adjustments"
    };

    static void write(LedgerDatabase ledger, OutputStream output) throws IOException, JSONException {
        SQLiteDatabase db = ledger.getReadableDatabase();
        JSONObject backup = new JSONObject();
        backup.put("format", "sms-ledger-backup");
        backup.put("version", 12);
        db.beginTransaction();
        try {
            for (int i = 0; i < TABLES.length; i++) {
                JSONArray rows = new JSONArray();
                try (Cursor cursor = db.query(TABLES[i], COLUMNS[i], null, null, null, null, null)) {
                    while (cursor.moveToNext()) {
                        JSONObject row = new JSONObject();
                        for (int col = 0; col < COLUMNS[i].length; col++) {
                            switch (cursor.getType(col)) {
                                case Cursor.FIELD_TYPE_NULL: row.put(COLUMNS[i][col], JSONObject.NULL); break;
                                case Cursor.FIELD_TYPE_INTEGER: row.put(COLUMNS[i][col], cursor.getLong(col)); break;
                                case Cursor.FIELD_TYPE_STRING: row.put(COLUMNS[i][col], cursor.getString(col)); break;
                                default: throw new IOException("Unexpected database value.");
                            }
                        }
                        rows.put(row);
                    }
                }
                backup.put(TABLES[i], rows);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        byte[] bytes = backup.toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) throw new IOException("Backup exceeds the 32 MB limit.");
        output.write(bytes);
        output.flush();
    }

    static void restore(LedgerDatabase ledger, InputStream input) throws IOException, JSONException {
        byte[] bytes = readLimited(input, MAX_BYTES);
        JSONTokener tokener = new JSONTokener(new String(bytes, StandardCharsets.UTF_8));
        Object parsed = tokener.nextValue();
        if (!(parsed instanceof JSONObject) || tokener.nextClean() != 0) {
            throw new IOException("Invalid backup file.");
        }
        JSONObject backup = (JSONObject) parsed;
        int version = backup.optInt("version", -1);
        if (!"sms-ledger-backup".equals(backup.optString("format")) || (version < 1 || version > 12)) {
            throw new IOException("Unsupported backup format or version.");
        }
        JSONArray[] tables = new JSONArray[TABLES.length];
        for (int i = 0; i < TABLES.length; i++) {
            tables[i] = (version < 5 && i == 5) || (version < 6 && i == 6) || (version < 8 && i == 7)
                    ? new JSONArray() : backup.getJSONArray(TABLES[i]);
            if (version < 9 && i == 3) {
                for (int j = tables[i].length() - 1; j >= 0; j--) {
                    if ("dashboard_show_usd".equals(tables[i].getJSONObject(j).optString("key"))) {
                        tables[i].remove(j);
                    }
                }
                tables[i].put(new JSONObject().put("key", "dashboard_show_usd").put("value", "1"));
            }
            if (version < 10 && i == 3) {
                for (int j = tables[i].length() - 1; j >= 0; j--) {
                    if ("transaction_handling".equals(tables[i].getJSONObject(j).optString("key"))) {
                        tables[i].remove(j);
                    }
                }
                tables[i].put(new JSONObject().put("key", "transaction_handling").put("value", "RECORDS_ONLY"));
            }
            for (int j = 0; j < tables[i].length(); j++) {
                JSONObject row = tables[i].getJSONObject(j);
                if (version < 12 && i == 1) row.put("color", JSONObject.NULL);
                if (version < 7 && i == 2) row.put("color", JSONObject.NULL);
                if (version == 1 && i == 4) row.put("currency", "NPR");
                if (version < 4 && i == 4) row.put("sms_sender", "");
                if (version < 11 && i == 4) {
                    row.put("user_remark", "");
                    row.put("loan_color", JSONObject.NULL);
                }
                validate(i, row);
            }
        }
        java.util.Set<String> settingKeys = new java.util.HashSet<>();
        for (int i = 0; i < tables[3].length(); i++) {
            settingKeys.add(tables[3].getJSONObject(i).getString("key"));
        }
        if (tables[3].length() != 3 || settingKeys.size() != 3) {
            throw new IOException("Backup must contain all app preferences.");
        }
        SQLiteDatabase db = ledger.getWritableDatabase();
        db.beginTransaction();
        try {
            for (int i = TABLES.length - 1; i >= 0; i--) db.delete(TABLES[i], null, null);
            for (int i = 0; i < TABLES.length; i++) {
                for (int j = 0; j < tables[i].length(); j++) {
                    JSONObject row = tables[i].getJSONObject(j);
                    ContentValues values = new ContentValues();
                    for (String column : COLUMNS[i]) {
                        Object value = row.get(column);
                        if (value == JSONObject.NULL) values.putNull(column);
                        else if (value instanceof String) values.put(column, (String) value);
                        else values.put(column, ((Number) value).longValue());
                    }
                    db.insertOrThrow(TABLES[i], null, values);
                }
            }
            if (version < 5) LedgerDatabase.backfillAccountIdentifiers(db);
            if (version == 11) LedgerDatabase.migrateLoanColors(db);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private static void validate(int table, JSONObject row) throws JSONException, IOException {
        String[] integerColumns = table == 0 ? new String[]{"id", "import_enabled"}
                : table == 1 ? new String[]{"id", "lent", "settled", "color"}
                : table == 2 ? new String[]{"deposit", "color"} : table == 3 ? new String[]{}
                : table == 5 ? new String[]{"account_id"}
                : table == 6 ? new String[]{"deposit", "minimum", "maximum"}
                : table == 7 ? new String[]{"id", "loan_id", "increase", "paisa", "created_at"}
                : new String[]{"id", "deposit", "paisa", "received_at", "direction_known", "included",
                        "loan_id", "account_id", "loan_color"};
        for (String column : COLUMNS[table]) {
            Object value = row.get(column);
            boolean nullable = (table == 0 && column.equals("sms_identifier")) ||
                    (table == 1 && column.equals("color")) ||
                    (table == 2 && column.equals("color")) ||
                    (table == 4 && (column.equals("loan_id") || column.equals("account_id") || column.equals("loan_color")));
            if (value == JSONObject.NULL) {
                if (!nullable) throw new IOException("Missing " + column + ".");
                continue;
            }
            boolean integer = false;
            for (String name : integerColumns) if (name.equals(column)) integer = true;
            if (integer ? !(value instanceof Integer || value instanceof Long) : !(value instanceof String)) {
                throw new IOException("Invalid " + column + ".");
            }
        }
        if (table == 0) {
            positive(row, "id");
            nonempty(row, "name");
            String kind = row.getString("kind");
            if (!kind.equals("bank") && !kind.equals("wallet") && !kind.equals("other")) {
                throw new IOException("Invalid account type.");
            }
            flag(row, "import_enabled");
            if (!row.isNull("sms_identifier") &&
                    !AccountImportPolicy.validIdentifier(row.getString("sms_identifier"))) {
                throw new IOException("Invalid SMS identifier.");
            }
            if (row.getInt("import_enabled") == 0 && row.isNull("sms_identifier")) {
                throw new IOException("Disabled account has no SMS identifier.");
            }
        } else if (table == 1) {
            positive(row, "id");
            nonempty(row, "name");
            flag(row, "lent");
            flag(row, "settled");
            if (!row.isNull("color")) {
                long color = row.getLong("color");
                if (color != (int) color || !CategoryColors.valid((int) color)) {
                    throw new IOException("Invalid loan account color.");
                }
            }
        } else if (table == 2) {
            nonempty(row, "name");
            if ("Uncategorized".equalsIgnoreCase(row.getString("name").trim())) {
                throw new IOException("Invalid category.");
            }
            flag(row, "deposit");
            if (!row.isNull("color")) {
                long color = row.getLong("color");
                if (color != (int) color || !CategoryColors.valid((int) color)) {
                    throw new IOException("Invalid category color.");
                }
            }
        } else if (table == 3) {
            String key = row.getString("key");
            String value = row.getString("value");
            if (!(key.equals("date_preference") && (value.equals("BS") || value.equals("AD"))) &&
                    !(key.equals("dashboard_show_usd") && (value.equals("0") || value.equals("1"))) &&
                    !(key.equals("transaction_handling") &&
                            (value.equals("RECORDS_ONLY") || value.equals("HIDDEN") || value.equals("COUNT")))) {
                throw new IOException("Invalid preference.");
            }
        } else if (table == 5) {
            positive(row, "account_id");
            if (!AccountImportPolicy.validIdentifier(row.getString("identifier"))) {
                throw new IOException("Invalid SMS identifier.");
            }
        } else if (table == 6) {
            flag(row, "deposit");
            try {
                new CategoryRule(row.getInt("deposit") == 1, row.getString("currency"),
                        row.getLong("minimum"), row.getLong("maximum"), row.getString("category"));
            } catch (IllegalArgumentException e) {
                throw new IOException("Invalid category rule.", e);
            }
        } else if (table == 7) {
            positive(row, "id");
            positive(row, "loan_id");
            positive(row, "paisa");
            flag(row, "increase");
            if (!row.getString("currency").equals("NPR") && !row.getString("currency").equals("USD")) {
                throw new IOException("Invalid adjustment currency.");
            }
        } else {
            positive(row, "id");
            nonempty(row, "fingerprint");
            nonempty(row, "account");
            nonempty(row, "category");
            flag(row, "deposit");
            flag(row, "direction_known");
            flag(row, "included");
            String currency = row.getString("currency");
            if (!currency.equals("NPR") && !currency.equals("USD") && !currency.equals("UNKNOWN")) {
                throw new IOException("Invalid currency.");
            }
            if (row.getLong("paisa") < 0) {
                throw new IOException("Invalid transaction amount.");
            }
            if (!row.isNull("loan_id")) positive(row, "loan_id");
            if (!row.isNull("account_id")) positive(row, "account_id");
            if (!row.isNull("loan_color")) {
                long color = row.getLong("loan_color");
                if (color != (int) color || !CategoryColors.valid((int) color)) {
                    throw new IOException("Invalid loan color.");
                }
            }
        }
    }

    private static void nonempty(JSONObject row, String name) throws JSONException, IOException {
        if (row.getString(name).trim().isEmpty()) throw new IOException("Empty " + name + ".");
    }

    private static void positive(JSONObject row, String name) throws JSONException, IOException {
        if (row.getLong(name) <= 0) throw new IOException("Invalid " + name + ".");
    }

    private static void flag(JSONObject row, String name) throws JSONException, IOException {
        long value = row.getLong(name);
        if (value != 0 && value != 1) throw new IOException("Invalid " + name + ".");
    }

    static byte[] readLimited(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = input.read(buffer)) != -1) {
            if (bytes.size() > limit - read) throw new IOException("File is too large.");
            bytes.write(buffer, 0, read);
        }
        return bytes.toByteArray();
    }

    private LedgerBackup() {}
}

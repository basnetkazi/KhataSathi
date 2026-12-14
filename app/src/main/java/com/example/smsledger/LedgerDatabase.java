package com.example.smsledger;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.time.ZoneId;

final class LedgerDatabase extends SQLiteOpenHelper {
    LedgerDatabase(Context context) {
        this(context, "ledger.db");
    }

    LedgerDatabase(Context context, String databaseName) {
        super(context, databaseName, null, 17);
    }

    @Override public void onConfigure(SQLiteDatabase db) {
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        createLoanTable(db);
        createLoanAdjustmentsTable(db);
        createAccountTable(db);
        createAccountIdentifiers(db);
        createSettingsTables(db);
        createCategoryRulesTable(db);
        db.execSQL("CREATE TABLE transactions (id INTEGER PRIMARY KEY, fingerprint TEXT NOT NULL UNIQUE, " +
                "account TEXT NOT NULL, deposit INTEGER NOT NULL, paisa INTEGER NOT NULL, " +
                "remark TEXT NOT NULL, category TEXT NOT NULL DEFAULT 'Uncategorized', received_at INTEGER NOT NULL, " +
                "body TEXT NOT NULL DEFAULT '', direction_known INTEGER NOT NULL DEFAULT 1, " +
                "included INTEGER NOT NULL DEFAULT 0, loan_id INTEGER REFERENCES loan_accounts(id), " +
                "account_id INTEGER REFERENCES accounts(id), " +
                "currency TEXT NOT NULL DEFAULT 'NPR' CHECK(currency IN ('NPR','USD','UNKNOWN')), " +
                "sms_sender TEXT NOT NULL DEFAULT '', user_remark TEXT NOT NULL DEFAULT '', loan_color INTEGER)");
        createTimestampIndex(db);
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE transactions ADD COLUMN body TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE transactions ADD COLUMN direction_known INTEGER NOT NULL DEFAULT 1");
            db.execSQL("ALTER TABLE transactions ADD COLUMN included INTEGER NOT NULL DEFAULT 0");
        }
        if (oldVersion < 3) {
            createLoanTable(db);
            db.execSQL("ALTER TABLE transactions ADD COLUMN loan_id INTEGER REFERENCES loan_accounts(id)");
        }
        if (oldVersion < 4) {
            createAccountTable(db);
            db.execSQL("ALTER TABLE transactions ADD COLUMN account_id INTEGER REFERENCES accounts(id)");
            db.execSQL("INSERT INTO accounts (name, kind, sms_identifier) " +
                    "SELECT MIN(TRIM(account)), 'bank', " +
                    "CASE WHEN TRIM(account) NOT GLOB '*[^A-Za-z0-9*#-]*' THEN MIN(TRIM(account)) ELSE NULL END " +
                    "FROM transactions WHERE TRIM(account) <> '' AND TRIM(account) <> 'Unknown' COLLATE NOCASE " +
                    "GROUP BY TRIM(account) COLLATE NOCASE");
            db.execSQL("UPDATE transactions SET account_id = (SELECT id FROM accounts " +
                    "WHERE accounts.name = TRIM(transactions.account) COLLATE NOCASE LIMIT 1) " +
                    "WHERE TRIM(account) <> 'Unknown' COLLATE NOCASE");
        }
        if (oldVersion < 5) {
            createSettingsTables(db);
            db.execSQL("INSERT OR IGNORE INTO categories (name, deposit) " +
                    "SELECT category, deposit FROM transactions WHERE direction_known = 1 " +
                    "AND TRIM(category) <> '' AND category <> 'Uncategorized' COLLATE NOCASE");
        }
        if (oldVersion < 6) {
            db.execSQL("ALTER TABLE transactions ADD COLUMN currency TEXT NOT NULL DEFAULT 'NPR' " +
                    "CHECK(currency IN ('NPR','USD','UNKNOWN'))");
        }
        if (oldVersion < 7) createTimestampIndex(db);
        if (oldVersion < 8) db.execSQL("ALTER TABLE transactions ADD COLUMN sms_sender TEXT NOT NULL DEFAULT ''");
        if (oldVersion < 9) {
            createAccountIdentifiers(db);
            backfillAccountIdentifiers(db);
        }
        if (oldVersion == 9) {
            promoteMissingPrimaryIdentifiers(db);
            createPrimaryGuardTriggers(db);
        }
        if (oldVersion < 11) createCategoryRulesTable(db);
        if (oldVersion >= 5 && oldVersion < 12) db.execSQL("ALTER TABLE categories ADD COLUMN color INTEGER");
        if (oldVersion < 13) createLoanAdjustmentsTable(db);
        if (oldVersion < 14) db.execSQL(
                "INSERT OR IGNORE INTO app_settings VALUES ('dashboard_show_usd', '1')");
        if (oldVersion < 15) db.execSQL(
                "INSERT OR IGNORE INTO app_settings VALUES ('transaction_handling', 'RECORDS_ONLY')");
        if (oldVersion < 16) {
            db.execSQL("ALTER TABLE transactions ADD COLUMN user_remark TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE transactions ADD COLUMN loan_color INTEGER");
        }
        if (oldVersion < 17) {
            if (oldVersion >= 3) db.execSQL("ALTER TABLE loan_accounts ADD COLUMN color INTEGER");
            migrateLoanColors(db);
        }
    }

    static void migrateLoanColors(SQLiteDatabase db) {
        db.execSQL("UPDATE loan_accounts SET color = (SELECT t.loan_color FROM transactions t " +
                "WHERE t.loan_id = loan_accounts.id AND t.loan_color IS NOT NULL " +
                "ORDER BY t.received_at DESC, t.id DESC LIMIT 1)");
    }

    private void createTimestampIndex(SQLiteDatabase db) {
        db.execSQL("CREATE INDEX IF NOT EXISTS transactions_received_at ON transactions(received_at DESC, id DESC)");
    }

    private void createLoanTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE loan_accounts (id INTEGER PRIMARY KEY, name TEXT NOT NULL, " +
                "lent INTEGER NOT NULL, settled INTEGER NOT NULL DEFAULT 0, color INTEGER)");
    }

    private void createLoanAdjustmentsTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE loan_adjustments (id INTEGER PRIMARY KEY, " +
                "loan_id INTEGER NOT NULL REFERENCES loan_accounts(id) ON DELETE CASCADE, " +
                "increase INTEGER NOT NULL CHECK(increase IN (0,1)), " +
                "paisa INTEGER NOT NULL CHECK(paisa > 0), " +
                "currency TEXT NOT NULL CHECK(currency IN ('NPR','USD')), " +
                "remark TEXT NOT NULL, created_at INTEGER NOT NULL)");
    }

    private void createAccountTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE accounts (id INTEGER PRIMARY KEY, name TEXT NOT NULL, " +
                "kind TEXT NOT NULL, sms_identifier TEXT COLLATE NOCASE UNIQUE, " +
                "import_enabled INTEGER NOT NULL DEFAULT 1)");
    }

    private void createAccountIdentifiers(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE account_identifiers (account_id INTEGER NOT NULL REFERENCES accounts(id) " +
                "ON DELETE CASCADE, identifier TEXT NOT NULL COLLATE NOCASE UNIQUE)");
        db.execSQL("CREATE TRIGGER identifier_not_primary BEFORE INSERT ON account_identifiers " +
                "WHEN EXISTS (SELECT 1 FROM accounts WHERE sms_identifier = NEW.identifier COLLATE NOCASE) " +
                "BEGIN SELECT RAISE(ABORT, 'Identifier already in use'); END");
        db.execSQL("CREATE TRIGGER primary_not_identifier_insert BEFORE INSERT ON accounts " +
                "WHEN NEW.sms_identifier IS NOT NULL AND EXISTS (SELECT 1 FROM account_identifiers " +
                "WHERE identifier = NEW.sms_identifier COLLATE NOCASE) " +
                "BEGIN SELECT RAISE(ABORT, 'Identifier already in use'); END");
        db.execSQL("CREATE TRIGGER primary_not_identifier_update BEFORE UPDATE OF sms_identifier ON accounts " +
                "WHEN NEW.sms_identifier IS NOT NULL AND EXISTS (SELECT 1 FROM account_identifiers " +
                "WHERE identifier = NEW.sms_identifier COLLATE NOCASE) " +
                "BEGIN SELECT RAISE(ABORT, 'Identifier already in use'); END");
        createPrimaryGuardTriggers(db);
    }

    private void createPrimaryGuardTriggers(SQLiteDatabase db) {
        db.execSQL("CREATE TRIGGER identifier_requires_primary BEFORE INSERT ON account_identifiers " +
                "WHEN NOT EXISTS (SELECT 1 FROM accounts WHERE id = NEW.account_id AND sms_identifier IS NOT NULL) " +
                "BEGIN SELECT RAISE(ABORT, 'Account needs a primary identifier'); END");
        db.execSQL("CREATE TRIGGER primary_required_for_identifiers BEFORE UPDATE OF sms_identifier ON accounts " +
                "WHEN NEW.sms_identifier IS NULL AND EXISTS (SELECT 1 FROM account_identifiers " +
                "WHERE account_id = NEW.id) BEGIN SELECT RAISE(ABORT, 'Account needs a primary identifier'); END");
    }

    private void promoteMissingPrimaryIdentifiers(SQLiteDatabase db) {
        List<Long> ids = new ArrayList<>();
        List<String> identifiers = new ArrayList<>();
        try (Cursor cursor = db.rawQuery("SELECT a.id, MIN(i.identifier) FROM accounts a " +
                "JOIN account_identifiers i ON i.account_id = a.id WHERE a.sms_identifier IS NULL GROUP BY a.id", null)) {
            while (cursor.moveToNext()) {
                ids.add(cursor.getLong(0));
                identifiers.add(cursor.getString(1));
            }
        }
        for (int i = 0; i < ids.size(); i++) {
            db.delete("account_identifiers", "account_id = ? AND identifier = ? COLLATE NOCASE",
                    new String[]{Long.toString(ids.get(i)), identifiers.get(i)});
            ContentValues values = new ContentValues();
            values.put("sms_identifier", identifiers.get(i));
            if (db.update("accounts", values, "id = ?", new String[]{Long.toString(ids.get(i))}) != 1) {
                throw new IllegalStateException("Could not restore a primary identifier.");
            }
        }
    }

    static void backfillAccountIdentifiers(SQLiteDatabase db) {
        java.util.Map<String, Long> owners = new java.util.LinkedHashMap<>();
        java.util.Map<String, String> values = new java.util.LinkedHashMap<>();
        try (Cursor cursor = db.rawQuery("SELECT t.account_id, t.account, a.sms_identifier FROM transactions t " +
                "JOIN accounts a ON a.id = t.account_id WHERE a.sms_identifier IS NOT NULL", null)) {
            while (cursor.moveToNext()) {
                long accountId = cursor.getLong(0);
                String identifier = cursor.getString(1);
                if (!AccountImportPolicy.maskedIdentifiersMatch(identifier, cursor.getString(2)) ||
                        identifier.equalsIgnoreCase(cursor.getString(2))) continue;
                String key = identifier.toLowerCase(java.util.Locale.ROOT);
                Long previous = owners.get(key);
                if (previous == null) {
                    owners.put(key, accountId);
                    values.put(key, identifier);
                } else if (previous != accountId) {
                    owners.put(key, -1L);
                }
            }
        }
        for (String key : owners.keySet()) {
            long accountId = owners.get(key);
            if (accountId < 0 || identifierOwner(db, values.get(key)) != null) continue;
            addAccountIdentifier(db, accountId, values.get(key));
        }
    }

    private static Long identifierOwner(SQLiteDatabase db, String identifier) {
        try (Cursor cursor = db.rawQuery("SELECT id FROM accounts WHERE sms_identifier = ? COLLATE NOCASE " +
                "UNION ALL SELECT account_id FROM account_identifiers WHERE identifier = ? COLLATE NOCASE",
                new String[]{identifier, identifier})) {
            return cursor.moveToFirst() ? cursor.getLong(0) : null;
        }
    }

    private static void addAccountIdentifier(SQLiteDatabase db, long accountId, String identifier) {
        ContentValues values = new ContentValues();
        values.put("account_id", accountId);
        values.put("identifier", identifier);
        db.insertOrThrow("account_identifiers", null, values);
    }
    private void createSettingsTables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE categories (name TEXT NOT NULL COLLATE NOCASE, deposit INTEGER NOT NULL, color INTEGER, " +
                "UNIQUE(name, deposit))");
        db.execSQL("CREATE TABLE app_settings (key TEXT PRIMARY KEY, value TEXT NOT NULL)");
        insertDefaultSettings(db);
    }

    private void createCategoryRulesTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE category_rules (deposit INTEGER PRIMARY KEY CHECK(deposit IN (0,1)), " +
                "currency TEXT NOT NULL CHECK(currency IN ('NPR','USD')), " +
                "minimum INTEGER NOT NULL CHECK(minimum >= 0), " +
                "maximum INTEGER NOT NULL CHECK(maximum > 0 AND maximum >= minimum), " +
                "category TEXT NOT NULL COLLATE NOCASE, " +
                "FOREIGN KEY(category, deposit) REFERENCES categories(name, deposit) " +
                "ON UPDATE CASCADE ON DELETE CASCADE)");
    }

    private void insertDefaultSettings(SQLiteDatabase db) {
        db.execSQL("INSERT INTO app_settings VALUES ('date_preference', 'BS')");
        db.execSQL("INSERT INTO app_settings VALUES ('dashboard_show_usd', '1')");
        db.execSQL("INSERT INTO app_settings VALUES ('transaction_handling', 'RECORDS_ONLY')");
        for (boolean deposit : new boolean[]{true, false}) {
            for (String name : CategoryChoices.defaults(deposit)) {
                ContentValues values = new ContentValues();
                values.put("name", name);
                values.put("deposit", deposit ? 1 : 0);
                db.insertOrThrow("categories", null, values);
            }
        }
    }

    void reset() {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("transactions", null, null);
            db.delete("loan_accounts", null, null);
            db.delete("accounts", null, null);
            db.delete("category_rules", null, null);
            db.delete("categories", null, null);
            db.delete("app_settings", null, null);
            insertDefaultSettings(db);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    enum ImportResult { INSERTED, DUPLICATE, IGNORED, DISABLED, AMBIGUOUS, UNIDENTIFIED }

    ImportResult insert(String sender, long timestamp, String body) {
        TransactionParser.Transaction transaction = TransactionParser.parse(body);
        if (transaction == null) return ImportResult.IGNORED;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            String hash = fingerprint(sender, timestamp, body);
            try (Cursor cursor = db.query("transactions", new String[]{"id", "sms_sender", "body", "remark"}, "fingerprint = ?",
                    new String[]{hash}, null, null, null)) {
                if (cursor.moveToFirst()) {
                    ContentValues missing = new ContentValues();
                    if (cursor.getString(1).isEmpty() && sender != null && !sender.trim().isEmpty()) {
                        missing.put("sms_sender", sender.trim());
                    }
                    if (cursor.getString(2).isEmpty()) missing.put("body", body);
                    if (cursor.getString(3).isEmpty() && !transaction.remark.isEmpty()) {
                        missing.put("remark", transaction.remark);
                    }
                    if (missing.size() > 0 && db.update("transactions", missing, "id = ?",
                            new String[]{Long.toString(cursor.getLong(0))}) != 1) {
                        throw new IllegalStateException("Could not update missing SMS details.");
                    }
                    db.setTransactionSuccessful();
                    return ImportResult.DUPLICATE;
                }
            }
            List<Account> profiles = accounts(db);
            AccountImportPolicy.Decision decision =
                    AccountImportPolicy.decide(body, transaction.account, profiles);
            if (decision.action == AccountImportPolicy.Action.DISABLED ||
                    decision.action == AccountImportPolicy.Action.AMBIGUOUS ||
                    decision.action == AccountImportPolicy.Action.UNIDENTIFIED) {
                db.setTransactionSuccessful();
                return decision.action == AccountImportPolicy.Action.DISABLED ? ImportResult.DISABLED :
                        decision.action == AccountImportPolicy.Action.AMBIGUOUS ? ImportResult.AMBIGUOUS :
                                ImportResult.UNIDENTIFIED;
            }
            Long accountId = decision.profileId;
            if (decision.action == AccountImportPolicy.Action.CREATE_PROFILE) {
                String bank = AccountRecords.bankNameFromMessage(body);
                accountId = insertAccount(db, AccountRecords.displayName(transaction.account, bank),
                        "bank", transaction.account, true);
            } else if (decision.action == AccountImportPolicy.Action.USE_PROFILE) {
                rememberMaskedIdentifier(db, profiles, accountId, transaction.account);
            }
            ContentValues values = new ContentValues();
            values.put("fingerprint", hash);
            values.put("account", transaction.account);
            values.put("deposit", transaction.deposit ? 1 : 0);
            values.put("paisa", transaction.paisa);
            values.put("currency", transaction.currency);
            values.put("remark", transaction.remark);
            CategoryRule rule = categoryRule(db, transaction.deposit);
            if (rule != null && rule.matches(transaction)) values.put("category", rule.category);
            values.put("received_at", timestamp);
            values.put("body", body);
            values.put("sms_sender", sender == null ? "" : sender.trim());
            values.put("direction_known", transaction.directionKnown ? 1 : 0);
            values.put("included", 1);
            if (accountId != null) values.put("account_id", accountId);
            db.insertOrThrow("transactions", null, values);
            db.setTransactionSuccessful();
            return ImportResult.INSERTED;
        } finally {
            db.endTransaction();
        }
    }

    int recognizeUnassignedAccounts(boolean link) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            List<Long> ids = new ArrayList<>();
            List<String> bodies = new ArrayList<>();
            try (Cursor cursor = db.query("transactions", new String[]{"id", "body"},
                    "account_id IS NULL AND account = ? COLLATE NOCASE", new String[]{"Unknown"},
                    null, null, null)) {
                while (cursor.moveToNext()) {
                    ids.add(cursor.getLong(0));
                    bodies.add(cursor.getString(1));
                }
            }
            List<Account> profiles = accounts(db);
            int count = 0;
            for (int i = 0; i < ids.size(); i++) {
                String body = bodies.get(i);
                TransactionParser.Transaction transaction = TransactionParser.parse(body);
                if (transaction == null || "Unknown".equalsIgnoreCase(transaction.account)) continue;
                AccountImportPolicy.Decision decision =
                        AccountImportPolicy.decide(body, transaction.account, profiles);
                if (decision.action != AccountImportPolicy.Action.USE_PROFILE &&
                        decision.action != AccountImportPolicy.Action.CREATE_PROFILE) continue;
                if (link) {
                    Long accountId = decision.profileId;
                    if (decision.action == AccountImportPolicy.Action.CREATE_PROFILE) {
                        String bank = AccountRecords.bankNameFromMessage(body);
                        accountId = insertAccount(db, AccountRecords.displayName(transaction.account, bank),
                                "bank", transaction.account, true);
                        profiles = accounts(db);
                    } else if (rememberMaskedIdentifier(db, profiles, accountId, transaction.account)) {
                        profiles = accounts(db);
                    }
                    ContentValues values = new ContentValues();
                    values.put("account_id", accountId);
                    values.put("account", transaction.account);
                    if (db.update("transactions", values, "id = ? AND account_id IS NULL",
                            new String[]{Long.toString(ids.get(i))}) != 1) {
                        throw new IllegalStateException("Could not link the transaction account.");
                    }
                }
                count++;
            }
            db.setTransactionSuccessful();
            return count;
        } finally {
            db.endTransaction();
        }
    }

    private static boolean rememberMaskedIdentifier(SQLiteDatabase db, List<Account> profiles,
                                                     long accountId, String candidate) {
        if (!AccountImportPolicy.validIdentifier(candidate) || identifierOwner(db, candidate) != null) return false;
        for (Account profile : profiles) {
            if (profile.id != accountId) continue;
            if (AccountImportPolicy.maskedIdentifierMatchesProfile(profile.identifiers, candidate)) {
                addAccountIdentifier(db, accountId, candidate);
                return true;
            }
        }
        return false;
    }

    List<Entry> entries() {
        return entries(null, ZoneId.systemDefault());
    }

    List<Entry> entries(DashboardRange range, ZoneId zone) {
        return entries(range, zone, RecordFilter.ALL);
    }

    enum RecordFilter {
        ALL("All"), LOAN("Loan"), INCOME("Income"), EXPENSE("Expense"), UNCATEGORIZED("Uncategorized");

        final String label;
        RecordFilter(String label) { this.label = label; }
    }

    List<Entry> entries(DashboardRange range, ZoneId zone, RecordFilter filter) {
        TransactionHandling handling = transactionHandling();
        List<Entry> result = new ArrayList<>();
        List<String> conditions = new ArrayList<>();
        List<String> args = new ArrayList<>();
        if (range != null && range.start != null) {
            conditions.add("t.received_at >= ?");
            args.add(Long.toString(range.start.atStartOfDay(zone).toInstant().toEpochMilli()));
        }
        if (range != null && range.end != null) {
            conditions.add("t.received_at < ?");
            args.add(Long.toString(range.end.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()));
        }
        switch (filter) {
            case LOAN:
                conditions.add("t.loan_id IS NOT NULL");
                break;
            case INCOME:
                conditions.add("t.loan_id IS NULL AND t.direction_known = 1 AND t.deposit = 1");
                break;
            case EXPENSE:
                conditions.add("t.loan_id IS NULL AND t.direction_known = 1 AND t.deposit = 0");
                break;
            case UNCATEGORIZED:
                conditions.add("t.category = ? COLLATE NOCASE");
                args.add("Uncategorized");
                break;
            case ALL:
                break;
        }
        String where = conditions.isEmpty() ? "" : "WHERE " + android.text.TextUtils.join(" AND ", conditions) + " ";
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT t.id, COALESCE(a.name, t.account), t.deposit, t.paisa, t.remark, t.category, " +
                        "t.received_at, t.body, t.direction_known, t.included, t.loan_id, t.account_id, t.currency, t.sms_sender, c.color, t.user_remark, l.color " +
                        "FROM transactions t LEFT JOIN accounts a ON a.id = t.account_id " +
                        "LEFT JOIN loan_accounts l ON l.id = t.loan_id " +
                        "LEFT JOIN categories c ON t.direction_known = 1 AND c.deposit = t.deposit " +
                        "AND c.name = t.category COLLATE NOCASE " +
                        where + "ORDER BY t.received_at DESC, t.id DESC", args.toArray(new String[0]))) {
            while (cursor.moveToNext()) {
                String remark = cursor.getString(4);
                String body = cursor.getString(7);
                if (remark.trim().isEmpty()) remark = TransactionParser.extractRemark(body);
                result.add(new Entry(cursor.getLong(0), cursor.getString(1), cursor.getInt(2) == 1,
                        cursor.getLong(3), remark, cursor.getString(5), cursor.getLong(6),
                        body, cursor.getInt(8) == 1, cursor.getInt(9) == 1,
                        cursor.isNull(10) ? null : cursor.getLong(10),
                        cursor.isNull(11) ? null : cursor.getLong(11), cursor.getString(12), cursor.getString(13),
                        cursor.isNull(14) ? null : cursor.getInt(14),
                        handling.counts(cursor.getInt(9) == 1), cursor.getString(15),
                        cursor.isNull(16) ? null : cursor.getInt(16)));
            }
        }
        return result;
    }

    boolean hasEntries() {
        try (Cursor cursor = getReadableDatabase().rawQuery("SELECT 1 FROM transactions LIMIT 1", null)) {
            return cursor.moveToFirst();
        }
    }

    void update(long id, Long accountId, String category, boolean deposit, boolean directionKnown,
                long paisa, boolean included, Long loanId) {
        String currency;
        try (Cursor cursor = getReadableDatabase().query("transactions", new String[]{"currency"},
                "id = ?", new String[]{Long.toString(id)}, null, null, null)) {
            if (!cursor.moveToFirst()) throw new IllegalStateException("Transaction no longer exists");
            currency = cursor.getString(0);
        }
        update(id, accountId, category, deposit, directionKnown, paisa, included, loanId, currency);
    }

    void update(long id, Long accountId, String category, boolean deposit, boolean directionKnown,
                long paisa, boolean included, Long loanId, String currency) {
        update(id, accountId, category, deposit, directionKnown, paisa, included, loanId, currency, null);
    }

    void update(long id, Long accountId, String category, boolean deposit, boolean directionKnown,
                long paisa, boolean included, Long loanId, String currency, String userRemark) {
        if (!currency.equals("NPR") && !currency.equals("USD") && !currency.equals("UNKNOWN")) {
            throw new IllegalArgumentException("Invalid currency");
        }
        if (paisa < 0) throw new IllegalArgumentException("Amount cannot be negative");
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            try (Cursor cursor = db.query("transactions",
                    new String[]{"loan_id", "deposit", "direction_known", "paisa", "included", "currency"},
                    "id = ?", new String[]{Long.toString(id)}, null, null, null)) {
                if (!cursor.moveToFirst()) throw new IllegalStateException("Transaction no longer exists");
                Long oldLoanId = cursor.isNull(0) ? null : cursor.getLong(0);
                boolean linkChanged = !java.util.Objects.equals(oldLoanId, loanId);
                String oldCurrency = cursor.getString(5);
                if (loanId != null && !"NPR".equals(currency) &&
                        (linkChanged || !currency.equals(oldCurrency))) {
                    throw new IllegalStateException("New loan links must use NPR. Existing non-NPR links are retained.");
                }
                boolean oldDirectionKnown = cursor.getInt(2) == 1;
                boolean financialChange = linkChanged ||
                        (oldDirectionKnown && directionKnown && (cursor.getInt(1) == 1) != deposit) ||
                        oldDirectionKnown != directionKnown || cursor.getLong(3) != paisa ||
                        (cursor.getInt(4) == 1) != included || !cursor.getString(5).equals(currency);
                if (oldLoanId != null && financialChange) {
                    Loan oldLoan = findLoan(db, oldLoanId);
                    if (oldLoan != null && oldLoan.settled) {
                        throw new IllegalStateException("Reopen the settled loan before changing linked transaction details.");
                    }
                }
                if (loanId != null) {
                    Loan loan = findLoan(db, loanId);
                    if (loan == null) throw new IllegalStateException("Loan account no longer exists.");
                    if (linkChanged && loan.settled) {
                        throw new IllegalStateException("Reopen the settled loan before linking transactions.");
                    }
                }
            }
            ContentValues values = new ContentValues();
            if (accountId == null) values.putNull("account_id");
            else values.put("account_id", accountId);
            values.put("category", category);
            values.put("deposit", deposit ? 1 : 0);
            values.put("direction_known", directionKnown ? 1 : 0);
            values.put("paisa", paisa);
            values.put("currency", currency);
            values.put("included", included ? 1 : 0);
            if (userRemark != null) {
                values.put("user_remark", userRemark.trim());
            }
            if (loanId == null) values.putNull("loan_id");
            else values.put("loan_id", loanId);
            if (db.update("transactions", values, "id = ?", new String[]{Long.toString(id)}) != 1) {
                throw new IllegalStateException("Transaction no longer exists");
            }
            if (directionKnown) addCategory(db, category, deposit);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    List<Account> accounts() {
        return accounts(getReadableDatabase());
    }

    void setTransactionIncluded(long id, boolean included) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            try (Cursor cursor = db.rawQuery("SELECT t.included, COALESCE(l.settled, 0) " +
                    "FROM transactions t LEFT JOIN loan_accounts l ON l.id = t.loan_id WHERE t.id = ?",
                    new String[]{Long.toString(id)})) {
                if (!cursor.moveToFirst()) throw new IllegalStateException("Transaction no longer exists.");
                if ((cursor.getInt(0) == 1) != included && cursor.getInt(1) == 1) {
                    throw new IllegalStateException("Reopen the settled loan before changing linked transaction details.");
                }
            }
            ContentValues values = new ContentValues();
            values.put("included", included ? 1 : 0);
            db.update("transactions", values, "id = ?", new String[]{Long.toString(id)});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private List<Account> accounts(SQLiteDatabase db) {
        List<Account> result = new ArrayList<>();
        java.util.Map<Long, Account> byId = new java.util.HashMap<>();
        try (Cursor cursor = db.query("accounts",
                new String[]{"id", "name", "kind", "sms_identifier", "import_enabled"},
                null, null, null, null, "name COLLATE NOCASE ASC, id ASC")) {
            while (cursor.moveToNext()) {
                Account account = new Account(cursor.getLong(0), cursor.getString(1), cursor.getString(2),
                        cursor.getString(3), cursor.getInt(4) == 1);
                result.add(account);
                byId.put(account.id, account);
            }
        }
        try (Cursor cursor = db.query("account_identifiers", new String[]{"account_id", "identifier"},
                null, null, null, null, "identifier COLLATE NOCASE")) {
            while (cursor.moveToNext()) {
                Account account = byId.get(cursor.getLong(0));
                if (account == null) throw new IllegalStateException("Account identifier has no profile.");
                account.identifiers.add(cursor.getString(1));
            }
        }
        return result;
    }

    long createAccount(String name, String kind, String identifier) {
        return createAccount(name, kind, identifier, true);
    }

    long createAccount(String name, String kind, String identifier, boolean enabled) {
        validateAccount(name, kind, identifier, enabled);
        return insertAccount(getWritableDatabase(), name.trim(), kind, identifier, enabled);
    }

    void updateAccount(long id, String name, String kind, String identifier, boolean enabled) {
        updateAccount(id, name, kind, identifier, enabled, false);
    }

    void updateAccount(long id, String name, String kind, String identifier, boolean enabled,
                       boolean deleteTransactions) {
        validateAccount(name, kind, identifier, enabled);
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            if (identifier == null) {
                try (Cursor cursor = db.query("account_identifiers", new String[]{"identifier"},
                        "account_id = ?", new String[]{Long.toString(id)}, null, null, null, "1")) {
                    if (cursor.moveToFirst()) {
                        throw new IllegalStateException("Separate the additional identifiers before removing the primary one.");
                    }
                }
            }
            ContentValues values = accountValues(name.trim(), kind, identifier, enabled);
            if (db.update("accounts", values, "id = ?", new String[]{Long.toString(id)}) != 1) {
                throw new IllegalStateException("Account no longer exists.");
            }
            if (deleteTransactions) deleteMatchingTransactions(db, "account_id = ?",
                    new String[]{Long.toString(id)});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    void deleteAccount(long id) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            String[] args = {Long.toString(id)};
            try (Cursor account = db.query("accounts", new String[]{"id"}, "id = ?", args,
                    null, null, null)) {
                if (!account.moveToFirst()) throw new IllegalStateException("Account no longer exists.");
            }
            deleteMatchingTransactions(db, "account_id = ?", args);
            if (db.delete("accounts", "id = ?", args) != 1) {
                throw new IllegalStateException("Account no longer exists.");
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    void mergeAccounts(long targetId, long sourceId) {
        if (targetId == sourceId) throw new IllegalArgumentException("Choose a different account.");
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            Account target = null, source = null;
            for (Account account : accounts(db)) {
                if (account.id == targetId) target = account;
                if (account.id == sourceId) source = account;
            }
            if (target == null || source == null || target.identifier == null || source.identifier == null) {
                throw new IllegalStateException("Both accounts must have an SMS identifier.");
            }
            ContentValues values = new ContentValues();
            values.put("account_id", targetId);
            db.update("transactions", values, "account_id = ?", new String[]{Long.toString(sourceId)});
            if (db.delete("accounts", "id = ?", new String[]{Long.toString(sourceId)}) != 1) {
                throw new IllegalStateException("Account no longer exists.");
            }
            for (String identifier : source.identifiers) addAccountIdentifier(db, targetId, identifier);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    long separateAccountIdentifier(long accountId, String identifier) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            Account source = null;
            for (Account account : accounts(db)) if (account.id == accountId) source = account;
            if (source == null) throw new IllegalStateException("Account no longer exists.");
            if (db.delete("account_identifiers", "account_id = ? AND identifier = ? COLLATE NOCASE",
                    new String[]{Long.toString(accountId), identifier}) != 1) {
                throw new IllegalStateException("Identifier no longer belongs to this account.");
            }
            long newId = insertAccount(db, identifier, source.kind, identifier, source.importEnabled);
            ContentValues values = new ContentValues();
            values.put("account_id", newId);
            db.update("transactions", values, "account_id = ? AND account = ? COLLATE NOCASE",
                    new String[]{Long.toString(accountId), identifier});
            db.setTransactionSuccessful();
            return newId;
        } finally {
            db.endTransaction();
        }
    }

    int setAccountTransactionsIncluded(long id, boolean included) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            try (Cursor account = db.query("accounts", new String[]{"id"}, "id = ?",
                    new String[]{Long.toString(id)}, null, null, null)) {
                if (!account.moveToFirst()) throw new IllegalStateException("Account no longer exists.");
            }
            String[] args = {Long.toString(id), included ? "1" : "0"};
            try (Cursor cursor = db.rawQuery("SELECT COUNT(*) FROM transactions t JOIN loan_accounts l " +
                    "ON l.id = t.loan_id WHERE t.account_id = ? AND t.included <> ? AND l.settled = 1", args)) {
                cursor.moveToFirst();
                if (cursor.getLong(0) > 0) {
                    throw new IllegalStateException("Reopen settled loans before changing their transactions.");
                }
            }
            ContentValues values = new ContentValues();
            values.put("included", included ? 1 : 0);
            int changed = db.update("transactions", values, "account_id = ? AND included <> ?", args);
            db.setTransactionSuccessful();
            return changed;
        } finally {
            db.endTransaction();
        }
    }

    private void validateAccount(String name, String kind, String identifier, boolean enabled) {
        if (name == null || name.trim().isEmpty()) throw new IllegalArgumentException("Enter a name.");
        if (!"bank".equals(kind) && !"wallet".equals(kind) && !"other".equals(kind)) {
            throw new IllegalArgumentException("Choose an account type.");
        }
        if (identifier != null && !AccountImportPolicy.validIdentifier(identifier)) {
            throw new IllegalArgumentException("Use one SMS identifier without spaces or punctuation other than *, # or -.");
        }
        if (!enabled && identifier == null) {
            throw new IllegalArgumentException("Add an SMS identifier before disabling import.");
        }
    }

    private long insertAccount(SQLiteDatabase db, String name, String kind, String identifier, boolean enabled) {
        return db.insertOrThrow("accounts", null, accountValues(name, kind, identifier, enabled));
    }

    private ContentValues accountValues(String name, String kind, String identifier, boolean enabled) {
        ContentValues values = new ContentValues();
        values.put("name", name);
        values.put("kind", kind);
        if (identifier == null) values.putNull("sms_identifier");
        else values.put("sms_identifier", identifier);
        values.put("import_enabled", enabled ? 1 : 0);
        return values;
    }

    List<String> categories(boolean deposit) {
        List<String> result = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query("categories", new String[]{"name"},
                "deposit = ?", new String[]{deposit ? "1" : "0"},
                null, null, "name COLLATE NOCASE")) {
            while (cursor.moveToNext()) result.add(cursor.getString(0));
        }
        return result;
    }

    java.util.Map<String, Integer> categoryColors(boolean deposit) {
        java.util.Map<String, Integer> result = new java.util.LinkedHashMap<>();
        try (Cursor cursor = getReadableDatabase().query("categories", new String[]{"name", "color"},
                "deposit = ?", new String[]{deposit ? "1" : "0"}, null, null, "name COLLATE NOCASE")) {
            while (cursor.moveToNext()) {
                result.put(cursor.getString(0), cursor.isNull(1) ? null : cursor.getInt(1));
            }
        }
        return result;
    }

    void addCategory(String name, boolean deposit, Integer color) {
        name = name.trim();
        if (name.isEmpty() || "Uncategorized".equalsIgnoreCase(name) || !CategoryColors.valid(color)) {
            throw new IllegalArgumentException("Invalid category name or color.");
        }
        ContentValues values = new ContentValues();
        values.put("name", name);
        values.put("deposit", deposit ? 1 : 0);
        if (color == null) values.putNull("color"); else values.put("color", color);
        getWritableDatabase().insertOrThrow("categories", null, values);
    }

    void setCategoryColor(String name, boolean deposit, Integer color) {
        if (!CategoryColors.valid(color)) throw new IllegalArgumentException("Invalid category color.");
        ContentValues values = new ContentValues();
        if (color == null) values.putNull("color"); else values.put("color", color);
        if (getWritableDatabase().update("categories", values, "name = ? COLLATE NOCASE AND deposit = ?",
                new String[]{name, deposit ? "1" : "0"}) != 1) {
            throw new IllegalStateException("Category no longer exists.");
        }
    }

    CategoryRule categoryRule(boolean deposit) {
        return categoryRule(getReadableDatabase(), deposit);
    }

    private CategoryRule categoryRule(SQLiteDatabase db, boolean deposit) {
        try (Cursor cursor = db.query("category_rules",
                new String[]{"currency", "minimum", "maximum", "category"}, "deposit = ?",
                new String[]{deposit ? "1" : "0"}, null, null, null)) {
            return cursor.moveToFirst() ? new CategoryRule(deposit, cursor.getString(0),
                    cursor.getLong(1), cursor.getLong(2), cursor.getString(3)) : null;
        }
    }

    void saveCategoryRules(CategoryRule deposit, CategoryRule withdrawal) {
        saveCategoryRules(deposit, withdrawal, false, false);
    }

    boolean hasChangedEnabledCategoryRules(CategoryRule deposit, CategoryRule withdrawal) {
        return (deposit != null && !deposit.sameAs(categoryRule(true))) ||
                (withdrawal != null && !withdrawal.sameAs(categoryRule(false)));
    }

    int saveCategoryRulesAndApply(CategoryRule deposit, CategoryRule withdrawal) {
        return saveCategoryRulesAndApply(deposit, withdrawal, true);
    }

    int saveCategoryRulesAndApply(CategoryRule deposit, CategoryRule withdrawal, boolean confirmed) {
        return saveCategoryRules(deposit, withdrawal, true, confirmed);
    }

    private int saveCategoryRules(CategoryRule deposit, CategoryRule withdrawal,
                                  boolean applyExisting, boolean confirmed) {
        if ((deposit != null && !deposit.deposit) || (withdrawal != null && withdrawal.deposit)) {
            throw new IllegalArgumentException("Rules must match their transaction direction.");
        }
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            boolean applyDeposit = applyExisting && deposit != null && !deposit.sameAs(categoryRule(db, true));
            boolean applyWithdrawal = applyExisting && withdrawal != null && !withdrawal.sameAs(categoryRule(db, false));
            if (!confirmed && (applyDeposit || applyWithdrawal)) {
                throw new IllegalStateException("Default rules changed. Save again to review the update.");
            }
            db.delete("category_rules", null, null);
            for (CategoryRule rule : new CategoryRule[]{deposit, withdrawal}) {
                if (rule == null) continue;
                ContentValues values = new ContentValues();
                values.put("deposit", rule.deposit ? 1 : 0);
                values.put("currency", rule.currency);
                values.put("minimum", rule.minimum);
                values.put("maximum", rule.maximum);
                values.put("category", rule.category);
                db.insertOrThrow("category_rules", null, values);
            }
            int updated = 0;
            if (applyDeposit) updated += applyCategoryRule(db, deposit);
            if (applyWithdrawal) updated += applyCategoryRule(db, withdrawal);
            db.setTransactionSuccessful();
            return updated;
        } finally {
            db.endTransaction();
        }
    }

    private int applyCategoryRule(SQLiteDatabase db, CategoryRule rule) {
        ContentValues values = new ContentValues();
        values.put("category", rule.category);
        return db.update("transactions", values,
                "direction_known = 1 AND deposit = ? AND currency = ? AND paisa > 0 " +
                        "AND paisa >= ? AND paisa <= ? AND category <> ? COLLATE NOCASE",
                new String[]{rule.deposit ? "1" : "0", rule.currency, Long.toString(rule.minimum),
                        Long.toString(rule.maximum), rule.category});
    }

    void addCategory(String name, boolean deposit) {
        addCategory(getWritableDatabase(), name, deposit);
    }

    private void addCategory(SQLiteDatabase db, String name, boolean deposit) {
        name = name.trim();
        if (name.isEmpty()) throw new IllegalArgumentException("Enter a category name.");
        if ("Uncategorized".equalsIgnoreCase(name)) return;
        ContentValues values = new ContentValues();
        values.put("name", name);
        values.put("deposit", deposit ? 1 : 0);
        db.insertWithOnConflict("categories", null, values, SQLiteDatabase.CONFLICT_IGNORE);
    }

    void renameCategory(String oldName, String newName, boolean deposit) {
        newName = newName.trim();
        if (newName.isEmpty() || "Uncategorized".equalsIgnoreCase(newName)) {
            throw new IllegalArgumentException("Enter a different category name.");
        }
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues values = new ContentValues();
            values.put("name", newName);
            if (db.update("categories", values, "name = ? COLLATE NOCASE AND deposit = ?",
                    new String[]{oldName, deposit ? "1" : "0"}) != 1) {
                throw new IllegalStateException("Category no longer exists.");
            }
            values.clear();
            values.put("category", newName);
            db.update("transactions", values, "category = ? COLLATE NOCASE AND deposit = ? AND direction_known = 1",
                    new String[]{oldName, deposit ? "1" : "0"});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    void deleteCategory(String name, boolean deposit) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            if (db.delete("categories", "name = ? COLLATE NOCASE AND deposit = ?",
                    new String[]{name, deposit ? "1" : "0"}) != 1) {
                throw new IllegalStateException("Category no longer exists.");
            }
            ContentValues values = new ContentValues();
            values.put("category", "Uncategorized");
            db.update("transactions", values, "category = ? COLLATE NOCASE AND deposit = ? AND direction_known = 1",
                    new String[]{name, deposit ? "1" : "0"});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    boolean useNepaliDates() {
        try (Cursor cursor = getReadableDatabase().query("app_settings", new String[]{"value"},
                "key = ?", new String[]{"date_preference"}, null, null, null)) {
            if (!cursor.moveToFirst()) throw new IllegalStateException("Date preference is missing.");
            return "BS".equals(cursor.getString(0));
        }
    }

    boolean showDashboardUsd() {
        try (Cursor cursor = getReadableDatabase().query("app_settings", new String[]{"value"},
                "key = ?", new String[]{"dashboard_show_usd"}, null, null, null)) {
            if (!cursor.moveToFirst()) throw new IllegalStateException("Dashboard currency preference is missing.");
            String value = cursor.getString(0);
            if (!"1".equals(value) && !"0".equals(value)) {
                throw new IllegalStateException("Invalid dashboard currency preference.");
            }
            return "1".equals(value);
        }
    }

    void setShowDashboardUsd(boolean show) {
        ContentValues values = new ContentValues();
        values.put("value", show ? "1" : "0");
        if (getWritableDatabase().update("app_settings", values, "key = ?",
                new String[]{"dashboard_show_usd"}) != 1) {
            throw new IllegalStateException("Dashboard currency preference is missing.");
        }
    }

    TransactionHandling transactionHandling() {
        try (Cursor cursor = getReadableDatabase().query("app_settings", new String[]{"value"},
                "key = ?", new String[]{"transaction_handling"}, null, null, null)) {
            if (!cursor.moveToFirst()) throw new IllegalStateException("Transaction handling preference is missing.");
            try {
                return TransactionHandling.valueOf(cursor.getString(0));
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException("Invalid transaction handling preference.", e);
            }
        }
    }

    void setTransactionHandling(TransactionHandling handling) {
        if (handling == null) throw new IllegalArgumentException("Choose a transaction handling preference.");
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            if ((transactionHandling() == TransactionHandling.COUNT) != (handling == TransactionHandling.COUNT)) {
                try (Cursor cursor = db.rawQuery("SELECT 1 FROM transactions t JOIN loan_accounts l " +
                        "ON t.loan_id = l.id WHERE t.included = 0 AND l.settled = 1 " +
                        "AND t.direction_known = 1 AND t.paisa > 0 AND t.currency IN ('NPR', 'USD') LIMIT 1", null)) {
                    if (cursor.moveToFirst()) {
                        throw new IllegalStateException("Reopen settled loans with preference-managed " +
                                "transactions before changing how they are counted.");
                    }
                }
            }
            ContentValues values = new ContentValues();
            values.put("value", handling.name());
            if (db.update("app_settings", values, "key = ?", new String[]{"transaction_handling"}) != 1) {
                throw new IllegalStateException("Transaction handling preference is missing.");
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    void setNepaliDates(boolean nepali) {
        ContentValues values = new ContentValues();
        values.put("value", nepali ? "BS" : "AD");
        if (getWritableDatabase().update("app_settings", values, "key = ?",
                new String[]{"date_preference"}) != 1) {
            throw new IllegalStateException("Date preference is missing.");
        }
    }

    int deleteTransactions(Long id) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            String where = id == null ? null : "id = ?";
            String[] args = id == null ? null : new String[]{Long.toString(id)};
            int deleted = deleteMatchingTransactions(db, where, args);
            if (id != null && deleted != 1) throw new IllegalStateException("Transaction no longer exists.");
            db.setTransactionSuccessful();
            return deleted;
        } finally {
            db.endTransaction();
        }
    }

    int deleteTransactionsBefore(long timestamp) {
        return deleteMatchingTransactions(getWritableDatabase(), "received_at < ?",
                new String[]{Long.toString(timestamp)});
    }

    private int deleteMatchingTransactions(SQLiteDatabase db, String where, String[] args) {
        try (Cursor cursor = db.rawQuery("SELECT COUNT(*) FROM transactions t JOIN loan_accounts l " +
                "ON l.id = t.loan_id WHERE l.settled = 1" +
                (where == null ? "" : " AND t." + where), args)) {
            cursor.moveToFirst();
            if (cursor.getLong(0) > 0) {
                throw new IllegalStateException("Reopen settled loans before deleting their transactions.");
            }
        }
        return db.delete("transactions", where, args);
    }

    long createLoan(String name, boolean lent) {
        ContentValues values = new ContentValues();
        values.put("name", name);
        values.put("lent", lent ? 1 : 0);
        return getWritableDatabase().insertOrThrow("loan_accounts", null, values);
    }

    void deleteLoan(long loanId) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            requireOpenLoan(db, loanId);
            ContentValues values = new ContentValues();
            values.putNull("loan_id");
            db.update("transactions", values, "loan_id = ?", new String[]{Long.toString(loanId)});
            if (db.delete("loan_accounts", "id = ?", new String[]{Long.toString(loanId)}) != 1) {
                throw new IllegalStateException("Loan account no longer exists.");
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    void saveLoanAdjustment(Long id, long loanId, boolean increase, long paisa, String currency, String remark) {
        if (paisa <= 0 || !("NPR".equals(currency) || "USD".equals(currency)) || remark == null) {
            throw new IllegalArgumentException("Invalid loan adjustment.");
        }
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            requireOpenLoan(db, loanId);
            ContentValues values = new ContentValues();
            values.put("loan_id", loanId);
            values.put("increase", increase ? 1 : 0);
            values.put("paisa", paisa);
            values.put("currency", currency);
            values.put("remark", remark.trim());
            if (id == null) {
                values.put("created_at", System.currentTimeMillis());
                db.insertOrThrow("loan_adjustments", null, values);
            } else if (db.update("loan_adjustments", values, "id = ? AND loan_id = ?",
                    new String[]{Long.toString(id), Long.toString(loanId)}) != 1) {
                throw new IllegalStateException("Loan adjustment no longer exists.");
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    void deleteLoanAdjustment(long id, long loanId) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            requireOpenLoan(db, loanId);
            if (db.delete("loan_adjustments", "id = ? AND loan_id = ?",
                    new String[]{Long.toString(id), Long.toString(loanId)}) != 1) {
                throw new IllegalStateException("Loan adjustment no longer exists.");
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private void requireOpenLoan(SQLiteDatabase db, long loanId) {
        Loan loan = findLoan(db, loanId);
        if (loan == null) throw new IllegalStateException("Loan account no longer exists.");
        if (loan.settled) throw new IllegalStateException("Reopen the settled loan before changing adjustments.");
    }

    List<LoanAdjustment> loanAdjustments() {
        List<LoanAdjustment> result = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query("loan_adjustments",
                new String[]{"id", "loan_id", "increase", "paisa", "currency", "remark", "created_at"},
                null, null, null, null, "created_at DESC, id DESC")) {
            while (cursor.moveToNext()) {
                result.add(new LoanAdjustment(cursor.getLong(0), cursor.getLong(1), cursor.getInt(2) == 1,
                        cursor.getLong(3), cursor.getString(4), cursor.getString(5), cursor.getLong(6)));
            }
        }
        return result;
    }

    void renameLoan(long id, String name) {
        ContentValues values = new ContentValues();
        values.put("name", name);
        updateLoan(id, values);
    }

    void setLoanColor(long id, Integer color) {
        if (!CategoryColors.valid(color)) throw new IllegalArgumentException("Invalid loan color.");
        ContentValues values = new ContentValues();
        if (color == null) values.putNull("color"); else values.put("color", color);
        updateLoan(id, values);
    }

    void setLoanSettled(long id, boolean settled) {
        ContentValues values = new ContentValues();
        values.put("settled", settled ? 1 : 0);
        updateLoan(id, values);
    }

    private void updateLoan(long id, ContentValues values) {
        if (getWritableDatabase().update("loan_accounts", values, "id = ?",
                new String[]{Long.toString(id)}) != 1) {
            throw new IllegalStateException("Loan account no longer exists.");
        }
    }

    List<Loan> loans() {
        List<Loan> result = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query("loan_accounts",
                new String[]{"id", "name", "lent", "settled", "color"}, null, null, null, null,
                "settled ASC, name COLLATE NOCASE ASC, id ASC")) {
            while (cursor.moveToNext()) {
                result.add(new Loan(cursor.getLong(0), cursor.getString(1),
                        cursor.getInt(2) == 1, cursor.getInt(3) == 1, cursor.isNull(4) ? null : cursor.getInt(4)));
            }
        }
        return result;
    }

    private Loan findLoan(SQLiteDatabase db, long id) {
        try (Cursor cursor = db.query("loan_accounts", new String[]{"id", "name", "lent", "settled", "color"},
                "id = ?", new String[]{Long.toString(id)}, null, null, null)) {
            if (!cursor.moveToFirst()) return null;
            return new Loan(cursor.getLong(0), cursor.getString(1),
                    cursor.getInt(2) == 1, cursor.getInt(3) == 1, cursor.isNull(4) ? null : cursor.getInt(4));
        }
    }

    private static String fingerprint(String sender, long timestamp, String body) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest((String.valueOf(sender) + "\n" + timestamp + "\n" + body)
                    .getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder();
            for (byte b : hash) result.append(String.format(java.util.Locale.US, "%02x", b & 0xff));
            return result.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    static final class Entry {
        final long id;
        final String account;
        final boolean deposit;
        final long paisa;
        final String remark;
        final String category;
        final long timestamp;
        final String body;
        final boolean directionKnown;
        final boolean included;
        final boolean countsForTotals;
        final Long loanId;
        final Long accountId;
        final String currency;
        final String sender;
        final Integer categoryColor;
        final String userRemark;
        final Integer loanColor;

        boolean readyForTotals() {
            return directionKnown && paisa > 0 && ("NPR".equals(currency) || "USD".equals(currency));
        }

        Entry(long id, String account, boolean deposit, long paisa, String remark,
              String category, long timestamp, String body, boolean directionKnown, boolean included,
              Long loanId, Long accountId) {
            this(id, account, deposit, paisa, remark, category, timestamp, body, directionKnown,
                    included, loanId, accountId, "NPR");
        }

        Entry(long id, String account, boolean deposit, long paisa, String remark,
              String category, long timestamp, String body, boolean directionKnown, boolean included,
              Long loanId, Long accountId, String currency) {
            this(id, account, deposit, paisa, remark, category, timestamp, body, directionKnown,
                    included, loanId, accountId, currency, "");
        }

        Entry(long id, String account, boolean deposit, long paisa, String remark,
              String category, long timestamp, String body, boolean directionKnown, boolean included,
              Long loanId, Long accountId, String currency, String sender) {
            this(id, account, deposit, paisa, remark, category, timestamp, body, directionKnown,
                    included, loanId, accountId, currency, sender, null);
        }

        Entry(long id, String account, boolean deposit, long paisa, String remark,
              String category, long timestamp, String body, boolean directionKnown, boolean included,
              Long loanId, Long accountId, String currency, String sender, Integer categoryColor) {
            this(id, account, deposit, paisa, remark, category, timestamp, body, directionKnown, included,
                    loanId, accountId, currency, sender, categoryColor, included);
        }

        Entry(long id, String account, boolean deposit, long paisa, String remark,
              String category, long timestamp, String body, boolean directionKnown, boolean included,
              Long loanId, Long accountId, String currency, String sender, Integer categoryColor,
              boolean countsForTotals) {
            this(id, account, deposit, paisa, remark, category, timestamp, body, directionKnown, included,
                    loanId, accountId, currency, sender, categoryColor, countsForTotals, "", null);
        }

        Entry(long id, String account, boolean deposit, long paisa, String remark,
              String category, long timestamp, String body, boolean directionKnown, boolean included,
              Long loanId, Long accountId, String currency, String sender, Integer categoryColor,
              boolean countsForTotals, String userRemark, Integer loanColor) {
            this.id = id;
            this.account = account;
            this.deposit = deposit;
            this.paisa = paisa;
            this.remark = remark;
            this.category = category;
            this.timestamp = timestamp;
            this.body = body;
            this.directionKnown = directionKnown;
            this.included = included;
            this.countsForTotals = countsForTotals;
            this.loanId = loanId;
            this.accountId = accountId;
            this.currency = currency;
            this.sender = sender;
            this.categoryColor = categoryColor;
            this.userRemark = userRemark;
            this.loanColor = loanColor;
        }
    }

    static final class Account {
        final long id;
        final String name;
        final String kind;
        final String identifier;
        final List<String> identifiers;
        final boolean importEnabled;

        Account(long id, String name, String kind, String identifier, boolean importEnabled) {
            this.id = id;
            this.name = name;
            this.kind = kind;
            this.identifier = identifier;
            this.identifiers = new ArrayList<>();
            if (identifier != null) this.identifiers.add(identifier);
            this.importEnabled = importEnabled;
        }

        String label() {
            String type = "bank".equals(kind) ? "Bank" : "wallet".equals(kind) ? "Wallet" : "Account";
            return name + " (" + type + ")";
        }
    }

    static final class LoanAdjustment {
        final long id, loanId, paisa, createdAt;
        final boolean increase;
        final String currency, remark;

        LoanAdjustment(long id, long loanId, boolean increase, long paisa, String currency,
                       String remark, long createdAt) {
            this.id = id;
            this.loanId = loanId;
            this.increase = increase;
            this.paisa = paisa;
            this.currency = currency;
            this.remark = remark;
            this.createdAt = createdAt;
        }
    }

    static final class Loan {
        final long id;
        final String name;
        final boolean lent;
        final boolean settled;
        final Integer color;

        Loan(long id, String name, boolean lent, boolean settled) {
            this(id, name, lent, settled, null);
        }

        Loan(long id, String name, boolean lent, boolean settled, Integer color) {
            this.id = id;
            this.name = name;
            this.lent = lent;
            this.settled = settled;
            this.color = color;
        }

        String label() {
            return (lent ? "Lent to " : "Borrowed from ") + name + (settled ? " (settled)" : "");
        }
    }
}

package com.example.smsledger;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.database.sqlite.SQLiteConstraintException;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.net.Uri;
import android.provider.Telephony;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ArrayAdapter;
import android.widget.AdapterView;
import android.widget.ImageView;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.text.DateFormat;
import java.time.ZoneId;
import java.time.LocalDate;
import java.util.Date;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.IOException;
import org.json.JSONException;

public final class MainActivity extends Activity {
    private static final int IMPORT_PERMISSION = 1;
    private static final int RECEIVE_PERMISSION = 2;
    private static final int BACKUP_FILE = 10;
    private static final int RESTORE_FILE = 11;
    private static final int EXPORT_CSV = 12;
    private static final int EXPORT_XLSX = 13;
    private static final int IMPORT_CSV = 14;
    private static final int IMPORT_XLSX = 15;
    private int BACKGROUND;
    private int INK = 0xff183139;
    private int MUTED = 0xff40575d;
    private int TEAL = 0xff075d55;
    private int PALE_TEAL = 0xffc9ded4;
    private int SURFACE;
    private boolean dark;
    private LinearLayout root;
    private boolean reauthPending;
    private int deferredRequest = -1;
    private int deferredResult;
    private Intent deferredData;
    private static final int REAUTH = 100;
    private LinearLayout entries;
    private ScrollView contentScroll;
    private final EnumMap<Screen, LinearLayout> navigationItems = new EnumMap<>(Screen.class);
    private Button importButton;
    private Button automaticButton;
    private Button refreshButton;
    private boolean importing;
    private boolean fileBusy;
    private boolean pendingRefresh;
    private AlertDialog progressDialog;
    private boolean useNepali = true;
    private boolean showDashboardUsd = true;
    private TransactionHandling transactionHandling = TransactionHandling.RECORDS_ONLY;
    private boolean dashboardAllAccounts = true;
    private boolean dashboardUnassigned;
    private final Set<Long> dashboardAccounts = new HashSet<>();
    private boolean recordsAllAccounts = true;
    private boolean recordsUnassigned;
    private final Set<Long> recordsAccounts = new HashSet<>();
    private final Set<String> collapsedSettingsGroups = new HashSet<>(java.util.Arrays.asList(
            "Security", "Backup & restore", "Spreadsheets", "Danger zone", "About"));
    private boolean incomeCategoriesSelected = true;
    private boolean depositRuleSelected = true;
    private Screen screen = Screen.DASHBOARD;
    private long selectedLoanId;
    private boolean loansFromDashboard;
    private long selectedAccountId;
    private boolean accountTransactionsExpanded;
    private AccountEditor accountEditor;
    private AccountDraft accountDraft;
    private DashboardRange.Period dashboardPeriod = DashboardRange.Period.DAYS_30;
    private String chartCurrency = "NPR";
    private String categoryChartCurrency = "NPR";
    private boolean categoryChartIncome = true;
    private LocalDate customStart = LocalDate.now().minusDays(29);
    private LocalDate customEnd = LocalDate.now();
    private DashboardRange.Period recordsPeriod = DashboardRange.Period.DAYS_30;
    private LedgerDatabase.RecordFilter recordsFilter = LedgerDatabase.RecordFilter.ALL;
    private String recordsSearch = "";
    private long recordsAmountMinimum = -1;
    private long recordsAmountMaximum = -1;
    private RuleEditor depositRuleEditor;
    private RuleEditor withdrawalRuleEditor;
    private RuleDraft depositRuleDraft;
    private RuleDraft withdrawalRuleDraft;
    private LocalDate recordsStart = LocalDate.now().minusDays(29);
    private LocalDate recordsEnd = LocalDate.now();
    private final Runnable ledgerChanged = () -> {
        if (screen == Screen.TRANSACTIONS || screen == Screen.DASHBOARD || screen == Screen.SETTINGS) {
            int scrollY = contentScroll.getScrollY();
            refreshEntries();
            contentScroll.post(() -> contentScroll.scrollTo(0, scrollY));
        }
    };
    private static final DashboardRange.Period[] RECORD_PERIODS = {
            DashboardRange.Period.DAYS_30, DashboardRange.Period.DAYS_90, DashboardRange.Period.DAYS_120,
            DashboardRange.Period.YEAR, DashboardRange.Period.CUSTOM, DashboardRange.Period.ALL
    };
    private static final DashboardRange.Period[] DASHBOARD_PERIODS = {
            DashboardRange.Period.ALL, DashboardRange.Period.WEEK, DashboardRange.Period.MONTH,
            DashboardRange.Period.LAST_MONTH, DashboardRange.Period.YEAR, DashboardRange.Period.DAYS_15,
            DashboardRange.Period.DAYS_30, DashboardRange.Period.DAYS_60, DashboardRange.Period.DAYS_90,
            DashboardRange.Period.DAYS_120, DashboardRange.Period.CUSTOM
    };

    private enum Screen { DASHBOARD, TRANSACTIONS, ACCOUNTS, ACCOUNT_DETAIL,
        LOANS, LOAN_DETAIL, SETTINGS, SECURITY, ABOUT, CATEGORIES, CATEGORY_RULES }

    @Override public void onCreate(Bundle state) {
        AppTheme.apply(this);
        super.onCreate(state);
        LocalAccount localAccount = new LocalAccount(this);
        if (!LocalAccount.isUnlocked() && localAccount.canResumeSession()) LocalAccount.unlock();
        if (!LocalAccount.isUnlocked()) {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }
        dark = AppTheme.dark(this);
        if (dark) {
            BACKGROUND = 0xff111c20;
            INK = 0xffe6f1ef;
            MUTED = 0xffb9cccc;
            TEAL = 0xff70d5be;
            PALE_TEAL = 0xff23463f;
            SURFACE = 0xff192a2f;
        } else {
            BACKGROUND = getColor(R.color.light_background);
            SURFACE = getColor(R.color.light_surface);
        }
        Privacy.apply(this);
        if (state != null) {
            reauthPending = state.getBoolean("reauth_pending", false);
            deferredRequest = state.getInt("deferred_request", -1);
            deferredResult = state.getInt("deferred_result");
            deferredData = state.getParcelable("deferred_data");
            incomeCategoriesSelected = state.getBoolean("income_categories_selected", true);
            depositRuleSelected = state.getBoolean("deposit_rule_selected", true);
            pendingRefresh = state.getBoolean("pending_sms_refresh", false);
            if (state.getBoolean("settings_screen", false)) screen = Screen.SETTINGS;
            if (state.getBoolean("security_screen", false)) screen = Screen.SECURITY;
            if (state.getBoolean("about_screen", false)) screen = Screen.ABOUT;
            if (state.getBoolean("records_screen", false)) screen = Screen.TRANSACTIONS;
            if (state.getBoolean("categories_screen", false)) screen = Screen.CATEGORIES;
            if (state.getBoolean("category_rules_screen", false)) screen = Screen.CATEGORY_RULES;
            if (state.getBoolean("account_detail_screen", false)) screen = Screen.ACCOUNT_DETAIL;
            if (state.getBoolean("account_transactions_screen", false)) screen = Screen.ACCOUNT_DETAIL;
            if (state.getBoolean("loans_screen", false)) screen = Screen.LOANS;
            if (state.getBoolean("loan_detail_screen", false)) screen = Screen.LOAN_DETAIL;
            selectedLoanId = state.getLong("selected_loan_id");
            loansFromDashboard = state.getBoolean("loans_from_dashboard", false);
            selectedAccountId = state.getLong("selected_account_id");
            accountTransactionsExpanded = state.getBoolean("account_transactions_expanded", false);
            if (state.containsKey("account_draft_name")) {
                accountDraft = new AccountDraft();
                accountDraft.name = state.getString("account_draft_name", "");
                accountDraft.kind = state.getString("account_draft_kind", "bank");
                accountDraft.identifier = state.getString("account_draft_identifier", "");
                accountDraft.importEnabled = state.getBoolean("account_draft_import", true);
                accountDraft.deleteRecords = state.getBoolean("account_draft_delete", false);
            }
            dashboardPeriod = DashboardRange.Period.valueOf(state.getString("dashboard_period", "DAYS_30"));
            chartCurrency = state.getString("dashboard_chart_currency", "NPR");
            categoryChartCurrency = state.getString("category_chart_currency", "NPR");
            categoryChartIncome = state.getBoolean("category_chart_income", true);
            customStart = LocalDate.parse(state.getString("dashboard_start", customStart.toString()));
            customEnd = LocalDate.parse(state.getString("dashboard_end", customEnd.toString()));
            recordsPeriod = DashboardRange.Period.valueOf(state.getString("records_period", "DAYS_30"));
            recordsFilter = LedgerDatabase.RecordFilter.valueOf(state.getString("records_filter",
                    state.getBoolean("records_uncategorized_only", false) ? "UNCATEGORIZED" : "ALL"));
            recordsSearch = state.getString("records_search", "");
            recordsAmountMinimum = state.getLong("records_amount_minimum", -1);
            recordsAmountMaximum = state.getLong("records_amount_maximum", -1);
            dashboardAllAccounts = state.getBoolean("dashboard_all_accounts", true);
            dashboardUnassigned = state.getBoolean("dashboard_unassigned", false);
            restoreAccountIds(dashboardAccounts, state.getLongArray("dashboard_accounts"));
            recordsAllAccounts = state.getBoolean("records_all_accounts", true);
            recordsUnassigned = state.getBoolean("records_unassigned", false);
            restoreAccountIds(recordsAccounts, state.getLongArray("records_accounts"));
            ArrayList<String> collapsed = state.getStringArrayList("collapsed_settings_groups");
            if (collapsed != null) {
                collapsedSettingsGroups.clear();
                collapsedSettingsGroups.addAll(collapsed);
            }
            recordsStart = LocalDate.parse(state.getString("records_start", recordsStart.toString()));
            recordsEnd = LocalDate.parse(state.getString("records_end", recordsEnd.toString()));
            if (state.containsKey("deposit_rule_enabled")) {
                depositRuleDraft = readRuleDraft(state, "deposit_rule_");
                withdrawalRuleDraft = readRuleDraft(state, "withdrawal_rule_");
            }
        }
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BACKGROUND);
        AppTheme.systemBars(this);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (android.os.Build.VERSION.SDK_INT >= 35) {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            }
            return insets;
        });
        setContentView(root);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(20), dp(12), dp(20), dp(12));
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.ic_brand);
        mark.setContentDescription(getString(R.string.app_logo_description));
        header.addView(mark, new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.VERTICAL);
        brand.setPadding(dp(11), 0, 0, 0);
        TextView title = bold(getString(R.string.app_name), 18, INK);
        brand.addView(title);
        brand.addView(colored(getString(R.string.app_tagline), 10, MUTED));
        header.addView(brand, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        root.addView(header);
        importButton = actionButton("Import messages", true);
        importButton.setOnClickListener(v -> explainImport(false));

        automaticButton = actionButton("", false);
        automaticButton.setOnClickListener(v -> toggleAutomatic());

        refreshButton = actionButton("Refresh SMS", false);
        refreshButton.setOnClickListener(v -> {
            if (checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) {
                beginScan(true);
            } else {
                explainImport(true);
            }
        });

        contentScroll = new ScrollView(this);
        contentScroll.setFillViewport(true);
        contentScroll.setClipToPadding(false);
        entries = new LinearLayout(this);
        entries.setOrientation(LinearLayout.VERTICAL);
        entries.setPadding(dp(20), dp(8), dp(20), dp(24));
        contentScroll.addView(entries);
        root.addView(contentScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout navigation = new LinearLayout(this);
        navigation.setBackgroundColor(SURFACE);
        navigation.setPadding(dp(10), dp(6), dp(10), dp(6));
        for (Screen destination : new Screen[]{Screen.DASHBOARD, Screen.TRANSACTIONS, Screen.SETTINGS}) {
            LinearLayout tab = new LinearLayout(this);
            tab.setOrientation(LinearLayout.VERTICAL);
            tab.setGravity(Gravity.CENTER);
            tab.setFocusable(true);
            String label = destination == Screen.DASHBOARD ? "Home" :
                    destination == Screen.TRANSACTIONS ? "Transactions" : "Settings";
            tab.setContentDescription(label);
            ImageView icon = new ImageView(this);
            icon.setImageResource(destination == Screen.DASHBOARD ? R.drawable.ic_dashboard :
                    destination == Screen.TRANSACTIONS ? R.drawable.ic_records : R.drawable.ic_settings);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            tab.addView(icon, new LinearLayout.LayoutParams(dp(20), dp(20)));
            TextView labelView = colored(label, 11, MUTED);
            labelView.setGravity(Gravity.CENTER);
            labelView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            tab.addView(labelView);
            tab.setOnClickListener(v -> {
                screen = destination;
                contentScroll.scrollTo(0, 0);
                refreshEntries();
            });
            navigationItems.put(destination, tab);
            navigation.addView(tab, new LinearLayout.LayoutParams(0, dp(58), 1));
        }
        root.addView(navigation);
        updateNavigation();
    }

    private void updateNavigation() {
        for (Screen destination : Screen.values()) {
            LinearLayout tab = navigationItems.get(destination);
            if (tab == null) continue;
            boolean selected = destination == screen || (destination == Screen.SETTINGS &&
                    (screen == Screen.ACCOUNTS || screen == Screen.ACCOUNT_DETAIL || screen == Screen.LOANS ||
                            screen == Screen.LOAN_DETAIL || screen == Screen.SECURITY || screen == Screen.ABOUT ||
                            screen == Screen.CATEGORIES || screen == Screen.CATEGORY_RULES));
            tab.setBackground(rounded(selected ? PALE_TEAL : SURFACE, 14));
            ((ImageView) tab.getChildAt(0)).setColorFilter(selected ? TEAL : MUTED);
            TextView label = (TextView) tab.getChildAt(1);
            label.setTextColor(selected ? TEAL : MUTED);
            label.setTypeface(Typeface.DEFAULT, selected ? Typeface.BOLD : Typeface.NORMAL);
            tab.setSelected(selected);
        }
    }

    @Override protected void onStart() {
        super.onStart();
        if (root != null && !LocalAccount.isUnlocked() && !reauthPending) {
            root.setVisibility(View.INVISIBLE);
            reauthPending = true;
            Intent login = new Intent(this, LoginActivity.class);
            login.putExtra("reauth", true);
            startActivityForResult(login, REAUTH);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (root == null || !LocalAccount.isUnlocked()) return;
        root.setVisibility(View.VISIBLE);
        LedgerChanges.addListener(ledgerChanged);
        updateAutomaticButton();
        if (automaticEnabled()) scheduleAutomaticScan();
        refreshEntries();
    }

    @Override protected void onPause() {
        LedgerChanges.removeListener(ledgerChanged);
        super.onPause();
    }

    @Override protected void onStop() {
        if (root != null && !isChangingConfigurations() &&
                !new LocalAccount(this).lockMode().equals("none")) {
            LocalAccount.lock();
            root.setVisibility(View.INVISIBLE);
        }
        super.onStop();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("reauth_pending", reauthPending);
        state.putInt("deferred_request", deferredRequest);
        state.putInt("deferred_result", deferredResult);
        state.putParcelable("deferred_data", deferredData);
        state.putBoolean("income_categories_selected", incomeCategoriesSelected);
        state.putBoolean("deposit_rule_selected", depositRuleSelected);
        state.putBoolean("pending_sms_refresh", pendingRefresh);
        state.putBoolean("categories_screen", screen == Screen.CATEGORIES);
        state.putBoolean("category_rules_screen", screen == Screen.CATEGORY_RULES);
        state.putBoolean("settings_screen", screen == Screen.SETTINGS);
        state.putBoolean("security_screen", screen == Screen.SECURITY);
        state.putBoolean("about_screen", screen == Screen.ABOUT);
        state.putBoolean("records_screen", screen == Screen.TRANSACTIONS);
        state.putBoolean("account_detail_screen", screen == Screen.ACCOUNT_DETAIL);
        state.putBoolean("loans_screen", screen == Screen.LOANS);
        state.putBoolean("loan_detail_screen", screen == Screen.LOAN_DETAIL);
        state.putLong("selected_loan_id", selectedLoanId);
        state.putBoolean("loans_from_dashboard", loansFromDashboard);
        state.putLong("selected_account_id", selectedAccountId);
        state.putBoolean("account_transactions_expanded", accountTransactionsExpanded);
        if (screen == Screen.ACCOUNT_DETAIL && accountEditor != null) {
            AccountDraft draft = accountEditor.snapshot();
            state.putString("account_draft_name", draft.name);
            state.putString("account_draft_kind", draft.kind);
            state.putString("account_draft_identifier", draft.identifier);
            state.putBoolean("account_draft_import", draft.importEnabled);
            state.putBoolean("account_draft_delete", draft.deleteRecords);
        }
        state.putString("dashboard_period", dashboardPeriod.name());
        state.putString("dashboard_chart_currency", chartCurrency);
        state.putString("category_chart_currency", categoryChartCurrency);
        state.putBoolean("category_chart_income", categoryChartIncome);
        state.putString("dashboard_start", customStart.toString());
        state.putString("dashboard_end", customEnd.toString());
        state.putString("records_period", recordsPeriod.name());
        state.putString("records_filter", recordsFilter.name());
        state.putString("records_search", recordsSearch);
        state.putLong("records_amount_minimum", recordsAmountMinimum);
        state.putLong("records_amount_maximum", recordsAmountMaximum);
        state.putBoolean("dashboard_all_accounts", dashboardAllAccounts);
        state.putBoolean("dashboard_unassigned", dashboardUnassigned);
        state.putLongArray("dashboard_accounts", saveAccountIds(dashboardAccounts));
        state.putBoolean("records_all_accounts", recordsAllAccounts);
        state.putBoolean("records_unassigned", recordsUnassigned);
        state.putLongArray("records_accounts", saveAccountIds(recordsAccounts));
        state.putStringArrayList("collapsed_settings_groups", new ArrayList<>(collapsedSettingsGroups));
        state.putString("records_start", recordsStart.toString());
        state.putString("records_end", recordsEnd.toString());
        if (screen == Screen.CATEGORY_RULES && depositRuleEditor != null && withdrawalRuleEditor != null) {
            writeRuleDraft(state, "deposit_rule_", depositRuleEditor.snapshot());
            writeRuleDraft(state, "withdrawal_rule_", withdrawalRuleEditor.snapshot());
        }
        super.onSaveInstanceState(state);
    }

    @Override protected void onDestroy() {
        if (progressDialog != null) progressDialog.dismiss();
        super.onDestroy();
    }

    private void explainImport(boolean refresh) {
        new AlertDialog.Builder(this)
                .setTitle("Import transaction SMS")
                .setMessage("Allow SMS access to scan your inbox for deposit, withdrawal, credited, debited, Cr by and Dr by keywords. " +
                        "Matching transactions are marked for inclusion by default. Those with unclear details " +
                        "need review before they can affect totals. " +
                        "Messages allowed by your account import settings are saved on this device; " +
                        "no messages are sent to a server.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Continue", (dialog, which) -> {
                    if (checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) {
                        beginScan(refresh);
                    } else {
                        pendingRefresh = refresh;
                        requestPermissions(new String[]{Manifest.permission.READ_SMS}, IMPORT_PERMISSION);
                    }
                }).show();
    }

    private void toggleAutomatic() {
        if (automaticEnabled()) {
            getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("automatic", false).apply();
            SmsRefreshJob.cancel(this);
            updateAutomaticButton();
            refreshEntries();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Automatically record new SMS")
                .setMessage("Allow incoming SMS access to save messages containing deposit, withdrawal, credited, debited, Cr by or Dr by keywords on this device, " +
                        "subject to your account import settings, even when the app is closed. Transactions are marked " +
                        "for inclusion by default; unclear details must be reviewed before they affect totals. " +
                        "A background inbox scan also checks the last month when inbox access is granted. " +
                        "Other messages are not saved by this app.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Continue", (dialog, which) -> {
                    if (checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED) {
                        enableAutomatic();
                    } else {
                        requestPermissions(new String[]{Manifest.permission.RECEIVE_SMS}, RECEIVE_PERMISSION);
                    }
                }).show();
    }

    private boolean automaticEnabled() {
        return getSharedPreferences("settings", MODE_PRIVATE).getBoolean("automatic", false);
    }

    private void enableAutomatic() {
        getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("automatic", true).apply();
        updateAutomaticButton();
        scheduleAutomaticScan();
        refreshEntries();
    }

    private void scheduleAutomaticScan() {
        try {
            if (!SmsRefreshJob.schedule(this) &&
                    checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) {
                android.util.Log.e("SmsLedger", "Could not schedule automatic SMS scans.");
                Toast.makeText(this, "Could not schedule automatic SMS scans.", Toast.LENGTH_LONG).show();
            }
        } catch (RuntimeException e) {
            android.util.Log.e("SmsLedger", "Could not schedule automatic SMS scans", e);
            Toast.makeText(this, "Could not schedule automatic SMS scans.", Toast.LENGTH_LONG).show();
        }
    }

    private void updateAutomaticButton() {
        boolean enabled = automaticEnabled();
        if (enabled && checkSelfPermission(Manifest.permission.RECEIVE_SMS) != PackageManager.PERMISSION_GRANTED) {
            getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("automatic", false).apply();
            SmsRefreshJob.cancel(this);
            enabled = false;
        }
        automaticButton.setText(enabled ? "Auto SMS: On" : "Auto SMS: Off");
        automaticButton.setContentDescription(enabled ?
                "Automatic SMS is on. Tap to turn off." : "Automatic SMS is off. Tap to enable.");
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (results.length == 0 || results[0] != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "SMS permission was not granted.", Toast.LENGTH_LONG).show();
            return;
        }
        if (requestCode == IMPORT_PERMISSION) {
            if (automaticEnabled()) scheduleAutomaticScan();
            beginScan(pendingRefresh);
        }
        if (requestCode == RECEIVE_PERMISSION) enableAutomatic();
    }

    private void beginScan(boolean refresh) {
        if (importing || fileBusy) {
            Toast.makeText(this, "Wait for the current operation to finish.", Toast.LENGTH_LONG).show();
            return;
        }
        android.content.SharedPreferences settings = getSharedPreferences("settings", MODE_PRIVATE);
        String selection = settings.getString("sms_lookback", "ALL");
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone);
        Long since = null;
        if (refresh && automaticEnabled()) {
            since = SmsScan.automaticStart(this);
        } else if ("CUSTOM".equals(selection)) {
            String saved = settings.getString("sms_custom_start", null);
            if (saved == null) {
                Toast.makeText(this, "Choose a custom start date first.", Toast.LENGTH_LONG).show();
                return;
            }
            LocalDate date = LocalDate.parse(saved);
            if (date.isAfter(today)) {
                Toast.makeText(this, "The start date cannot be in the future.", Toast.LENGTH_LONG).show();
                return;
            }
            since = SmsScan.startOfDay(date, zone);
        } else if ("THREE_MONTHS".equals(selection)) {
            since = SmsScan.startOfDay(today.minusMonths(3), zone);
        } else if ("SIX_MONTHS".equals(selection)) {
            since = SmsScan.startOfDay(today.minusMonths(6), zone);
        } else if ("ONE_YEAR".equals(selection)) {
            since = SmsScan.startOfDay(today.minusYears(1), zone);
        }
        final Long start = since;
        if (!refresh && "CUSTOM".equals(selection)) {
            String date = CalendarDates.dateLabel(LocalDate.parse(settings.getString("sms_custom_start", "")), useNepali);
            new AlertDialog.Builder(this).setTitle("Remove older transactions?")
                    .setMessage("Permanently remove all ledger transactions before " + date +
                            ", including spreadsheet records, then import SMS from that date onward? " +
                            "Accounts and loans are kept, but totals and loan balances can change. " +
                            "Older records will be removed even if no SMS are found. Reopen settled loans first. " +
                            "Create a backup if needed. SMS on your phone are not deleted.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Remove and import", (dialog, which) -> importMessages(start, true))
                    .show();
        } else {
            importMessages(start, false);
        }
    }

    private void importMessages(Long since, boolean removeOlder) {
        if (importing || fileBusy) {
            Toast.makeText(this, "Wait for the current operation to finish.", Toast.LENGTH_LONG).show();
            return;
        }
        setImportBusy(true);
        Context app = getApplicationContext();
        new Thread(() -> {
            SmsScan.Result scan = null;
            String error = null;
            try {
                scan = SmsScan.run(app, since, removeOlder, false, new java.util.concurrent.atomic.AtomicBoolean());
            } catch (RuntimeException e) {
                android.util.Log.e("SmsLedger", "SMS import failed", e);
                error = e instanceof IllegalStateException ? e.getMessage() :
                        "Import failed. Check SMS permission and try again.";
                if (!app.getSharedPreferences("settings", MODE_PRIVATE).edit()
                        .putString("last_sms_scan", "Last scan failed: " + error).commit()) {
                    android.util.Log.e("SmsLedger", "Could not save SMS scan failure.");
                }
            }
            final SmsScan.Result result = scan;
            final String message = error;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    LedgerChanges.notifyChanged();
                    return;
                }
                setImportBusy(false);
                if (message != null) {
                    new AlertDialog.Builder(this).setTitle("Import error")
                            .setMessage(message).setPositiveButton("OK", null).show();
                } else {
                    AlertDialog.Builder resultDialog = new AlertDialog.Builder(this).setTitle("Import complete")
                            .setMessage(result.summary() + "\n\n" +
                                    "Skipped messages remain in your inbox and can be imported later." +
                                    (result.recognizable > 0 ? "\n\n" + result.recognizable +
                                            " previously imported unassigned records have recognizable accounts. " +
                                            "Link them and create missing account profiles?" : ""));
                    if (result.recognizable > 0) {
                        resultDialog.setNegativeButton("Not now", null)
                                .setPositiveButton("Link records", (dialog, which) -> linkRecognizedAccounts());
                    } else {
                        resultDialog.setPositiveButton("OK", null);
                    }
                    resultDialog.show();
                }
                refreshEntries();
            });
        }).start();
    }

    private void setImportBusy(boolean busy) {
        importing = busy;
        importButton.setEnabled(!busy);
        importButton.setText(busy ? "Importing..." : "Import messages");
        refreshButton.setEnabled(!busy);
        refreshButton.setText(busy ? "Refreshing..." : "Refresh SMS");
    }

    private void linkRecognizedAccounts() {
        if (importing) return;
        setImportBusy(true);
        Context app = getApplicationContext();
        new Thread(() -> {
            int linked = 0;
            boolean failed = false;
            try (LedgerDatabase database = new LedgerDatabase(app)) {
                linked = database.recognizeUnassignedAccounts(true);
            } catch (RuntimeException e) {
                android.util.Log.e("SmsLedger", "Could not link recognized accounts", e);
                failed = true;
            }
            final int count = linked;
            final boolean error = failed;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    LedgerChanges.notifyChanged();
                    return;
                }
                setImportBusy(false);
                if (error) {
                    new AlertDialog.Builder(this).setTitle("Account linking failed")
                            .setMessage("No records were linked. Please try again.")
                            .setPositiveButton("OK", null).show();
                } else {
                    Toast.makeText(this, "Linked " + count + " records to accounts.", Toast.LENGTH_LONG).show();
                }
                refreshEntries();
            });
        }).start();
    }

    private void refreshEntries() {
        if (screen == Screen.ACCOUNT_DETAIL && accountEditor != null) {
            accountDraft = accountEditor.snapshot();
        }
        accountEditor = null;
        if (screen == Screen.CATEGORY_RULES) {
            if (depositRuleEditor != null) depositRuleDraft = depositRuleEditor.snapshot();
            if (withdrawalRuleEditor != null) withdrawalRuleDraft = withdrawalRuleEditor.snapshot();
        } else {
            depositRuleDraft = withdrawalRuleDraft = null;
        }
        depositRuleEditor = withdrawalRuleEditor = null;
        entries.removeAllViews();
        updateNavigation();
        try (LedgerDatabase database = new LedgerDatabase(this)) {
            useNepali = database.useNepaliDates();
            showDashboardUsd = database.showDashboardUsd();
            transactionHandling = database.transactionHandling();
            ZoneId zone = ZoneId.systemDefault();
            LocalDate today = LocalDate.now(zone);
            DashboardRange selectedRange = null;
            if (screen == Screen.TRANSACTIONS) {
                selectedRange = DashboardRange.forPeriod(recordsPeriod, today, recordsStart, recordsEnd);
            } else if (screen == Screen.DASHBOARD) {
                selectedRange = DashboardRange.forPeriod(dashboardPeriod, today, customStart, customEnd);
            }
            List<LedgerDatabase.Entry> records = selectedRange == null ? database.entries()
                    : database.entries(selectedRange, zone,
                            screen == Screen.TRANSACTIONS ? recordsFilter : LedgerDatabase.RecordFilter.ALL);
            List<LedgerDatabase.Loan> loans = database.loans();
            if (screen == Screen.DASHBOARD) {
                List<LedgerDatabase.Account> accounts = database.accounts();
                retainExistingAccounts(dashboardAccounts, accounts);
                MonthlyActivity history = MonthlyActivity.forDate(today, useNepali);
                records = filterAccounts(records, dashboardAllAccounts, dashboardAccounts, dashboardUnassigned);
                history.addAll(filterAccounts(database.entries(new DashboardRange(history.months.get(0).start, today), zone),
                        dashboardAllAccounts, dashboardAccounts, dashboardUnassigned), zone);
                LoanOverview loanOverview = LoanOverview.from(loans,
                        database.entries(null, zone, LedgerDatabase.RecordFilter.LOAN), database.loanAdjustments());
                renderDashboard(records, loans, selectedRange, history, loanOverview, accounts);
                return;
            }
            if (screen == Screen.LOANS) {
                renderLoans(records, loans, database.loanAdjustments());
                return;
            }
            if (screen == Screen.LOAN_DETAIL) {
                renderLoanDetail(records, loans, database.loanAdjustments());
                return;
            }
            if (screen == Screen.ACCOUNTS) {
                renderAccounts(database.accounts(), records);
                return;
            }
            if (screen == Screen.ACCOUNT_DETAIL) {
                renderAccount(database.accounts(), records, loans);
                return;
            }
            if (screen == Screen.SETTINGS) {
                renderSettings(records);
                return;
            }
            if (screen == Screen.SECURITY) {
                renderSecurity();
                return;
            }
            if (screen == Screen.ABOUT) {
                renderAbout();
                return;
            }
            if (screen == Screen.CATEGORIES) {
                renderCategories(database);
                return;
            }
            if (screen == Screen.CATEGORY_RULES) {
                renderCategoryRules(database);
                return;
            }
            List<LedgerDatabase.Account> accounts = database.accounts();
            retainExistingAccounts(recordsAccounts, accounts);
            records = filterAccounts(records, recordsAllAccounts, recordsAccounts, recordsUnassigned);
            if (transactionHandling == TransactionHandling.HIDDEN) {
                List<LedgerDatabase.Entry> visible = new ArrayList<>();
                for (LedgerDatabase.Entry record : records) if (record.included) visible.add(record);
                records = visible;
            }
            final List<LedgerDatabase.Entry> filteredRecords = records;
            TransactionSearch search = new TransactionSearch(accounts, loans);
            boolean emptyLedger = !database.hasEntries();
            LinearLayout searchBar = new LinearLayout(this);
            searchBar.setGravity(Gravity.CENTER_VERTICAL);
            searchBar.setPadding(dp(14), 0, dp(12), 0);
            searchBar.setMinimumHeight(dp(52));
            GradientDrawable searchBackground = rounded(SURFACE, 12);
            searchBackground.setStroke(dp(1), dark ? 0xff385158 : getColor(R.color.light_outline));
            searchBar.setBackground(searchBackground);
            ImageView searchIcon = new ImageView(this);
            searchIcon.setImageResource(R.drawable.ic_search);
            searchIcon.setColorFilter(MUTED);
            searchIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(20), dp(20));
            iconParams.setMargins(0, 0, dp(10), 0);
            searchBar.addView(searchIcon, iconParams);
            EditText searchInput = new EditText(this);
            searchInput.setSingleLine(true);
            searchInput.setHint("Search transactions or remarks");
            searchInput.setContentDescription("Search transactions");
            searchInput.setTextSize(15);
            searchInput.setTextColor(INK);
            searchInput.setHintTextColor(MUTED);
            searchInput.setBackgroundColor(Color.TRANSPARENT);
            searchInput.setPadding(0, 0, 0, 0);
            searchInput.setMinimumHeight(dp(48));
            searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            searchInput.setText(recordsSearch);
            searchBar.addView(searchInput, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            entries.addView(searchBar, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            gap(entries, 10);
            LinearLayout activeFilters = new LinearLayout(this);
            activeFilters.setOrientation(LinearLayout.VERTICAL);
            entries.addView(activeFilters);
            renderActiveRecordFilters(activeFilters, searchInput);
            entries.addView(colored("Checked: standard calculations. Unchecked: follow Transaction handling in Settings.",
                    12, MUTED));
            gap(entries, 8);
            renderRecordsFilters(selectedRange);
            gap(entries, 8);
            LinearLayout results = new LinearLayout(this);
            results.setOrientation(LinearLayout.VERTICAL);
            entries.addView(results);
            renderTransactionResults(results, search.filter(filteredRecords, recordsSearch,
                    recordsAmountMinimum, recordsAmountMaximum), loans, emptyLedger);
            searchInput.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                    recordsSearch = s.toString();
                    renderActiveRecordFilters(activeFilters, searchInput);
                    renderTransactionResults(results, search.filter(filteredRecords, recordsSearch,
                            recordsAmountMinimum, recordsAmountMaximum), loans, emptyLedger);
                }
                @Override public void afterTextChanged(Editable s) {}
            });
        } catch (RuntimeException e) {
            android.util.Log.e("SmsLedger", "Could not load records", e);
            entries.addView(text("Could not load records. Restart the app and try again.", 16));
        }
    }

    private void renderTransactionResults(LinearLayout results, List<LedgerDatabase.Entry> records,
                                          List<LedgerDatabase.Loan> loans, boolean emptyLedger) {
        results.removeAllViews();
        if (records.isEmpty()) {
            boolean searching = !recordsSearch.trim().isEmpty() ||
                    recordsAmountMinimum >= 0 || recordsAmountMaximum >= 0;
            boolean hasFilters = searching || recordsPeriod != DashboardRange.Period.DAYS_30 ||
                    recordsFilter != LedgerDatabase.RecordFilter.ALL || !recordsAllAccounts;
            LinearLayout empty = emptyCard(emptyLedger && !searching ? "No transactions yet" : "No matching transactions",
                    emptyLedger && !searching ? "Import your messages or turn on automatic SMS to get started." :
                            "Try another filter or date. Settings may also hide some transactions.");
            Button action = actionButton(emptyLedger && !searching ? "Open SMS import" :
                    hasFilters ? "Clear filters" : "Show all dates", false);
            action.setOnClickListener(v -> {
                if (emptyLedger && !searching) {
                    collapsedSettingsGroups.remove("SMS import");
                    navigate(Screen.SETTINGS);
                } else if (!hasFilters) {
                    recordsPeriod = DashboardRange.Period.ALL;
                    refreshEntries();
                } else {
                    recordsSearch = "";
                    recordsAmountMinimum = recordsAmountMaximum = -1;
                    recordsPeriod = DashboardRange.Period.DAYS_30;
                    recordsFilter = LedgerDatabase.RecordFilter.ALL;
                    recordsAllAccounts = true;
                    recordsAccounts.clear();
                    recordsUnassigned = false;
                    refreshEntries();
                }
            });
            gap(empty, 12);
            empty.addView(action, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)));
            results.addView(empty);
            if (emptyLedger && !searching && recordsFilter == LedgerDatabase.RecordFilter.ALL &&
                    recordsPeriod == DashboardRange.Period.DAYS_30) {
                gap(results, 20);
                results.addView(bold("Example transactions", 17, INK));
                gap(results, 5);
                results.addView(colored("Preview only. This is not saved or included in totals.", 12, MUTED));
                gap(results, 10);
                renderStatementSections(sampleRecords(), loans, true, results);
            }
            return;
        }
        results.addView(bold("Messages in this period", 17, INK));
        gap(results, 10);
        renderStatementSections(records, loans, false, results);
    }

    private List<LedgerDatabase.Entry> sampleRecords() {
        ZoneId zone = ZoneId.systemDefault();
        java.time.LocalDate today = java.time.LocalDate.now(zone);
        long now = System.currentTimeMillis();
        long dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli();
        long earlier = Math.max(dayStart, now - 3600000L);
        long yesterday = today.minusDays(1).atTime(12, 0).atZone(zone).toInstant().toEpochMilli();
        List<LedgerDatabase.Entry> samples = new ArrayList<>();
        samples.add(new LedgerDatabase.Entry(-1, "1111#####2222", false, 10000,
                "sent to XYZ", "Transfer", now,
                "Dear customer, your 1111#####2222 has been withdrawn by NRs 100.00.\n" +
                        "Remark: sent to XYZ", true, false, null, null));
        samples.add(new LedgerDatabase.Entry(-2, "1111#####2222", true, 850000,
                "salary", "Income", earlier,
                "Dear customer, your 1111#####2222 has been deposited by NRs 8,500.00.\n" +
                        "Remark: salary", true, false, null, null));
        samples.add(new LedgerDatabase.Entry(-3, "1111#####2222", false, 45000,
                "groceries", "Shopping", yesterday,
                "Dear customer, your 1111#####2222 has been withdrawn by NRs 450.00.\n" +
                        "Remark: groceries", true, false, null, null));
        return samples;
    }

    private void renderStatementSections(List<LedgerDatabase.Entry> records,
                                         List<LedgerDatabase.Loan> loans, boolean sample) {
        renderStatementSections(records, loans, sample, entries);
    }

    private void renderStatementSections(List<LedgerDatabase.Entry> records,
                                         List<LedgerDatabase.Loan> loans, boolean sample,
                                         LinearLayout target) {
        DateFormat adFormat = DateFormat.getDateInstance(DateFormat.MEDIUM);
        for (StatementSections.Section section : StatementSections.group(records, ZoneId.systemDefault())) {
            LinearLayout header = new LinearLayout(this);
            header.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout dates = new LinearLayout(this);
            dates.setOrientation(LinearLayout.VERTICAL);
            String bs = CalendarDates.supportsNepali(section.date)
                    ? CalendarDates.dateLabel(section.date, true) : "BS unavailable";
            String ad = adFormat.format(new Date(section.records.get(0).timestamp)) + " AD";
            dates.addView(bold(useNepali ? bs : ad, 14, INK));
            dates.addView(colored(useNepali ? ad : bs, 11, MUTED));
            header.addView(dates, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            int count = section.records.size();
            header.addView(colored(count + (count == 1 ? " record" : " records"), 12, MUTED));
            target.addView(header);
            gap(target, 8);
            LinearLayout group = card();
            group.setPadding(0, 0, 0, 0);
            for (int i = 0; i < section.records.size(); i++) {
                LedgerDatabase.Entry record = section.records.get(i);
                group.addView(transactionCard(record, loanLabel(record, loans), true, sample));
                if (i < section.records.size() - 1) addDivider(group);
            }
            target.addView(group);
            gap(target, 12);
        }
    }

    private String loanLabel(LedgerDatabase.Entry record, List<LedgerDatabase.Loan> loans) {
        if (record.loanId != null) {
            for (LedgerDatabase.Loan loan : loans) {
                if (record.loanId == loan.id) return loan.label();
            }
        }
        return null;
    }

    private String recordDate(LedgerDatabase.Entry record, boolean grouped) {
        Date date = new Date(record.timestamp);
        String time = DateFormat.getTimeInstance(DateFormat.SHORT).format(date);
        if (grouped) return time;
        java.time.LocalDate localDate = CalendarDates.localDate(record.timestamp, ZoneId.systemDefault());
        return CalendarDates.dateLabel(localDate, useNepali) + " " + time;
    }

    private LinearLayout transactionCard(LedgerDatabase.Entry record, String loanLabel,
                                         boolean grouped, boolean sample) {
        String amount = record.paisa > 0
                ? String.format(Locale.US, "%s %d.%02d", record.currency, record.paisa / 100, record.paisa % 100)
                : "Amount unknown";
        String direction = !record.directionKnown ? "Direction not identified"
                : record.deposit ? "Deposit" : "Withdrawal";
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.setMinimumHeight(dp(64));
        Integer highlight = record.loanId != null && record.loanColor != null ? record.loanColor : record.categoryColor;
        GradientDrawable background = rounded(highlight == null ? SURFACE :
                dark ? darkCategoryBackground(highlight) : CategoryColors.background(highlight, SURFACE), 12);
        if (highlight != null) background.setStroke(dp(2), dark ? darkColorAccent(highlight) : highlight);
        card.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22087d73), background, null));
        card.setFocusable(true);
        if (sample) {
            card.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("Sample transaction")
                    .setMessage("Preview only; this record is not saved or included in totals.\n\n" + record.body)
                    .setPositiveButton("OK", null).show());
        } else {
            card.setOnClickListener(v -> editRecord(record));
        }
        if (record.loanId != null || record.directionKnown) {
            ImageView icon = new ImageView(this);
            boolean loan = record.loanId != null;
            icon.setImageResource(loan ? R.drawable.ic_loans :
                    record.deposit ? R.drawable.ic_arrow_up : R.drawable.ic_arrow_down);
            int iconColor = loan ? 0xff7048a5 :
                    record.deposit ? (dark ? 0xff168553 : 0xff196743) : (dark ? 0xffbd3f3f : 0xffa23232);
            icon.setColorFilter(iconColor);
            icon.setBackground(rounded(loan ? CategoryColors.background(iconColor) :
                    record.deposit ? (dark ? 0xffe6f5eb : 0xffc7e1d1) :
                            (dark ? 0xfffceaea : 0xffe8cfca), 12));
            icon.setPadding(dp(7), dp(7), dp(7), dp(7));
            icon.setContentDescription(loan ? "Loan transaction" :
                    record.deposit ? "Deposit, arrow up" : "Withdrawal, arrow down");
            card.addView(icon, new LinearLayout.LayoutParams(dp(36), dp(36)));
        } else {
            TextView icon = bold("?", 20, MUTED);
            icon.setGravity(Gravity.CENTER);
            icon.setBackground(rounded(BACKGROUND, 12));
            icon.setContentDescription("Direction unknown");
            card.addView(icon, new LinearLayout.LayoutParams(dp(36), dp(36)));
        }
        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setPadding(dp(10), 0, dp(6), 0);
        boolean transactionList = screen == Screen.TRANSACTIONS;
        TextView title = bold(transactionList ? record.account :
                direction + "  |  " + recordDate(record, grouped), 14, INK);
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        if (transactionList) {
            LinearLayout heading = new LinearLayout(this);
            heading.setGravity(Gravity.CENTER_VERTICAL);
            heading.addView(title, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            heading.addView(bold(" | " + recordDate(record, grouped), 14, INK));
            details.addView(heading, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        } else {
            details.addView(title);
        }
        TextView category = colored(transactionList ? record.category :
                record.account + "  |  " + record.category, 12, MUTED);
        category.setMaxLines(1);
        category.setEllipsize(TextUtils.TruncateAt.END);
        if (transactionList) {
            LinearLayout categoryRow = new LinearLayout(this);
            categoryRow.setGravity(Gravity.CENTER_VERTICAL);
            String displayRemark = record.userRemark.trim().isEmpty() ? record.remark : record.userRemark;
            if (displayRemark.trim().isEmpty()) {
                categoryRow.addView(category);
            } else {
                category.setMaxWidth(dp(72));
                categoryRow.addView(category, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                categoryRow.addView(colored(" | ", 12, MUTED));
                TextView remark = colored(displayRemark, 12, MUTED);
                remark.setContentDescription("Remark: " + displayRemark);
                remark.setMaxLines(1);
                remark.setEllipsize(TextUtils.TruncateAt.END);
                categoryRow.addView(remark, new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            }
            details.addView(categoryRow, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        } else {
            details.addView(category);
            if (!record.remark.isEmpty()) {
                TextView remark = colored(record.remark, 12, MUTED);
                remark.setMaxLines(1);
                remark.setEllipsize(TextUtils.TruncateAt.END);
                details.addView(remark);
            }
            if (!record.userRemark.isEmpty()) {
                TextView note = colored("Note: " + record.userRemark, 12, MUTED);
                note.setMaxLines(1);
                note.setEllipsize(TextUtils.TruncateAt.END);
                details.addView(note);
            }
        }
        if (loanLabel != null) {
            TextView loan = colored("Loan: " + loanLabel, 11, TEAL);
            loan.setMaxLines(1);
            loan.setEllipsize(TextUtils.TruncateAt.END);
            details.addView(loan);
        }
        card.addView(details, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.END);
        TextView value = bold(amount, 14, INK);
        value.setGravity(Gravity.END);
        right.addView(value);
        String statusText = sample ? "SAMPLE - NOT SAVED" : !record.readyForTotals() ? "NEEDS REVIEW" :
                record.included ? "STANDARD" : record.countsForTotals ? "COUNTED BY SETTING" : "NOT COUNTED";
        TextView status = bold(statusText, 10, sample || (record.countsForTotals && record.readyForTotals()) ? TEAL : MUTED);
        status.setGravity(Gravity.END);
        right.addView(status);
        card.addView(right);
        if (!sample) {
            CheckBox include = new CheckBox(this);
            include.setButtonTintList(ColorStateList.valueOf(TEAL));
            include.setChecked(record.included);
            include.setContentDescription("Standard calculation for " + direction + ", " + record.account + ", " +
                    amount + ", " + recordDate(record, false));
            include.setOnCheckedChangeListener((button, checked) -> {
                try (LedgerDatabase database = new LedgerDatabase(this)) {
                    database.setTransactionIncluded(record.id, checked);
                } catch (IllegalStateException e) {
                    Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                } catch (RuntimeException e) {
                    android.util.Log.e("SmsLedger", "Could not update transaction inclusion", e);
                    Toast.makeText(this, "Could not update transaction.", Toast.LENGTH_LONG).show();
                }
                refreshEntries();
            });
            card.addView(include, new LinearLayout.LayoutParams(dp(42), dp(48)));
        }
        return card;
    }

    private void renderDashboard(List<LedgerDatabase.Entry> records, List<LedgerDatabase.Loan> loans,
                                 DashboardRange range, MonthlyActivity history, LoanOverview loanOverview,
                                 List<LedgerDatabase.Account> accounts) {
        sectionTitle("Your overview", "A clearer picture of your money.");
        Button accountFilter = actionButton("Accounts: " + accountSelectionLabel(
                dashboardAllAccounts, dashboardAccounts, dashboardUnassigned), false);
        accountFilter.setContentDescription("Dashboard account filter");
        accountFilter.setOnClickListener(v -> chooseDashboardAccounts(accounts));
        entries.addView(accountFilter, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44)));
        gap(entries, 10);
        renderPeriodSelector(true, range);
        renderActiveDashboardFilters();
        renderDashboardTotals(LedgerTotals.forCurrency(records, "NPR"),
                LedgerTotals.forCurrency(records, "USD"), range, loanOverview);
        TextView explanation = colored("Income and expenses use counted records with known direction, amount " +
                "and currency for the selected period and accounts. Loan balances are all-time across all accounts. " +
                "No currency conversion is applied." +
                (showDashboardUsd ? "" : " Only NPR records are shown on the dashboard."), 12, MUTED);
        explanation.setLineSpacing(dp(2), 1f);
        entries.addView(explanation);
        gap(entries, 18);
        renderCategoryChart(records);
        gap(entries, 18);
        renderMonthlyChart(history);
        gap(entries, 18);
        entries.addView(bold("Recent activity", 17, INK));
        gap(entries, 10);
        List<LedgerDatabase.Entry> recent = new ArrayList<>();
        for (LedgerDatabase.Entry record : records) {
            if ((showDashboardUsd || "NPR".equals(record.currency)) &&
                    (record.included || transactionHandling == TransactionHandling.COUNT)) recent.add(record);
        }
        if (recent.isEmpty()) {
            LinearLayout empty = emptyCard(showDashboardUsd ? "No activity in this period" : "No NPR activity in this period",
                    "Try another period or account, or import your SMS messages.");
            Button action = actionButton("Open SMS import", false);
            action.setOnClickListener(v -> navigate(Screen.SETTINGS));
            gap(empty, 12);
            empty.addView(action, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)));
            entries.addView(empty);
        } else {
            for (int i = 0; i < Math.min(recent.size(), 3); i++) {
                LedgerDatabase.Entry record = recent.get(i);
                entries.addView(transactionCard(record, loanLabel(record, loans), false, false));
                gap(entries, 8);
            }
        }
        gap(entries, 24);
        TextView credit = colored(getString(R.string.developer_credit), 12, MUTED);
        credit.setGravity(Gravity.CENTER);
        entries.addView(credit);
        gap(entries, 4);
        TextView copyright = colored(getString(R.string.copyright_notice), 11, MUTED);
        copyright.setGravity(Gravity.CENTER);
        entries.addView(copyright);
    }

    private void renderPeriodSelector(boolean dashboard, DashboardRange range) {
        DashboardRange.Period[] choices = dashboard ? DASHBOARD_PERIODS : RECORD_PERIODS;
        DashboardRange.Period current = dashboard ? dashboardPeriod : recordsPeriod;
        Spinner periods = new Spinner(this);
        ArrayAdapter<DashboardRange.Period> periodAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, choices);
        periodAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        periods.setAdapter(periodAdapter);
        int selectedPosition = 0;
        for (int i = 0; i < choices.length; i++) if (choices[i] == current) selectedPosition = i;
        periods.setSelection(selectedPosition);
        periods.setContentDescription(dashboard ? "Dashboard date range" : "Transactions date range");
        periods.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                DashboardRange.Period selected = choices[position];
                if (selected != (dashboard ? dashboardPeriod : recordsPeriod)) {
                    if (dashboard) dashboardPeriod = selected;
                    else recordsPeriod = selected;
                    refreshEntries();
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        entries.addView(periods);
        gap(entries, 10);
        if (current == DashboardRange.Period.CUSTOM) {
            LocalDate start = dashboard ? customStart : recordsStart;
            LocalDate end = dashboard ? customEnd : recordsEnd;
            settingsButton("From: " + CalendarDates.dateLabel(start, useNepali),
                    () -> chooseRangeDate(dashboard, true));
            settingsButton("To: " + CalendarDates.dateLabel(end, useNepali),
                    () -> chooseRangeDate(dashboard, false));
        }
        if (range.start != null) {
            boolean rangeUsesNepali = dashboard && current != DashboardRange.Period.CUSTOM || useNepali;
            entries.addView(colored(CalendarDates.dateLabel(range.start, rangeUsesNepali) + " - " +
                    CalendarDates.dateLabel(range.end, rangeUsesNepali), 12, MUTED));
            gap(entries, 10);
        }
    }

    private void renderActiveRecordFilters(LinearLayout container, EditText searchInput) {
        container.removeAllViews();
        LinearLayout chips = new LinearLayout(this);
        if (!recordsAllAccounts) {
            addFilterChip(chips, "Accounts: " + accountSelectionLabel(false, recordsAccounts, recordsUnassigned) +
                    " (clear)", () -> {
                recordsAllAccounts = true;
                recordsAccounts.clear();
                recordsUnassigned = false;
                refreshEntries();
            });
        }
        if (recordsPeriod != DashboardRange.Period.DAYS_30) {
            addFilterChip(chips, "Period: " + recordsPeriod + " (clear)", () -> {
                recordsPeriod = DashboardRange.Period.DAYS_30;
                refreshEntries();
            });
        }
        if (recordsFilter != LedgerDatabase.RecordFilter.ALL) {
            addFilterChip(chips, "Category: " + recordsFilter.label + " (clear)", () -> {
                recordsFilter = LedgerDatabase.RecordFilter.ALL;
                refreshEntries();
            });
        }
        if (recordsAmountMinimum >= 0 || recordsAmountMaximum >= 0) {
            addFilterChip(chips, amountFilterLabel() + " (clear)", () -> {
                recordsAmountMinimum = recordsAmountMaximum = -1;
                refreshEntries();
            });
        }
        if (!recordsSearch.trim().isEmpty()) {
            addFilterChip(chips, "Search: " + recordsSearch.trim() + " (clear)", () -> searchInput.setText(""));
        }
        if (chips.getChildCount() > 0) {
            container.addView(colored("ACTIVE FILTERS", 11, MUTED));
            HorizontalScrollView scroll = filterScroll();
            scroll.addView(chips);
            container.addView(scroll);
            gap(container, 8);
        }
    }

    private void renderActiveDashboardFilters() {
        LinearLayout chips = new LinearLayout(this);
        if (!dashboardAllAccounts) {
            addFilterChip(chips, "Accounts: " + accountSelectionLabel(false, dashboardAccounts, dashboardUnassigned) +
                    " (clear)", () -> {
                dashboardAllAccounts = true;
                dashboardAccounts.clear();
                dashboardUnassigned = false;
                refreshEntries();
            });
        }
        if (dashboardPeriod != DashboardRange.Period.DAYS_30) {
            addFilterChip(chips, "Period: " + dashboardPeriod + " (clear)", () -> {
                dashboardPeriod = DashboardRange.Period.DAYS_30;
                refreshEntries();
            });
        }
        if (chips.getChildCount() > 0) {
            entries.addView(colored("ACTIVE FILTERS", 11, MUTED));
            HorizontalScrollView scroll = filterScroll();
            scroll.addView(chips);
            entries.addView(scroll);
            gap(entries, 8);
        }
    }

    private void addFilterChip(LinearLayout container, String label, Runnable clear) {
        Button chip = actionButton(label, false);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setMaxWidth(dp(240));
        chip.setContentDescription("Remove filter: " + label);
        chip.setOnClickListener(v -> clear.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(44));
        params.setMargins(0, 0, dp(8), 0);
        container.addView(chip, params);
    }

    private void renderRecordsFilters(DashboardRange range) {
        entries.addView(bold("PERIOD", 11, MUTED));
        gap(entries, 6);
        renderPeriodSelector(false, range);
        entries.addView(bold("CATEGORY", 11, MUTED));
        gap(entries, 6);
        HorizontalScrollView categories = filterScroll();
        LinearLayout categoryButtons = new LinearLayout(this);
        Button selectedCategory = null;
        for (LedgerDatabase.RecordFilter choice : LedgerDatabase.RecordFilter.values()) {
            boolean selected = recordsFilter == choice;
            Button button = filterButton(choice.label, "Transactions category: ", selected);
            int iconResource = 0;
            int iconColor = MUTED;
            switch (choice) {
                case LOAN: iconResource = R.drawable.ic_loans; iconColor = dark ? 0xffd0b1fa : 0xff7048a5; break;
                case INCOME: iconResource = R.drawable.ic_arrow_up; iconColor = dark ? 0xff86dca8 : 0xff196743; break;
                case EXPENSE: iconResource = R.drawable.ic_arrow_down; iconColor = dark ? 0xffffaaa2 : 0xffa23232; break;
                case UNCATEGORIZED: iconResource = R.drawable.ic_question; break;
                default: break;
            }
            if (iconResource != 0) {
                Drawable icon = getDrawable(iconResource).mutate();
                icon.setTint(selected ? (dark ? 0xff102421 : Color.WHITE) : iconColor);
                icon.setBounds(0, 0, dp(18), dp(18));
                button.setCompoundDrawablesRelative(icon, null, null, null);
                button.setCompoundDrawablePadding(dp(6));
            }
            button.setOnClickListener(v -> {
                if (recordsFilter != choice) {
                    recordsFilter = choice;
                    refreshEntries();
                }
            });
            categoryButtons.addView(button);
            if (selected) selectedCategory = button;
        }
        categories.addView(categoryButtons);
        entries.addView(categories);
        showSelectedFilter(categories, selectedCategory);
        gap(entries, 10);
        entries.addView(bold("AMOUNT", 11, MUTED));
        gap(entries, 6);
        settingsButton(amountFilterLabel(), this::chooseAmountFilter);
    }

    private String amountFilterLabel() {
        if (recordsAmountMinimum < 0 && recordsAmountMaximum < 0) return "Amount: Any";
        if (recordsAmountMinimum == recordsAmountMaximum) {
            return "Amount: " + formatFilterAmount(recordsAmountMinimum);
        }
        if (recordsAmountMinimum < 0) return "Amount: Up to " + formatFilterAmount(recordsAmountMaximum);
        if (recordsAmountMaximum < 0) return "Amount: From " + formatFilterAmount(recordsAmountMinimum);
        return "Amount: " + formatFilterAmount(recordsAmountMinimum) + " - " +
                formatFilterAmount(recordsAmountMaximum);
    }

    private String formatFilterAmount(long amount) {
        return String.format(Locale.US, "%d.%02d", amount / 100, amount % 100);
    }

    private void chooseAmountFilter() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(24), dp(8), dp(24), 0);
        form.addView(colored("Amounts are compared within each currency without conversion. " +
                "Records with unknown amounts are excluded.", 13, MUTED));
        RadioGroup modes = new RadioGroup(this);
        RadioButton exact = new RadioButton(this);
        exact.setId(View.generateViewId());
        exact.setText("Exact amount");
        RadioButton range = new RadioButton(this);
        range.setId(View.generateViewId());
        range.setText("Amount range");
        modes.addView(exact);
        modes.addView(range);
        form.addView(modes);

        EditText exactAmount = amountFilterInput("Exact amount");
        EditText minimum = amountFilterInput("Minimum amount (optional)");
        EditText maximum = amountFilterInput("Maximum amount (optional)");
        form.addView(exactAmount);
        form.addView(minimum);
        form.addView(maximum);
        boolean isExact = recordsAmountMinimum >= 0 && recordsAmountMinimum == recordsAmountMaximum;
        if (isExact) exactAmount.setText(formatFilterAmount(recordsAmountMinimum));
        else {
            if (recordsAmountMinimum >= 0) minimum.setText(formatFilterAmount(recordsAmountMinimum));
            if (recordsAmountMaximum >= 0) maximum.setText(formatFilterAmount(recordsAmountMaximum));
        }
        modes.setOnCheckedChangeListener((group, checked) -> {
            boolean exactSelected = checked == exact.getId();
            exactAmount.setVisibility(exactSelected ? View.VISIBLE : View.GONE);
            minimum.setVisibility(exactSelected ? View.GONE : View.VISIBLE);
            maximum.setVisibility(exactSelected ? View.GONE : View.VISIBLE);
        });
        modes.check(isExact ? exact.getId() : range.getId());

        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Filter by amount")
                .setView(form).setNegativeButton("Cancel", null)
                .setNeutralButton("Clear", (d, which) -> {
                    recordsAmountMinimum = recordsAmountMaximum = -1;
                    refreshEntries();
                })
                .setPositiveButton("Apply", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                boolean exactSelected = modes.getCheckedRadioButtonId() == exact.getId();
                long min;
                long max;
                if (exactSelected) {
                    min = readFilterAmount(exactAmount);
                    if (min < 0) {
                        exactAmount.setError("Enter an amount");
                        return;
                    }
                    max = min;
                } else {
                    min = readFilterAmount(minimum);
                    max = readFilterAmount(maximum);
                    if (min < 0 && max < 0) {
                        minimum.setError("Enter at least one amount");
                        return;
                    }
                    if (min >= 0 && max >= 0 && min > max) {
                        maximum.setError("Maximum must be at least the minimum");
                        return;
                    }
                }
                recordsAmountMinimum = min;
                recordsAmountMaximum = max;
                dialog.dismiss();
                refreshEntries();
            } catch (IllegalArgumentException e) {
                Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }));
        dialog.show();
    }

    private EditText amountFilterInput(String hint) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setHint(hint);
        input.setContentDescription(hint);
        return input;
    }

    private long readFilterAmount(EditText input) {
        String text = input.getText().toString().trim();
        if (text.isEmpty()) return -1;
        try {
            return TransactionParser.parseNonnegativeAmount(text);
        } catch (IllegalArgumentException e) {
            input.setError(e.getMessage());
            throw e;
        }
    }

    private HorizontalScrollView filterScroll() {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setHorizontalFadingEdgeEnabled(true);
        scroll.setFillViewport(false);
        return scroll;
    }

    private Button filterButton(String label, String description, boolean selected) {
        Button button = actionButton(label, selected);
        button.setSingleLine(true);
        button.setSelected(selected);
        button.setContentDescription(description + label + (selected ? ", selected" : ""));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(40));
        params.setMargins(0, 0, dp(6), 0);
        button.setLayoutParams(params);
        return button;
    }

    private void showSelectedFilter(HorizontalScrollView scroll, Button selected) {
        if (selected != null) scroll.post(() -> scroll.scrollTo(Math.max(0, selected.getLeft() - dp(8)), 0));
    }

    private void chooseRangeDate(boolean dashboard, boolean start) {
        LocalDate from = dashboard ? customStart : recordsStart;
        LocalDate to = dashboard ? customEnd : recordsEnd;
        LocalDate initial = start ? from : to;
        java.util.function.Consumer<LocalDate> onSelected = selected -> {
            if ((start && selected.isAfter(to)) || (!start && selected.isBefore(from))) {
                Toast.makeText(this, "Start date must not be after end date.", Toast.LENGTH_LONG).show();
                return;
            }
            if (dashboard && start) customStart = selected;
            else if (dashboard) customEnd = selected;
            else if (start) recordsStart = selected;
            else recordsEnd = selected;
            refreshEntries();
        };
        String title = start ? "Start date" : "End date";
        if (useNepali) {
            NepaliDatePicker.show(this, title, initial, onSelected);
        } else {
            DatePickerDialog picker = new DatePickerDialog(this,
                    (view, year, month, day) -> onSelected.accept(LocalDate.of(year, month + 1, day)),
                    initial.getYear(), initial.getMonthValue() - 1, initial.getDayOfMonth());
            picker.setTitle(title + " (AD)");
            picker.show();
        }
    }

    private void renderDashboardTotals(LedgerTotals npr, LedgerTotals usd, DashboardRange range,
                                       LoanOverview loans) {
        java.math.BigInteger nprNet = npr.income().subtract(npr.expenses());
        boolean negative = nprNet.signum() < 0;
        int foreground = dark ? (negative ? 0xffffb4aa : 0xff9ee4c0) :
                (negative ? 0xff873b35 : 0xff175e45);
        LinearLayout hero = card();
        hero.setPadding(dp(16), dp(16), dp(16), dp(16));
        GradientDrawable heroBackground = rounded(dark ? (negative ? 0xff4a2928 : 0xff1d4031) :
                (negative ? 0xffe8cfca : 0xffc7e1d1), 18);
        heroBackground.setStroke(dp(1), dark ? (negative ? 0xff80504b : 0xff3f7459) :
                (negative ? 0xffc89f98 : 0xffa1c8b3));
        hero.setBackground(heroBackground);
        hero.addView(bold("NET INCOME", 11, foreground));
        gap(hero, 8);
        hero.addView(netIncomeValue("NPR", nprNet, foreground));
        if (showDashboardUsd) {
            gap(hero, 4);
            hero.addView(netIncomeValue("USD", usd.income().subtract(usd.expenses()), foreground));
        }
        gap(hero, 8);
        hero.addView(colored("Income minus expenses", 13, MUTED));
        entries.addView(hero);
        gap(entries, 12);

        LinearLayout metrics = new LinearLayout(this);
        LinearLayout income = metricCard("INCOME", npr.income(), usd.income(), TEAL);
        income.setContentDescription("Show income transactions for selected period");
        income.setFocusable(true);
        income.setOnClickListener(v -> showDashboardTransactions(range, LedgerDatabase.RecordFilter.INCOME));
        LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        left.setMargins(0, 0, dp(6), 0);
        metrics.addView(income, left);
        LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        right.setMargins(dp(6), 0, 0, 0);
        LinearLayout expenses = metricCard("EXPENSES", npr.expenses(), usd.expenses(),
                dark ? 0xffffaaa2 : 0xff8d413a);
        expenses.setContentDescription("Show expense transactions for selected period");
        expenses.setFocusable(true);
        expenses.setOnClickListener(v -> showDashboardTransactions(range, LedgerDatabase.RecordFilter.EXPENSE));
        metrics.addView(expenses, right);
        entries.addView(metrics);
        gap(entries, 16);

        LinearLayout loanSection = new LinearLayout(this);
        loanSection.setOrientation(LinearLayout.VERTICAL);
        loanSection.setFocusable(true);
        String lent = "NPR " + LedgerTotals.format(loans.npr.lent);
        String borrowed = "NPR " + LedgerTotals.format(loans.npr.borrowed);
        boolean needsReview = loans.npr.needsReview;
        loanSection.setContentDescription("Open loan accounts. All-time open loans: lent, to receive " + lent +
                "; borrowed, to pay " + borrowed + (needsReview ? ". Some loans need review." : ""));
        loanSection.setOnClickListener(v -> {
            loansFromDashboard = true;
            navigate(Screen.LOANS);
        });
        loanSection.addView(bold("Loans", 17, INK));
        gap(loanSection, 10);
        LinearLayout loanSummary = card();
        loanSummary.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22087d73), rounded(SURFACE, 18), null));
        loanSummary.setDuplicateParentStateEnabled(true);
        loanSummary.addView(colored("Open balances - all time", 12, MUTED));
        gap(loanSummary, 10);
        LinearLayout amounts = new LinearLayout(this);
        amounts.addView(loanMovement("Lent - to receive", loans.npr.lent, dark ? 0xff86dca8 : 0xff196743),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        amounts.addView(loanMovement("Borrowed - to pay", loans.npr.borrowed, dark ? 0xffffaaa2 : 0xffa23232),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        loanSummary.addView(amounts);
        if (needsReview) {
            gap(loanSummary, 8);
            loanSummary.addView(colored("Some loan balances need review.", 12, dark ? 0xffffaaa2 : 0xff8d413a));
        }
        loanSection.addView(loanSummary);
        entries.addView(loanSection);
        gap(entries, 20);
    }

    private LinearLayout loanMovement(String label, java.math.BigInteger npr, int color) {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.addView(colored(label, 12, MUTED));
        gap(column, 4);
        column.addView(bold("NPR " + LedgerTotals.format(npr), 15, color));
        return column;
    }

    private TextView netIncomeValue(String currency, java.math.BigInteger amount, int color) {
        TextView value = bold(currency + " " + LedgerTotals.format(amount), 23, color);
        value.setContentDescription(currency + " net income " +
                (amount.signum() < 0 ? "negative " : amount.signum() > 0 ? "positive " : "zero ") +
                LedgerTotals.format(amount));
        return value;
    }

    private void showDashboardTransactions(DashboardRange range, LedgerDatabase.RecordFilter filter) {
        recordsFilter = filter;
        recordsSearch = "";
        recordsAmountMinimum = recordsAmountMaximum = -1;
        recordsAllAccounts = dashboardAllAccounts;
        recordsAccounts.clear();
        recordsAccounts.addAll(dashboardAccounts);
        recordsUnassigned = dashboardUnassigned;
        if (range.start == null && range.end == null) {
            recordsPeriod = DashboardRange.Period.ALL;
        } else {
            recordsPeriod = DashboardRange.Period.CUSTOM;
            recordsStart = range.start;
            recordsEnd = range.end;
        }
        navigate(Screen.TRANSACTIONS);
    }

    private static void restoreAccountIds(Set<Long> target, long[] ids) {
        target.clear();
        if (ids != null) for (long id : ids) target.add(id);
    }

    private static long[] saveAccountIds(Set<Long> ids) {
        long[] result = new long[ids.size()];
        int i = 0;
        for (Long id : ids) result[i++] = id;
        return result;
    }

    private static void retainExistingAccounts(Set<Long> selected, List<LedgerDatabase.Account> accounts) {
        Set<Long> existing = new HashSet<>();
        for (LedgerDatabase.Account account : accounts) existing.add(account.id);
        selected.retainAll(existing);
    }

    private static List<LedgerDatabase.Entry> filterAccounts(List<LedgerDatabase.Entry> records, boolean all,
                                                              Set<Long> ids, boolean unassigned) {
        if (all) return records;
        List<LedgerDatabase.Entry> selected = new ArrayList<>();
        for (LedgerDatabase.Entry record : records) {
            if (record.accountId == null ? unassigned : ids.contains(record.accountId)) selected.add(record);
        }
        return selected;
    }

    private static String accountSelectionLabel(boolean all, Set<Long> ids, boolean unassigned) {
        if (all) return "All";
        int count = ids.size() + (unassigned ? 1 : 0);
        return count == 0 ? "None" : count + " selected";
    }

    private void chooseDashboardAccounts(List<LedgerDatabase.Account> accounts) {
        String[] labels = new String[accounts.size() + 1];
        boolean[] selected = new boolean[labels.length];
        for (int i = 0; i < accounts.size(); i++) {
            LedgerDatabase.Account account = accounts.get(i);
            labels[i] = account.label();
            selected[i] = dashboardAllAccounts || dashboardAccounts.contains(account.id);
        }
        labels[accounts.size()] = "Unassigned transactions";
        selected[accounts.size()] = dashboardAllAccounts || dashboardUnassigned;
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Dashboard accounts")
                .setMultiChoiceItems(labels, selected, (choiceDialog, which, checked) -> {
                    selected[which] = checked;
                    boolean all = true;
                    for (boolean value : selected) if (!value) all = false;
                    ((AlertDialog) choiceDialog).getButton(AlertDialog.BUTTON_NEUTRAL)
                            .setText(all ? "Clear all" : "Select all");
                })
                .setNegativeButton("Cancel", null)
                .setNeutralButton(dashboardAllAccounts ? "Clear all" : "Select all", null)
                .setPositiveButton("Apply", (ignored, which) -> {
                    dashboardAccounts.clear();
                    boolean all = true;
                    for (int i = 0; i < accounts.size(); i++) {
                        if (selected[i]) dashboardAccounts.add(accounts.get(i).id);
                        else all = false;
                    }
                    dashboardUnassigned = selected[accounts.size()];
                    dashboardAllAccounts = all && dashboardUnassigned;
                    if (dashboardAllAccounts) dashboardAccounts.clear();
                    refreshKeepingScroll();
                }).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            boolean allSelected = true;
            for (boolean checked : selected) if (!checked) allSelected = false;
            for (int i = 0; i < selected.length; i++) {
                selected[i] = !allSelected;
                dialog.getListView().setItemChecked(i, !allSelected);
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setText(allSelected ? "Select all" : "Clear all");
        }));
        dialog.show();
    }

    private void renderCategoryChart(List<LedgerDatabase.Entry> records) {
        entries.addView(bold("Categories - selected period", 17, INK));
        gap(entries, 8);
        LinearLayout chart = card();
        LinearLayout tabs = new LinearLayout(this);
        tabs.setPadding(dp(3), dp(3), dp(3), dp(3));
        tabs.setBackground(rounded(BACKGROUND, 14));
        for (boolean income : new boolean[]{true, false}) {
            boolean selected = categoryChartIncome == income;
            String label = income ? "Income" : "Expenses";
            Button tab = actionButton(label, selected);
            styleRuleButton(tab, income, selected);
            tab.setSelected(selected);
            tab.setContentDescription("Category chart " + label + (selected ? ", selected" : ""));
            tab.setOnClickListener(v -> {
                if (categoryChartIncome != income) {
                    categoryChartIncome = income;
                    refreshKeepingScroll();
                }
            });
            tabs.addView(tab, new LinearLayout.LayoutParams(0, dp(40), 1));
        }
        chart.addView(tabs);
        if (showDashboardUsd) {
            gap(chart, 8);
            LinearLayout currencies = new LinearLayout(this);
            for (String currency : new String[]{"NPR", "USD"}) {
                boolean selected = currency.equals(categoryChartCurrency);
                Button button = actionButton(currency, selected);
                button.setSelected(selected);
                button.setContentDescription("Category chart currency " + currency + (selected ? ", selected" : ""));
                button.setOnClickListener(v -> {
                    if (!currency.equals(categoryChartCurrency)) {
                        categoryChartCurrency = currency;
                        refreshKeepingScroll();
                    }
                });
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(36), 1);
                if ("NPR".equals(currency)) params.setMargins(0, 0, dp(6), 0);
                currencies.addView(button, params);
            }
            chart.addView(currencies);
        }
        gap(chart, 12);
        String selectedCurrency = showDashboardUsd ? categoryChartCurrency : "NPR";
        CategoryBreakdown breakdown = CategoryBreakdown.from(records, categoryChartIncome, selectedCurrency);
        String direction = categoryChartIncome ? "income" : "expenses";
        chart.addView(bold("Total " + direction + ": " + selectedCurrency + " " +
                LedgerTotals.format(breakdown.total), 13, INK));
        gap(chart, 8);
        if (breakdown.slices.isEmpty()) {
            chart.addView(colored("No " + direction + " in " + selectedCurrency +
                    " for the selected period.", 12, MUTED));
        } else {
            CategoryPieView pie = new CategoryPieView(this, breakdown,
                    "Category pie chart, " + direction + ", " + selectedCurrency + ", total " +
                            LedgerTotals.format(breakdown.total));
            LinearLayout.LayoutParams pieParams = new LinearLayout.LayoutParams(dp(190), dp(190));
            pieParams.gravity = Gravity.CENTER_HORIZONTAL;
            chart.addView(pie, pieParams);
            gap(chart, 12);
            for (CategoryBreakdown.Slice slice : breakdown.slices) {
                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, dp(4), 0, dp(4));
                View swatch = new View(this);
                swatch.setBackground(rounded(slice.color, 4));
                row.addView(swatch, new LinearLayout.LayoutParams(dp(14), dp(14)));
                TextView name = colored(slice.name, 13, INK);
                name.setPadding(dp(8), 0, dp(6), 0);
                row.addView(name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
                TextView amount = colored(selectedCurrency + " " + LedgerTotals.format(slice.amount) +
                        " (" + CategoryBreakdown.percentage(slice.amount, breakdown.total) + ")", 12, MUTED);
                amount.setGravity(Gravity.END);
                row.addView(amount);
                chart.addView(row);
            }
        }
        entries.addView(chart);
    }

    private void refreshKeepingScroll() {
        int scrollY = contentScroll.getScrollY();
        refreshEntries();
        contentScroll.post(() -> contentScroll.scrollTo(0, scrollY));
    }

    private void renderMonthlyChart(MonthlyActivity history) {
        entries.addView(bold("Income & expenses - last 6 months", 17, INK));
        gap(entries, 8);
        LinearLayout chart = card();
        chart.addView(colored(history.calendarFallback ? "BS unavailable; using AD months." :
                history.nepali ? "BS months, including the current month." :
                        "AD months, including the current month.", 12, MUTED));
        if (showDashboardUsd) {
            gap(chart, 8);
            LinearLayout currencies = new LinearLayout(this);
            for (String currency : new String[]{"NPR", "USD"}) {
                boolean selected = currency.equals(chartCurrency);
                Button button = actionButton(currency, selected);
                button.setSelected(selected);
                button.setContentDescription("Chart currency " + currency + (selected ? ", selected" : ""));
                button.setOnClickListener(v -> {
                    if (!currency.equals(chartCurrency)) {
                        chartCurrency = currency;
                        refreshKeepingScroll();
                    }
                });
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(36), 1);
                if ("NPR".equals(currency)) params.setMargins(0, 0, dp(6), 0);
                currencies.addView(button, params);
            }
            chart.addView(currencies);
        }
        gap(chart, 8);
        LinearLayout legend = new LinearLayout(this);
        legend.setGravity(Gravity.CENTER_VERTICAL);
        addChartLegend(legend, "Income", 0xffa4dbc0, 0xff4b9b74);
        addChartLegend(legend, "Expenses", 0xfff3c1bc, 0xffc97169);
        chart.addView(legend);
        gap(chart, 6);
        String selectedCurrency = showDashboardUsd ? chartCurrency : "NPR";
        java.math.BigInteger maximum = history.maximum(selectedCurrency);
        chart.addView(colored(maximum.signum() == 0 ? "No income or expenses in these months." :
                "Chart scale: 0 to " + selectedCurrency + " " + LedgerTotals.format(maximum), 11, MUTED));
        gap(chart, 10);
        FrameLayout plot = new FrameLayout(this);
        GradientDrawable plotBackground = rounded(dark ? 0xff14252a : getColor(R.color.light_inset), 10);
        plotBackground.setStroke(dp(1), dark ? 0xff385158 : getColor(R.color.light_outline));
        plot.setBackground(plotBackground);
        plot.setPadding(dp(6), dp(6), dp(6), dp(6));
        int height = dp(144);
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < 2; i++) {
            grid.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1));
            View line = new View(this);
            line.setBackgroundColor(dark ? 0xff385158 : getColor(R.color.light_outline));
            grid.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));
        }
        grid.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1));
        plot.addView(grid, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        LinearLayout columns = new LinearLayout(this);
        LinearLayout labels = new LinearLayout(this);
        for (MonthlyActivity.Month month : history.months) {
            LedgerTotals totals = month.totals(selectedCurrency);
            java.math.BigInteger income = totals.income();
            java.math.BigInteger expense = totals.expenses();
            String details = month.label + (history.nepali ? " BS" : " AD") + ", " + selectedCurrency +
                    " income " + LedgerTotals.format(income) + ", expenses " + LedgerTotals.format(expense);
            LinearLayout column = new LinearLayout(this);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setGravity(Gravity.CENTER_HORIZONTAL);
            column.setFocusable(true);
            column.setContentDescription(details);
            column.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle(month.label +
                            (history.nepali ? " BS" : " AD"))
                    .setMessage(selectedCurrency + "\nIncome: " + LedgerTotals.format(income) +
                            "\nExpenses: " + LedgerTotals.format(expense))
                    .setPositiveButton("OK", null).show());
            LinearLayout bars = new LinearLayout(this);
            bars.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            addChartBar(bars, income, maximum, height, 0xffa4dbc0, 0xff4b9b74);
            addChartBar(bars, expense, maximum, height, 0xfff3c1bc, 0xffc97169);
            column.addView(bars, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, height));
            TextView label = colored(month.label, 9, MUTED);
            label.setGravity(Gravity.CENTER);
            label.setSingleLine(true);
            label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            columns.addView(column, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            labels.addView(label, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        }
        plot.addView(columns, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        chart.addView(plot, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, height + dp(12)));
        gap(chart, 4);
        chart.addView(labels);
        gap(chart, 6);
        chart.addView(colored("Tap a month for exact amounts.", 11, MUTED));
        entries.addView(chart);
    }

    private void addChartLegend(LinearLayout legend, String label, int fill, int border) {
        View swatch = new View(this);
        GradientDrawable shape = rounded(fill, 3);
        shape.setStroke(dp(1), border);
        swatch.setBackground(shape);
        legend.addView(swatch, new LinearLayout.LayoutParams(dp(11), dp(11)));
        TextView text = colored(label, 11, MUTED);
        text.setPadding(dp(5), 0, dp(16), 0);
        legend.addView(text);
    }

    private void addChartBar(LinearLayout bars, java.math.BigInteger amount,
                             java.math.BigInteger maximum, int height, int fill, int border) {
        View bar = new View(this);
        GradientDrawable shape = rounded(fill, 3);
        shape.setStroke(dp(1), border);
        bar.setBackground(shape);
        int barHeight = MonthlyActivity.barHeight(amount, maximum, height);
        if (barHeight > 0) barHeight = Math.max(dp(2), barHeight);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(11), barHeight);
        params.setMargins(dp(2), 0, dp(2), 0);
        bars.addView(bar, params);
    }

    private void navigate(Screen destination) {
        screen = destination;
        contentScroll.scrollTo(0, 0);
        refreshEntries();
    }

    @Override public void onBackPressed() {
        if (screen == Screen.ACCOUNT_DETAIL) navigate(Screen.ACCOUNTS);
        else if (screen == Screen.LOAN_DETAIL) navigate(Screen.LOANS);
        else if (screen == Screen.LOANS && loansFromDashboard) navigate(Screen.DASHBOARD);
        else if (screen == Screen.SECURITY || screen == Screen.ABOUT || screen == Screen.CATEGORIES || screen == Screen.CATEGORY_RULES ||
                screen == Screen.ACCOUNTS || screen == Screen.LOANS) {
            navigate(Screen.SETTINGS);
        }
        else super.onBackPressed();
    }

    private void renderSettings(List<LedgerDatabase.Entry> records) {
        sectionTitle("Settings", "Manage your preferences and ledger data.");
        int groupStart = entries.getChildCount();
        renderImportRange();
        gap(entries, 8);
        detachButton(importButton);
        detachButton(automaticButton);
        detachButton(refreshButton);
        entries.addView(importButton, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48)));
        gap(entries, 8);
        LinearLayout actions = new LinearLayout(this);
        LinearLayout.LayoutParams autoParams = new LinearLayout.LayoutParams(0, dp(44), 1);
        autoParams.setMargins(0, 0, dp(8), 0);
        actions.addView(automaticButton, autoParams);
        actions.addView(refreshButton, new LinearLayout.LayoutParams(0, dp(44), 1));
        entries.addView(actions);
        if (automaticEnabled() && checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            entries.addView(colored("Automatic inbox scans need SMS inbox access. Use Import messages or Refresh SMS to grant it.",
                    12, MUTED));
        } else if (automaticEnabled()) {
            entries.addView(colored("Automatic scans and Refresh SMS look back one month, or from the custom start date if later.",
                    12, MUTED));
        }
        gap(entries, 8);
        entries.addView(colored("Last scan\n" + getSharedPreferences("settings", MODE_PRIVATE)
                .getString("last_sms_scan", "No scans yet."), 12, MUTED));
        wrapSettingsGroup("SMS import", groupStart);
        groupStart = entries.getChildCount();
        settingsButton("Login & security", () -> navigate(Screen.SECURITY));
        wrapSettingsGroup("Security", groupStart);
        groupStart = entries.getChildCount();
        settingsButton("Theme: " + themeLabel(AppTheme.mode(this)), this::chooseTheme);
        settingsButton("Transaction handling: " + transactionHandling.label, this::chooseTransactionHandling);
        entries.addView(colored("Applies to all transactions with 'Use standard calculations' unchecked. " +
                "Changing the setting does not change individual marks and also affects loan balances. " +
                "Incomplete transactions are never counted.", 12, MUTED));
        settingsButton("Date preference: " + (useNepali ? "Nepali (BS)" : "Gregorian (AD)"),
                () -> new AlertDialog.Builder(this).setTitle("Primary date format")
                        .setSingleChoiceItems(new String[]{"Nepali (BS)", "Gregorian (AD)"},
                                useNepali ? 0 : 1, (dialog, selected) -> {
                                    try (LedgerDatabase database = new LedgerDatabase(this)) {
                                        database.setNepaliDates(selected == 0);
                                        dialog.dismiss();
                                        refreshEntries();
                                    } catch (RuntimeException e) {
                                        android.util.Log.e("SmsLedger", "Could not save date preference", e);
                                        Toast.makeText(this, "Could not save date preference.", Toast.LENGTH_LONG).show();
                                    }
                                }).setNegativeButton("Cancel", null).show());
        CheckBox showUsd = new CheckBox(this);
        showUsd.setText("Show USD on dashboard");
        showUsd.setButtonTintList(ColorStateList.valueOf(TEAL));
        showUsd.setChecked(showDashboardUsd);
        showUsd.setOnCheckedChangeListener((button, checked) -> {
            try (LedgerDatabase database = new LedgerDatabase(this)) {
                database.setShowDashboardUsd(checked);
                showDashboardUsd = checked;
            } catch (RuntimeException e) {
                android.util.Log.e("SmsLedger", "Could not save dashboard currency preference", e);
                Toast.makeText(this, "Could not save dashboard currency preference.", Toast.LENGTH_LONG).show();
                button.setOnCheckedChangeListener(null);
                button.setChecked(showDashboardUsd);
                refreshEntries();
            }
        });
        entries.addView(showUsd);
        entries.addView(colored("When off, the dashboard shows NPR only. Other records remain in Transactions and accounts.",
                12, MUTED));
        wrapSettingsGroup("Preferences", groupStart);
        groupStart = entries.getChildCount();
        settingsButton("Accounts & wallets", () -> navigate(Screen.ACCOUNTS));
        settingsButton("Loan accounts", () -> {
            loansFromDashboard = false;
            navigate(Screen.LOANS);
        });
        settingsButton("Income & expense categories", () -> navigate(Screen.CATEGORIES));
        settingsButton("Default import categories", () -> navigate(Screen.CATEGORY_RULES));
        wrapSettingsGroup("Manage", groupStart);
        groupStart = entries.getChildCount();
        entries.addView(colored("Backups contain private SMS and financial details and are not encrypted. " +
                "Choose a secure location.", 12, MUTED));
        gap(entries, 8);
        settingsButton("Create backup file", () -> new AlertDialog.Builder(this)
                .setTitle("Create an unencrypted backup?")
                .setMessage("The backup contains transactions, SMS text, profiles, categories and date preference. " +
                        "Anyone with the file can read it. Choose a secure location.")
                .setNegativeButton("Cancel", null).setPositiveButton("Choose location",
                        (dialog, which) -> chooseFile(BACKUP_FILE)).show());
        settingsButton("Restore from backup", () -> {
            if (importing) {
                Toast.makeText(this, "Wait for the SMS import to finish.", Toast.LENGTH_LONG).show();
                return;
            }
            new AlertDialog.Builder(this).setTitle("Restore backup")
                    .setMessage("Restoring replaces all current transactions, accounts, loans, categories and date " +
                            "preference. Create a backup of the current data first if needed. " +
                            "Automatic SMS settings and Android permissions are not changed.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Choose backup", (dialog, which) -> chooseFile(RESTORE_FILE)).show();
        });
        wrapSettingsGroup("Backup & restore", groupStart);
        groupStart = entries.getChildCount();
        entries.addView(colored("Export a template first. Spreadsheet files include private SMS text. " +
                "Linked accounts and loans must already exist when importing.", 12, MUTED));
        gap(entries, 8);
        settingsButton("Export transactions as CSV", () -> chooseFile(EXPORT_CSV));
        settingsButton("Export transactions as Excel (.xlsx)", () -> chooseFile(EXPORT_XLSX));
        settingsButton("Import transactions from CSV", () -> chooseFile(IMPORT_CSV));
        settingsButton("Import transactions from Excel (.xlsx)", () -> chooseFile(IMPORT_XLSX));
        wrapSettingsGroup("Spreadsheets", groupStart);
        groupStart = entries.getChildCount();
        settingsButton("Delete all transactions (" + records.size() + ")", () -> confirmDelete(null, records.size()));
        settingsButton("Reset app", this::confirmReset);
        wrapSettingsGroup("Danger zone", groupStart);
        groupStart = entries.getChildCount();
        settingsButton("About KhataSathi", () -> navigate(Screen.ABOUT));
        settingsButton("Contact developer: arunkr.basnet@gmail.com", this::contactDeveloper);
        wrapSettingsGroup("About", groupStart);
    }

    private void wrapSettingsGroup(String title, int start) {
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable background = rounded(SURFACE, 14);
        background.setStroke(dp(1), dark ? 0xff385158 : getColor(R.color.light_outline));
        group.setBackground(background);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14), dp(8), dp(14), dp(14));
        while (entries.getChildCount() > start) {
            View child = entries.getChildAt(start);
            entries.removeViewAt(start);
            content.addView(child);
        }
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(14), dp(10), dp(14), dp(10));
        header.setMinimumHeight(dp(48));
        header.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22087d73), null, rounded(Color.WHITE, 12)));
        TextView label = bold(title, 14, title.equals("Danger zone")
                ? (dark ? 0xffffaaa2 : 0xffa43d36) : INK);
        header.addView(label, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView indicator = bold("", 16, MUTED);
        indicator.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        header.addView(indicator);
        View divider = new View(this);
        divider.setBackgroundColor(dark ? 0xff385158 : getColor(R.color.light_outline));
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        dividerParams.setMargins(dp(14), 0, dp(14), 0);
        Runnable update = () -> {
            boolean expanded = !collapsedSettingsGroups.contains(title);
            content.setVisibility(expanded ? View.VISIBLE : View.GONE);
            divider.setVisibility(expanded ? View.VISIBLE : View.GONE);
            indicator.setText(expanded ? "-" : "+");
            header.setContentDescription(title + (expanded ? ", expanded" : ", collapsed"));
        };
        header.setFocusable(true);
        header.setOnClickListener(v -> {
            if (!collapsedSettingsGroups.add(title)) collapsedSettingsGroups.remove(title);
            update.run();
        });
        update.run();
        group.addView(header);
        group.addView(divider, dividerParams);
        group.addView(content);
        entries.addView(group);
        gap(entries, 12);
    }

    private void renderSecurity() {
        LocalAccount account = new LocalAccount(this);
        sectionTitle("Login & security", null);
        settingsButton("Back to settings", () -> navigate(Screen.SETTINGS));
        gap(entries, 8);

        LinearLayout login = card();
        login.addView(bold("Login", 16, INK));
        android.widget.Switch biometric = new android.widget.Switch(this);
        biometric.setText("Log in with biometrics");
        biometric.setTextColor(INK);
        biometric.setChecked(account.biometricEnabled());
        biometric.setOnClickListener(v -> {
            biometric.setChecked(account.biometricEnabled());
            changeBiometric();
        });
        login.addView(biometric);
        login.addView(colored("Use an enrolled fingerprint or other supported strong biometric. " +
                "Your password still works.", 12, MUTED));
        entries.addView(login);
        gap(entries, 12);

        LinearLayout lockCard = card();
        lockCard.addView(bold("App lock", 16, INK));
        lockCard.addView(colored("Choose what happens when you leave and return.", 12, MUTED));
        RadioGroup choices = new RadioGroup(this);
        String[] labels = {"Lock with app password", "Lock with phone screen lock", "Don't lock KhataSathi"};
        String[] modes = {"password", "device", "none"};
        int[] ids = new int[modes.length];
        for (int i = 0; i < modes.length; i++) {
            RadioButton button = new RadioButton(this);
            ids[i] = View.generateViewId();
            button.setId(ids[i]);
            button.setText(labels[i]);
            button.setTextColor(INK);
            choices.addView(button);
            if (modes[i].equals(account.lockMode())) choices.check(ids[i]);
        }
        choices.setOnCheckedChangeListener((group, checked) -> {
            for (int i = 0; i < ids.length; i++) {
                if (checked == ids[i] && !modes[i].equals(account.lockMode())) {
                    chooseLockMode(account, modes[i]);
                    return;
                }
            }
        });
        lockCard.addView(choices);
        lockCard.addView(colored("Phone screen lock uses your device PIN, pattern, password or supported biometrics. " +
                "Don't lock keeps this device signed in, including after the app closes.", 12, MUTED));
        entries.addView(lockCard);
        gap(entries, 12);

        LinearLayout privacy = card();
        privacy.addView(bold("Privacy", 16, INK));
        android.widget.Switch screenshots = new android.widget.Switch(this);
        screenshots.setText("Block screenshots & hide in recent apps");
        screenshots.setTextColor(INK);
        screenshots.setChecked(account.blockScreenshots());
        screenshots.setOnCheckedChangeListener((button, checked) -> {
            try {
                account.setBlockScreenshots(checked);
                Privacy.apply(this);
            } catch (IllegalStateException e) {
                button.setOnCheckedChangeListener(null);
                button.setChecked(account.blockScreenshots());
                Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                refreshEntries();
            }
        });
        privacy.addView(screenshots);
        privacy.addView(colored("When on, screenshots and screen recording are blocked and recent-app previews are hidden.",
                12, MUTED));
        entries.addView(privacy);
        gap(entries, 12);

        LinearLayout credentials = card();
        credentials.addView(bold("Change username or password", 16, INK));
        credentials.addView(colored("Signed in as \"" + account.username() + "\".", 12, MUTED));
        EditText current = securityInput("Current password", true);
        EditText name = securityInput("Username", false);
        name.setText(account.username());
        EditText newPassword = securityInput("New password (optional, at least 8 characters)", true);
        EditText confirm = securityInput("Confirm new password", true);
        credentials.addView(current);
        credentials.addView(name);
        credentials.addView(newPassword);
        credentials.addView(confirm);
        CheckBox showPasswords = new CheckBox(this);
        showPasswords.setText("Show passwords");
        showPasswords.setTextColor(INK);
        showPasswords.setOnCheckedChangeListener((button, checked) -> {
            for (EditText field : new EditText[]{current, newPassword, confirm}) {
                int position = field.getSelectionStart();
                field.setInputType(InputType.TYPE_CLASS_TEXT | (checked
                        ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD : InputType.TYPE_TEXT_VARIATION_PASSWORD));
                field.setSelection(Math.max(0, Math.min(position, field.length())));
            }
        });
        credentials.addView(showPasswords);
        TextView error = colored("", 12, dark ? 0xffffaaa2 : 0xffa23232);
        credentials.addView(error);
        Button update = actionButton("Update login", true);
        update.setOnClickListener(v -> updateCredentials(account, current, name, newPassword, confirm, error, update));
        credentials.addView(update, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48)));
        entries.addView(credentials);
        gap(entries, 12);
        settingsButton("Remove local login account", this::confirmRemoveLocalAccount);
        gap(entries, 12);

        LinearLayout protection = card();
        protection.addView(bold("How your login is protected", 16, INK));
        gap(protection, 6);
        protection.addView(colored("Your password is not stored. A salted password verifier is encrypted with an " +
                "Android Keystore key; hardware protection depends on your device. " +
                "After five incorrect attempts, the wait increases with further attempts.\n\n" +
                "Phone and biometric checks are performed by Android. There is no online password recovery. " +
                "If you forget your password, clearing app data deletes the local ledger; only a previously saved " +
                "backup can restore it. The app lock does not encrypt ledger data or exported files." +
                (account.needsProtectionUpgrade() ? "\n\nYour existing verifier still needs a protection upgrade; " +
                        "sign in with your password or update your login to retry." : ""), 12, MUTED));
        entries.addView(protection);
        gap(entries, 12);
        settingsButton("Lock now", () -> {
            try {
                account.signOut();
                root.setVisibility(View.INVISIBLE);
                startActivity(new Intent(this, LoginActivity.class));
                finish();
            } catch (IllegalStateException e) {
                Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private EditText securityInput(String hint, boolean secret) {
        EditText field = new EditText(this);
        field.setHint(hint);
        field.setContentDescription(hint);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT |
                (secret ? InputType.TYPE_TEXT_VARIATION_PASSWORD : InputType.TYPE_TEXT_VARIATION_NORMAL));
        field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(secret ? 256 : 64)});
        if (secret) field.setSaveEnabled(false);
        return field;
    }

    private void confirmRemoveLocalAccount() {
        LocalAccount account = new LocalAccount(this);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(24), dp(8), dp(24), 0);
        form.addView(colored("Your ledger and settings will stay on this device. " +
                "After removal, anyone with access to the app can create a new login and open the ledger. " +
                "Biometric login and lock preferences will be reset.", 14, MUTED));
        EditText password = securityInput("Current password", true);
        form.addView(password);
        TextView error = colored("", 12, dark ? 0xffffaaa2 : 0xffa23232);
        form.addView(error);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Remove local login?")
                .setView(form).setNegativeButton("Cancel", null)
                .setPositiveButton("Remove login", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            char[] secret = password.getText().toString().toCharArray();
            Button remove = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            remove.setEnabled(false);
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
            dialog.setCancelable(false);
            error.setText("");
            new Thread(() -> {
                boolean removed = false;
                String problem = null;
                try {
                    removed = account.removeWithPassword(secret);
                    if (!removed) problem = account.remainingLockoutMillis() > 0
                            ? account.lockoutMessage() : "Current password is incorrect.";
                } catch (IllegalStateException e) {
                    android.util.Log.e("SmsLedger", "Could not remove local login", e);
                    problem = e.getMessage();
                } finally {
                    java.util.Arrays.fill(secret, '\0');
                }
                boolean success = removed;
                String message = problem;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (success || !account.exists() || !LocalAccount.isUnlocked()) {
                        dialog.dismiss();
                        openLoginSetup(success ? "Login removed. Create a new account." : message);
                    } else {
                        remove.setEnabled(true);
                        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);
                        dialog.setCancelable(true);
                        password.setText("");
                        error.setText(message);
                    }
                });
            }).start();
        }));
        dialog.show();
    }

    private void openLoginSetup(String message) {
        if (message != null) Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        Intent login = new Intent(this, LoginActivity.class);
        login.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(login);
        finish();
    }

    private void chooseLockMode(LocalAccount account, String mode) {
        if (mode.equals("device") && !PhoneScreenUnlock.available(this)) {
            new AlertDialog.Builder(this).setTitle("Phone screen lock required")
                    .setMessage("Set a PIN, pattern or password in your phone settings first.")
                    .setPositiveButton("OK", (dialog, which) -> refreshEntries()).show();
            return;
        }
        if (mode.equals("none") || mode.equals("device")) {
            new AlertDialog.Builder(this)
                    .setTitle(mode.equals("none") ? "Stay signed in?" : "Use phone screen lock?")
                    .setMessage(mode.equals("none")
                            ? "Anyone with access to this device can open your ledger. " +
                              "You can use Lock now to require sign-in again."
                            : "Anyone who can unlock this phone can open your ledger. " +
                              "If the phone lock is removed, your KhataSathi password is still required.")
                    .setNegativeButton("Cancel", (dialog, which) -> refreshEntries())
                    .setOnCancelListener(dialog -> refreshEntries())
                    .setPositiveButton("Continue", (dialog, which) -> saveLockMode(account, mode)).show();
        } else {
            saveLockMode(account, mode);
        }
    }

    private void saveLockMode(LocalAccount account, String mode) {
        try {
            account.setLockMode(mode);
        } catch (IllegalStateException e) {
            Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
        }
        refreshEntries();
    }

    private void updateCredentials(LocalAccount account, EditText current, EditText name, EditText newPassword,
                                   EditText confirm, TextView error, Button update) {
        char[] oldSecret = current.getText().toString().toCharArray();
        char[] newSecret = newPassword.getText().toString().toCharArray();
        char[] repeated = confirm.getText().toString().toCharArray();
        String newName = name.getText().toString();
        boolean matches = java.util.Arrays.equals(newSecret, repeated);
        java.util.Arrays.fill(repeated, '\0');
        if (!matches) {
            java.util.Arrays.fill(oldSecret, '\0');
            java.util.Arrays.fill(newSecret, '\0');
            error.setText("New passwords do not match.");
            return;
        }
        update.setEnabled(false);
        error.setText("");
        new Thread(() -> {
            boolean changed = false;
            String problem = null;
            try {
                changed = account.changeCredentials(oldSecret, newName, newSecret);
                if (!changed) problem = account.remainingLockoutMillis() > 0
                        ? account.lockoutMessage() : "Current password is incorrect.";
            } catch (IllegalArgumentException | IllegalStateException e) {
                android.util.Log.e("SmsLedger", "Could not update local login", e);
                problem = e.getMessage();
            } finally {
                java.util.Arrays.fill(oldSecret, '\0');
                java.util.Arrays.fill(newSecret, '\0');
            }
            boolean success = changed;
            String message = problem;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                update.setEnabled(true);
                current.setText("");
                newPassword.setText("");
                confirm.setText("");
                if (success) {
                    Toast.makeText(this, "Login updated.", Toast.LENGTH_SHORT).show();
                    if (screen == Screen.SECURITY && LocalAccount.isUnlocked()) refreshEntries();
                } else {
                    error.setText(message);
                    if (screen != Screen.SECURITY) Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    private void chooseTransactionHandling() {
        TransactionHandling[] modes = TransactionHandling.values();
        String[] labels = new String[modes.length];
        for (int i = 0; i < modes.length; i++) labels[i] = modes[i].label;
        new AlertDialog.Builder(this).setTitle("Transaction handling")
                .setSingleChoiceItems(labels, transactionHandling.ordinal(), (dialog, selected) -> {
                    try (LedgerDatabase database = new LedgerDatabase(this)) {
                        database.setTransactionHandling(modes[selected]);
                        dialog.dismiss();
                        refreshEntries();
                    } catch (IllegalStateException e) {
                        Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                    } catch (RuntimeException e) {
                        android.util.Log.e("SmsLedger", "Could not save transaction handling", e);
                        Toast.makeText(this, "Could not save transaction handling.", Toast.LENGTH_LONG).show();
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private String themeLabel(String mode) {
        return mode.equals("light") ? "Light" : mode.equals("dark") ? "Dark" : "Match system";
    }

    private void chooseTheme() {
        String[] modes = {"system", "light", "dark"};
        int current = java.util.Arrays.asList(modes).indexOf(AppTheme.mode(this));
        new AlertDialog.Builder(this).setTitle("Theme")
                .setSingleChoiceItems(new String[]{"Match system", "Light", "Dark"}, current, (dialog, selected) -> {
                    try {
                        AppTheme.setMode(this, modes[selected]);
                        dialog.dismiss();
                        recreate();
                    } catch (IllegalStateException e) {
                        Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void changeBiometric() {
        LocalAccount account = new LocalAccount(this);
        if (account.biometricEnabled()) {
            new AlertDialog.Builder(this).setTitle("Turn off biometric login?")
                    .setMessage("You can still sign in using your local password.")
                    .setNegativeButton("Cancel", null).setPositiveButton("Turn off", (dialog, which) -> {
                        try {
                            account.setBiometricEnabled(false);
                            refreshEntries();
                        } catch (IllegalStateException e) {
                            Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    }).show();
            return;
        }
        BiometricUnlock.authenticate(this, true, new BiometricUnlock.Callback() {
            @Override public void success() {
                if (isFinishing() || isDestroyed()) return;
                try {
                    account.setBiometricEnabled(true);
                    Toast.makeText(MainActivity.this, "Biometric login enabled.", Toast.LENGTH_SHORT).show();
                    if (LocalAccount.isUnlocked()) refreshEntries();
                } catch (IllegalStateException e) {
                    Toast.makeText(MainActivity.this, e.getMessage(), Toast.LENGTH_LONG).show();
                }
            }
            @Override public void error(String message) {
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void renderAbout() {
        sectionTitle("About KhataSathi", null);
        settingsButton("Back to settings", () -> navigate(Screen.SETTINGS));
        gap(entries, 12);

        LinearLayout hero = card();
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(dp(20), dp(28), dp(20), dp(28));
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
        icon.setContentDescription(getString(R.string.app_logo_description));
        hero.addView(icon, new LinearLayout.LayoutParams(dp(88), dp(88)));
        gap(hero, 14);
        TextView name = bold(getString(R.string.app_name), 23, INK);
        name.setGravity(Gravity.CENTER);
        hero.addView(name);
        TextView tagline = colored("Your book keeping companion", 14, MUTED);
        tagline.setGravity(Gravity.CENTER);
        hero.addView(tagline);
        gap(hero, 12);
        try {
            String version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            TextView versionLabel = bold("VERSION " + version, 11, TEAL);
            versionLabel.setGravity(Gravity.CENTER);
            versionLabel.setPadding(dp(12), dp(6), dp(12), dp(6));
            versionLabel.setBackground(rounded(PALE_TEAL, 20));
            hero.addView(versionLabel);
        } catch (PackageManager.NameNotFoundException e) {
            android.util.Log.e("SmsLedger", "Could not load app information", e);
            Toast.makeText(this, "Could not load app information.", Toast.LENGTH_LONG).show();
        }
        entries.addView(hero);
        gap(entries, 12);

        LinearLayout description = card();
        description.addView(bold("A clearer picture of your money", 16, INK));
        gap(description, 8);
        description.addView(colored("KhataSathi helps you keep track of your transactions, accounts, " +
                "categories and loans in one place. Import transaction SMS and organize your records " +
                "to make everyday bookkeeping simpler.", 14, MUTED));
        gap(description, 14);
        description.addView(bold("Made for your privacy", 15, INK));
        gap(description, 6);
        description.addView(colored("Your ledger stays on this device. The app lock does not encrypt " +
                "ledger data or exported files, so keep your backups somewhere safe.", 13, MUTED));
        entries.addView(description);
        gap(entries, 12);

        LinearLayout credit = card();
        credit.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView developer = bold(getString(R.string.developer_credit), 13, INK);
        developer.setGravity(Gravity.CENTER);
        credit.addView(developer);
        gap(credit, 6);
        TextView copyright = colored(getString(R.string.copyright_notice), 12, MUTED);
        copyright.setGravity(Gravity.CENTER);
        credit.addView(copyright);
        entries.addView(credit);
        gap(entries, 8);
        settingsButton("Contact developer: arunkr.basnet@gmail.com", this::contactDeveloper);
    }

    private void contactDeveloper() {
        Intent email = new Intent(Intent.ACTION_SENDTO,
                Uri.fromParts("mailto", "arunkr.basnet@gmail.com", null));
        email.putExtra(Intent.EXTRA_SUBJECT, "KhataSathi");
        try {
            startActivity(email);
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(this, "No email app found. Email arunkr.basnet@gmail.com", Toast.LENGTH_LONG).show();
        }
    }

    private void detachButton(Button button) {
        if (button.getParent() instanceof ViewGroup) {
            ((ViewGroup) button.getParent()).removeView(button);
        }
    }

    private void renderImportRange() {
        android.content.SharedPreferences settings = getSharedPreferences("settings", MODE_PRIVATE);
        String[] values = {"ALL", "THREE_MONTHS", "SIX_MONTHS", "ONE_YEAR", "CUSTOM"};
        String[] labels = {"All time", "Last 3 months", "Last 6 months", "Last 1 year", "Custom start date"};
        String current = settings.getString("sms_lookback", "ALL");
        entries.addView(colored("Import lookback", 12, MUTED));
        Spinner range = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        range.setAdapter(adapter);
        for (int i = 0; i < values.length; i++) if (values[i].equals(current)) range.setSelection(i);
        range.setContentDescription("SMS import lookback");
        range.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (!values[position].equals(settings.getString("sms_lookback", "ALL"))) {
                    settings.edit().putString("sms_lookback", values[position]).apply();
                    refreshEntries();
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        entries.addView(range);
        if ("CUSTOM".equals(current)) {
            String saved = settings.getString("sms_custom_start", null);
            settingsButton(saved == null ? "Choose custom start date" :
                    "Custom start: " + CalendarDates.dateLabel(LocalDate.parse(saved), useNepali),
                    () -> chooseImportDate(saved));
            entries.addView(colored("Import messages will ask before removing all ledger transactions before this date. " +
                    "Refresh SMS never removes transactions.", 12, MUTED));
        }
    }

    private void chooseImportDate(String saved) {
        LocalDate initial = saved == null ? LocalDate.now().minusMonths(3) : LocalDate.parse(saved);
        java.util.function.Consumer<LocalDate> onSelected = date -> {
            if (date.isAfter(LocalDate.now())) {
                Toast.makeText(this, "The start date cannot be in the future.", Toast.LENGTH_LONG).show();
                return;
            }
            getSharedPreferences("settings", MODE_PRIVATE).edit().putString("sms_custom_start", date.toString()).apply();
            refreshEntries();
        };
        if (useNepali) {
            NepaliDatePicker.show(this, "Import start date", initial, onSelected);
        } else {
            DatePickerDialog picker = new DatePickerDialog(this,
                    (view, year, month, day) -> onSelected.accept(LocalDate.of(year, month + 1, day)),
                    initial.getYear(), initial.getMonthValue() - 1, initial.getDayOfMonth());
            picker.setTitle("Import start date (AD)");
            picker.show();
        }
    }

    private void confirmReset() {
        if (importing || fileBusy) {
            Toast.makeText(this, "Wait for the current operation to finish.", Toast.LENGTH_LONG).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Reset the app?")
                .setMessage("Permanently delete all transactions, accounts, wallets, loan accounts and custom " +
                        "categories, including settled loans, and your local login account? All app settings " +
                        "return to their defaults and automatic SMS is turned off. You will need to create " +
                        "a new login. This cannot be undone. " +
                        "Create a backup first if needed.\n\n" +
                        "SMS in your phone, existing backup files and Android permissions are not deleted.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Reset app", (dialog, which) -> resetApp())
                .show();
    }

    private void resetApp() {
        if (importing || fileBusy) {
            Toast.makeText(this, "Wait for the current operation to finish.", Toast.LENGTH_LONG).show();
            return;
        }
        fileBusy = true;
        progressDialog = new AlertDialog.Builder(this).setMessage("Resetting app...")
                .setCancelable(false).create();
        progressDialog.show();
        Context app = getApplicationContext();
        new Thread(() -> {
            String error = null;
            try (LedgerDatabase database = new LedgerDatabase(app)) {
                LedgerReset.resetApp(app, database);
            } catch (RuntimeException e) {
                android.util.Log.e("SmsLedger", "Could not reset the app", e);
                error = e instanceof IllegalStateException && e.getMessage() != null
                        ? e.getMessage() : "Could not reset the app.";
            }
            final String result = error;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    LedgerChanges.notifyChanged();
                    return;
                }
                fileBusy = false;
                if (progressDialog != null) {
                    progressDialog.dismiss();
                    progressDialog = null;
                }
                updateAutomaticButton();
                if (result == null) {
                    openLoginSetup("App reset complete. Create a new account.");
                    return;
                } else if (!new LocalAccount(this).exists()) {
                    openLoginSetup(result);
                    return;
                } else {
                    new AlertDialog.Builder(this).setTitle("Reset incomplete").setMessage(result)
                            .setPositiveButton("OK", null).show();
                }
                refreshEntries();
            });
        }).start();
    }

    private void settingsButton(String label, Runnable action) {
        entries.addView(listRow(label, null, null, action));
        gap(entries, 3);
    }

    private void colorSettingsButton(String label, Integer color, Runnable action) {
        String colorName = CategoryColors.NAMES[CategoryColors.indexOf(color)];
        LinearLayout row = listRow(label + ": " + colorName, null, null, action);
        TextView swatch = bold(color == null ? "-" : "", 12, MUTED);
        swatch.setGravity(Gravity.CENTER);
        swatch.setBackground(rounded(color == null ? BACKGROUND : color, 8));
        swatch.setContentDescription("Color " + colorName);
        row.addView(swatch, row.getChildCount() - 1, new LinearLayout.LayoutParams(dp(24), dp(24)));
        entries.addView(row);
        gap(entries, 3);
    }

    private static final class RuleDraft {
        boolean enabled;
        String minimum;
        String maximum;
        String currency;
        String category;
    }

    private static void writeRuleDraft(Bundle state, String prefix, RuleDraft draft) {
        state.putBoolean(prefix + "enabled", draft.enabled);
        state.putString(prefix + "minimum", draft.minimum);
        state.putString(prefix + "maximum", draft.maximum);
        state.putString(prefix + "currency", draft.currency);
        state.putString(prefix + "category", draft.category);
    }

    private static RuleDraft readRuleDraft(Bundle state, String prefix) {
        RuleDraft draft = new RuleDraft();
        draft.enabled = state.getBoolean(prefix + "enabled");
        draft.minimum = state.getString(prefix + "minimum", "0");
        draft.maximum = state.getString(prefix + "maximum", "");
        draft.currency = state.getString(prefix + "currency", "NPR");
        draft.category = state.getString(prefix + "category", "");
        return draft;
    }

    private void renderCategoryRules(LedgerDatabase database) {
        sectionTitle("Default import categories", "Rules for SMS and matching existing transactions.");
        settingsButton("Back to settings", () -> navigate(Screen.SETTINGS));
        entries.addView(colored("Set an inclusive amount range and category for each direction. " +
                "Only matching transactions in the selected currency are categorized. " +
                "Saving a changed rule also updates matching existing records, including manual categories. " +
                "Unchanged or disabled rules do not update existing records.", 12, MUTED));
        gap(entries, 12);
        depositRuleEditor = new RuleEditor(true, database.categoryRule(true), depositRuleDraft,
                database.categories(true));
        withdrawalRuleEditor = new RuleEditor(false, database.categoryRule(false), withdrawalRuleDraft,
                database.categories(false));
        LinearLayout tabs = new LinearLayout(this);
        tabs.setPadding(dp(3), dp(3), dp(3), dp(3));
        tabs.setBackground(rounded(BACKGROUND, 14));
        for (boolean deposit : new boolean[]{true, false}) {
            boolean selected = depositRuleSelected == deposit;
            Button tab = actionButton(deposit ? "Deposits" : "Withdrawals", selected);
            styleRuleButton(tab, deposit, selected);
            tab.setSelected(selected);
            tab.setContentDescription((deposit ? "Deposit defaults" : "Withdrawal defaults") +
                    (selected ? ", selected" : ""));
            tab.setOnClickListener(v -> {
                if (depositRuleSelected != deposit) {
                    depositRuleSelected = deposit;
                    refreshEntries();
                }
            });
            tabs.addView(tab, new LinearLayout.LayoutParams(0, dp(40), 1));
        }
        entries.addView(tabs);
        gap(entries, 12);
        depositRuleEditor.form.setVisibility(depositRuleSelected ? View.VISIBLE : View.GONE);
        withdrawalRuleEditor.form.setVisibility(depositRuleSelected ? View.GONE : View.VISIBLE);
        entries.addView(depositRuleEditor.form);
        entries.addView(withdrawalRuleEditor.form);
        gap(entries, 12);
        Button save = actionButton("Save default categories", true);
        styleRuleButton(save, depositRuleSelected, true);
        save.setOnClickListener(v -> {
            if (importing || fileBusy) {
                Toast.makeText(this, "Wait for the current operation to finish.", Toast.LENGTH_LONG).show();
                return;
            }
            try {
                CategoryRule deposit = readRule(depositRuleEditor);
                CategoryRule withdrawal = readRule(withdrawalRuleEditor);
                try (LedgerDatabase ledger = new LedgerDatabase(this)) {
                    if (ledger.hasChangedEnabledCategoryRules(deposit, withdrawal)) {
                        new AlertDialog.Builder(this).setTitle("Update matching transactions?")
                                .setMessage("Changed rules will replace categories on all matching existing " +
                                        "transactions, including manually categorized and loan-linked records. " +
                                        "Records outside the new rules will not change.")
                                .setNegativeButton("Cancel", null)
                                .setPositiveButton("Save and update",
                                        (dialog, which) -> saveDefaultCategories(deposit, withdrawal, true))
                                .show();
                    } else {
                        saveDefaultCategories(deposit, withdrawal, false);
                    }
                }
            } catch (IllegalArgumentException e) {
                Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
            } catch (RuntimeException e) {
                android.util.Log.e("SmsLedger", "Could not save default categories", e);
                Toast.makeText(this, "Could not save default categories. Check that the selected categories still exist.",
                        Toast.LENGTH_LONG).show();
            }
        });
        entries.addView(save, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44)));
    }

    private void saveDefaultCategories(CategoryRule deposit, CategoryRule withdrawal, boolean confirmed) {
        if (importing || fileBusy) {
            Toast.makeText(this, "Wait for the current operation to finish.", Toast.LENGTH_LONG).show();
            return;
        }
        try (LedgerDatabase ledger = new LedgerDatabase(this)) {
            int updated = ledger.saveCategoryRulesAndApply(deposit, withdrawal, confirmed);
            depositRuleDraft = withdrawalRuleDraft = null;
            depositRuleEditor = withdrawalRuleEditor = null;
            Toast.makeText(this, "Default categories saved. Updated " + updated + " transactions.",
                    Toast.LENGTH_LONG).show();
            refreshEntries();
        } catch (IllegalArgumentException e) {
            Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
        } catch (IllegalStateException e) {
            Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
        } catch (RuntimeException e) {
            android.util.Log.e("SmsLedger", "Could not save default categories", e);
            Toast.makeText(this, "Could not save default categories. Check that the selected categories still exist.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private CategoryRule readRule(RuleEditor editor) {
        try {
            return editor.read();
        } catch (IllegalArgumentException e) {
            if (depositRuleSelected != editor.deposit) {
                depositRuleSelected = editor.deposit;
                refreshEntries();
            }
            throw e;
        }
    }

    private void styleRuleButton(Button button, boolean deposit, boolean selected) {
        int accent = deposit ? TEAL : dark ? 0xffffaaa2 : 0xff993c34;
        int pale = deposit ? PALE_TEAL : dark ? 0xff4a2928 : 0xffe8cfca;
        button.setTextColor(selected ? (dark ? 0xff102421 : Color.WHITE) : accent);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22087d73),
                rounded(selected ? accent : pale, 14), null));
    }

    private final class RuleEditor {
        final boolean deposit;
        final LinearLayout form;
        final CheckBox enabled;
        final EditText minimum;
        final EditText maximum;
        final Spinner currency;
        final Spinner category;

        RuleEditor(boolean deposit, CategoryRule rule, RuleDraft draft, List<String> categories) {
            this.deposit = deposit;
            String label = deposit ? "Deposit" : "Withdrawal";
            form = card();
            int accent = deposit ? TEAL : dark ? 0xffffaaa2 : 0xff993c34;
            form.addView(bold(label.toUpperCase(Locale.ROOT), 12, accent));
            enabled = new CheckBox(MainActivity.this);
            enabled.setText("Apply default category to " + label.toLowerCase(Locale.ROOT) + "s");
            enabled.setButtonTintList(ColorStateList.valueOf(accent));
            enabled.setChecked(draft != null ? draft.enabled : rule != null);
            form.addView(enabled);
            form.addView(colored("Currency", 12, MUTED));
            currency = new Spinner(MainActivity.this);
            ArrayAdapter<String> currencies = new ArrayAdapter<>(MainActivity.this,
                    android.R.layout.simple_spinner_item, new String[]{"NPR", "USD"});
            currencies.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            currency.setAdapter(currencies);
            String selectedCurrency = draft != null ? draft.currency : rule == null ? "NPR" : rule.currency;
            currency.setSelection("USD".equals(selectedCurrency) ? 1 : 0);
            currency.setContentDescription(label + " rule currency");
            form.addView(currency);
            minimum = amountInput(label + " minimum amount", draft != null ? draft.minimum :
                    rule == null ? "0" : LedgerTotals.format(java.math.BigInteger.valueOf(rule.minimum)));
            maximum = amountInput(label + " maximum amount", draft != null ? draft.maximum :
                    rule == null ? "" : LedgerTotals.format(java.math.BigInteger.valueOf(rule.maximum)));
            form.addView(colored("Minimum amount (inclusive)", 12, MUTED));
            form.addView(minimum);
            form.addView(colored("Maximum amount (inclusive)", 12, MUTED));
            form.addView(maximum);
            form.addView(colored("Category", 12, MUTED));
            category = new Spinner(MainActivity.this);
            List<String> options = new ArrayList<>();
            options.add("Choose category");
            options.addAll(categories);
            ArrayAdapter<String> categoryAdapter = new ArrayAdapter<>(MainActivity.this,
                    android.R.layout.simple_spinner_item, options);
            categoryAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            category.setAdapter(categoryAdapter);
            String selectedCategory = draft != null ? draft.category : rule == null ? "" : rule.category;
            for (int i = 1; i < options.size(); i++) {
                if (options.get(i).equalsIgnoreCase(selectedCategory)) category.setSelection(i);
            }
            category.setContentDescription(label + " rule category");
            form.addView(category);
        }

        private EditText amountInput(String hint, String value) {
            EditText input = new EditText(MainActivity.this);
            input.setSingleLine(true);
            input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
            input.setHint(hint);
            input.setText(value);
            input.setContentDescription(hint);
            return input;
        }

        RuleDraft snapshot() {
            RuleDraft draft = new RuleDraft();
            draft.enabled = enabled.isChecked();
            draft.minimum = minimum.getText().toString();
            draft.maximum = maximum.getText().toString();
            draft.currency = (String) currency.getSelectedItem();
            draft.category = category.getSelectedItemPosition() > 0 ? (String) category.getSelectedItem() : "";
            return draft;
        }

        CategoryRule read() {
            if (!enabled.isChecked()) return null;
            long min = readAmount(minimum, true);
            long max = readAmount(maximum, false);
            if (min > max) {
                maximum.setError("Maximum must be at least the minimum");
                throw new IllegalArgumentException("The maximum must be at least the minimum.");
            }
            if (category.getSelectedItemPosition() <= 0) {
                throw new IllegalArgumentException("Choose a category for each enabled rule.");
            }
            return new CategoryRule(deposit, (String) currency.getSelectedItem(), min, max,
                    (String) category.getSelectedItem());
        }

        private long readAmount(EditText input, boolean allowZero) {
            String value = input.getText().toString().trim();
            if (allowZero && value.matches("0+(\\.0{1,2})?")) return 0;
            try {
                return TransactionParser.parseAmount(value);
            } catch (IllegalArgumentException e) {
                input.setError(allowZero ? "Enter zero or a positive amount" : "Enter a positive amount");
                throw new IllegalArgumentException("Enter valid amounts with at most two decimals.");
            }
        }
    }

    private void renderCategories(LedgerDatabase database) {
        sectionTitle("Categories", "Organize income and expenses separately.");
        settingsButton("Back to settings", () -> navigate(Screen.SETTINGS));
        gap(entries, 10);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setPadding(dp(3), dp(3), dp(3), dp(3));
        tabs.setBackground(rounded(BACKGROUND, 14));
        for (boolean deposit : new boolean[]{true, false}) {
            boolean selected = incomeCategoriesSelected == deposit;
            Button tab = actionButton(deposit ? "Income" : "Expenses", selected);
            styleRuleButton(tab, deposit, selected);
            tab.setSelected(selected);
            tab.setContentDescription((deposit ? "Income categories" : "Expense categories") +
                    (selected ? ", selected" : ""));
            tab.setOnClickListener(v -> {
                if (incomeCategoriesSelected != deposit) {
                    incomeCategoriesSelected = deposit;
                    contentScroll.scrollTo(0, 0);
                    refreshEntries();
                }
            });
            tabs.addView(tab, new LinearLayout.LayoutParams(0, dp(40), 1));
        }
        entries.addView(tabs);
        gap(entries, 12);
        boolean deposit = incomeCategoriesSelected;
        Button create = actionButton(deposit ? "Add income category" : "Add expense category", true);
        styleRuleButton(create, deposit, true);
        create.setOnClickListener(v -> editCategory(null, deposit));
        entries.addView(create, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44)));
        gap(entries, 8);
        java.util.Map<String, Integer> categories = database.categoryColors(deposit);
        if (categories.isEmpty()) {
            entries.addView(emptyCard("No categories yet", "Add a category to organize your transactions."));
            return;
        }
        LinearLayout group = card();
        group.setPadding(0, 0, 0, 0);
        int i = 0;
        for (java.util.Map.Entry<String, Integer> item : categories.entrySet()) {
            String category = item.getKey();
            Integer color = item.getValue();
            String colorName = CategoryColors.NAMES[CategoryColors.indexOf(color)];
            LinearLayout row = listRow(category, "Color: " + colorName, null,
                    categoryIcon(category, deposit), deposit, () ->
                    new AlertDialog.Builder(this).setTitle(category)
                            .setItems(new String[]{"Rename", "Change color", "Delete"}, (dialog, choice) -> {
                                if (choice == 0) editCategory(category, deposit);
                                else if (choice == 1) chooseCategoryColor(category, deposit, color);
                                else confirmDeleteCategory(category, deposit);
                            }).setNegativeButton("Cancel", null).show());
            if (color != null) {
                ImageView icon = (ImageView) row.getChildAt(0);
                icon.setColorFilter(color);
                icon.setBackground(rounded(CategoryColors.background(color), 10));
            }
            group.addView(row);
            if (++i < categories.size()) addDivider(group);
        }
        entries.addView(group);
    }

    private int categoryIcon(String category, boolean deposit) {
        switch (category.trim().toLowerCase(Locale.ROOT)) {
            case "salary": return R.drawable.ic_category_salary;
            case "business": return R.drawable.ic_category_business;
            case "gift": return R.drawable.ic_category_gift;
            case "transfer": return R.drawable.ic_category_transfer;
            case "food & dining": return R.drawable.ic_category_food;
            case "shopping": return R.drawable.ic_category_shopping;
            case "bills & utilities": return R.drawable.ic_category_bill;
            case "transport": return R.drawable.ic_category_transport;
            case "other income":
            case "other expense": return deposit ? R.drawable.ic_arrow_up : R.drawable.ic_arrow_down;
            default: return R.drawable.ic_category_custom;
        }
    }

    private void confirmDeleteCategory(String category, boolean deposit) {
        new AlertDialog.Builder(this).setTitle("Delete category?")
                .setMessage("Transactions in \"" + category + "\" will become Uncategorized. " +
                        "Amounts and inclusion will not change.")
                .setNegativeButton("Cancel", null).setPositiveButton("Delete", (dialog, which) -> {
                    try (LedgerDatabase db = new LedgerDatabase(this)) {
                        db.deleteCategory(category, deposit);
                        refreshEntries();
                    } catch (RuntimeException e) {
                        android.util.Log.e("SmsLedger", "Could not delete category", e);
                        Toast.makeText(this, "Could not delete category.", Toast.LENGTH_LONG).show();
                    }
                }).show();
    }

    private void editCategory(String current, boolean deposit) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("Category name");
        if (current != null) input.setText(current);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), 0, dp(20), 0);
        form.addView(input);
        Spinner color = new Spinner(this);
        if (current == null) {
            form.addView(colored("Category color", 12, MUTED));
            color.setAdapter(categoryColorAdapter());
            color.setContentDescription("Category color");
            form.addView(color);
        }
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(current == null ? "Add category" : "Rename category")
                .setView(form).setNegativeButton("Cancel", null).setPositiveButton("Save", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty() || name.equalsIgnoreCase("Uncategorized")) {
                input.setError("Enter a category name other than Uncategorized");
                return;
            }
            try (LedgerDatabase db = new LedgerDatabase(this)) {
                if (current == null) {
                    for (String existing : db.categories(deposit)) {
                        if (existing.equalsIgnoreCase(name)) {
                            input.setError("This category already exists");
                            return;
                        }
                    }
                    db.addCategory(name, deposit, CategoryColors.VALUES[color.getSelectedItemPosition()]);
                } else db.renameCategory(current, name, deposit);
                dialog.dismiss();
                refreshEntries();
            } catch (SQLiteConstraintException e) {
                input.setError("This category already exists");
            } catch (RuntimeException e) {
                android.util.Log.e("SmsLedger", "Could not save category", e);
                Toast.makeText(this, "Could not save category.", Toast.LENGTH_LONG).show();
            }
        }));
        dialog.show();
    }

    private ArrayAdapter<String> categoryColorAdapter() {
        return new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, CategoryColors.NAMES) {
            @Override public View getView(int position, View convertView, ViewGroup parent) {
                return colorOption(position);
            }
            @Override public View getDropDownView(int position, View convertView, ViewGroup parent) {
                return colorOption(position);
            }
        };
    }

    private View colorOption(int position) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(8), dp(12), dp(8));
        Integer color = CategoryColors.VALUES[position];
        TextView swatch = colored(color == null ? "-" : "", 14, MUTED);
        swatch.setGravity(Gravity.CENTER);
        swatch.setBackground(rounded(color == null ? BACKGROUND : color, 12));
        row.addView(swatch, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView label = colored(CategoryColors.NAMES[position], 15, INK);
        label.setPadding(dp(12), 0, 0, 0);
        row.addView(label);
        return row;
    }

    private void chooseCategoryColor(String category, boolean deposit, Integer color) {
        chooseColor("Category color: " + category, color, selected -> {
            try (LedgerDatabase db = new LedgerDatabase(this)) {
                db.setCategoryColor(category, deposit, selected);
            }
        });
    }

    private void confirmDelete(Long id, int count) {
        if (importing) {
            Toast.makeText(this, "Wait for the SMS import to finish.", Toast.LENGTH_LONG).show();
            return;
        }
        String title = id == null ? "Delete all transactions?" : "Delete this transaction?";
        String message = (id == null ? "Permanently delete " + count + " transactions?" :
                "Permanently delete this transaction?") +
                " This changes totals and loan balances. Profiles remain. " +
                "SMS still in your inbox may be imported again. Transactions linked to settled loans " +
                "require reopening the loan first.";
        new AlertDialog.Builder(this).setTitle(title).setMessage(message).setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (dialog, which) -> {
                    try (LedgerDatabase database = new LedgerDatabase(this)) {
                        int removed = database.deleteTransactions(id);
                        Toast.makeText(this, "Deleted " + removed + " transaction(s).", Toast.LENGTH_LONG).show();
                        refreshEntries();
                    } catch (IllegalStateException e) {
                        Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                    } catch (RuntimeException e) {
                        android.util.Log.e("SmsLedger", "Could not delete transactions", e);
                        Toast.makeText(this, "Could not delete transactions.", Toast.LENGTH_LONG).show();
                    }
                }).show();
    }

    private void chooseFile(int request) {
        if (fileBusy) {
            Toast.makeText(this, "Wait for the current file operation to finish.", Toast.LENGTH_LONG).show();
            return;
        }
        if (importing && (request == RESTORE_FILE || request == IMPORT_CSV || request == IMPORT_XLSX)) {
            Toast.makeText(this, "Wait for the SMS import to finish.", Toast.LENGTH_LONG).show();
            return;
        }
        boolean save = request == BACKUP_FILE || request == EXPORT_CSV || request == EXPORT_XLSX;
        Intent intent = new Intent(save ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        if (!save) intent.setType("*/*");
        else if (request == BACKUP_FILE) {
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_TITLE, "khatasathi-backup.json");
        } else if (request == EXPORT_CSV) {
            intent.setType("text/csv");
            intent.putExtra(Intent.EXTRA_TITLE, "khatasathi-transactions.csv");
        } else {
            intent.setType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            intent.putExtra(Intent.EXTRA_TITLE, "khatasathi-transactions.xlsx");
        }
        try {
            startActivityForResult(intent, request);
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(this, "No file picker is available.", Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REAUTH) {
            reauthPending = false;
            if (resultCode != RESULT_OK || !LocalAccount.isUnlocked()) {
                finish();
                return;
            }
            if (deferredRequest != -1) {
                int request = deferredRequest;
                int result = deferredResult;
                Intent deferred = deferredData;
                deferredRequest = -1;
                deferredData = null;
                onActivityResult(request, result, deferred);
            }
            return;
        }
        if (!LocalAccount.isUnlocked()) {
            deferredRequest = requestCode;
            deferredResult = resultCode;
            deferredData = data;
            return;
        }
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        if (requestCode < BACKUP_FILE || requestCode > IMPORT_XLSX) return;
        Uri uri = data.getData();
        if (requestCode == RESTORE_FILE) {
            new AlertDialog.Builder(this).setTitle("Replace current ledger?")
                    .setMessage("This permanently replaces the current ledger with the selected backup. " +
                            "Create a backup first if you need the current data. Continue?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Restore", (dialog, which) -> runFileOperation(requestCode, uri)).show();
        } else if (requestCode == IMPORT_CSV || requestCode == IMPORT_XLSX) {
            new AlertDialog.Builder(this).setTitle("Import transactions?")
                    .setMessage("The file must use the exported column format. Matching references are skipped. " +
                            "Account and loan profiles must already exist; linked settled loans must be reopened. " +
                            "All new rows are checked before changes are committed.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Import", (dialog, which) -> runFileOperation(requestCode, uri)).show();
        } else runFileOperation(requestCode, uri);
    }

    private void runFileOperation(int request, Uri uri) {
        if (fileBusy) {
            Toast.makeText(this, "Wait for the current file operation to finish.", Toast.LENGTH_LONG).show();
            return;
        }
        if (importing && (request == RESTORE_FILE || request == IMPORT_CSV || request == IMPORT_XLSX)) {
            Toast.makeText(this, "Wait for the SMS import to finish.", Toast.LENGTH_LONG).show();
            return;
        }
        fileBusy = true;
        progressDialog = new AlertDialog.Builder(this).setMessage("Working with file...")
                .setCancelable(false).create();
        progressDialog.show();
        Context app = getApplicationContext();
        new Thread(() -> {
            String result;
            try (LedgerDatabase database = new LedgerDatabase(app)) {
                if (request == BACKUP_FILE || request == EXPORT_CSV || request == EXPORT_XLSX) {
                    try (OutputStream output = app.getContentResolver().openOutputStream(uri, "wt")) {
                        if (output == null) throw new IOException("Unable to open the selected file.");
                        if (request == BACKUP_FILE) LedgerBackup.write(database, output);
                        else LedgerSpreadsheet.exportFile(database, output, request == EXPORT_XLSX);
                    }
                    result = "File saved.";
                } else {
                    try (InputStream input = app.getContentResolver().openInputStream(uri)) {
                        if (input == null) throw new IOException("Unable to open the selected file.");
                        if (request == RESTORE_FILE) {
                            LedgerBackup.restore(database, input);
                            result = "Backup restored.";
                        } else {
                            LedgerSpreadsheet.Result imported =
                                    LedgerSpreadsheet.importFile(database, input, request == IMPORT_XLSX);
                            result = "Imported " + imported.imported + " transactions; skipped " +
                                    imported.duplicates + " existing references.";
                        }
                    }
                }
            } catch (IOException e) {
                android.util.Log.e("SmsLedger", "File operation failed", e);
                result = "File operation failed: " + e.getMessage() +
                        (request == BACKUP_FILE || request == EXPORT_CSV || request == EXPORT_XLSX
                                ? " The destination file may be incomplete." : " No changes were committed.");
            } catch (JSONException | RuntimeException e) {
                android.util.Log.e("SmsLedger", "File operation failed", e);
                result = "File operation failed. Check the file format and try again." +
                        (request == BACKUP_FILE || request == EXPORT_CSV || request == EXPORT_XLSX
                                ? " The destination file may be incomplete." : " No changes were committed.");
            }
            String message = result;
            runOnUiThread(() -> {
                fileBusy = false;
                if (progressDialog != null) {
                    progressDialog.dismiss();
                    progressDialog = null;
                }
                if (isFinishing() || isDestroyed()) return;
                new AlertDialog.Builder(this).setTitle("File operation").setMessage(message)
                        .setPositiveButton("OK", null).show();
                refreshEntries();
            });
        }).start();
    }

    private void renderAccounts(List<LedgerDatabase.Account> accounts, List<LedgerDatabase.Entry> records) {
        sectionTitle("Accounts & wallets", "Manage accounts and choose which messages to import.");
        settingsButton("Back to settings", () -> navigate(Screen.SETTINGS));
        Button create = actionButton("Add account or wallet", true);
        create.setOnClickListener(v -> editAccount(null));
        entries.addView(create, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48)));
        gap(entries, 12);
        TextView explanation = colored("Use the account identifier as it appears in the SMS. " +
                "Some masked variants with matching visible digits may refer to the same profile; verify them. " +
                "Turning import off skips matching unimported messages, including older inbox messages. " +
                "Messages without a matching enabled profile are also skipped while any account is disabled. " +
                "Already imported records and totals are unchanged.", 12, MUTED);
        explanation.setLineSpacing(dp(2), 1f);
        entries.addView(explanation);
        long unresolved = getSharedPreferences("settings", MODE_PRIVATE).getLong("unresolved_sms_skipped", 0);
        if (unresolved > 0) {
            gap(entries, 8);
            entries.addView(colored(unresolved + " automatic messages skipped since the count was cleared " +
                    "because the account was unidentified or ambiguous. Review identifiers and import the inbox again.",
                    12, dark ? 0xffffaaa2 : 0xff8d413a));
            Button clear = actionButton("Clear skipped count", false);
            clear.setOnClickListener(v -> {
                synchronized (SmsReceiver.class) {
                    getSharedPreferences("settings", MODE_PRIVATE).edit().remove("unresolved_sms_skipped").apply();
                }
                refreshEntries();
            });
            entries.addView(clear, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(42)));
        }
        gap(entries, 18);
        if (accounts.isEmpty()) {
            entries.addView(emptyCard("No accounts yet",
                    "Add an account or import messages to create profiles for recognized identifiers."));
            return;
        }
        LinearLayout group = card();
        group.setPadding(0, 0, 0, 0);
        for (int i = 0; i < accounts.size(); i++) {
            LedgerDatabase.Account account = accounts.get(i);
            String description = account.identifiers.isEmpty() ? "No SMS identifier" :
                    "SMS: " + TextUtils.join(", ", account.identifiers);
            List<LedgerDatabase.Entry> linked = AccountRecords.forAccount(records, account.id);
            int included = 0;
            for (LedgerDatabase.Entry entry : linked) if (entry.included) included++;
            String inclusion = linked.isEmpty() ? "Transactions: no linked records" :
                    "Transactions: " + (included == 0 ? "none" : included == linked.size() ? "all" : "some") +
                            " use standard calculations (" + included + "/" + linked.size() + ")";
            String bank = AccountRecords.bankName(linked);
            LinearLayout row = listRow(accountLabel(account, bank, AccountRecords.senderNames(linked)), description, null, () -> {
                selectedAccountId = account.id;
                accountTransactionsExpanded = false;
                accountEditor = null;
                accountDraft = null;
                navigate(Screen.ACCOUNT_DETAIL);
            });
            LinearLayout labels = (LinearLayout) row.getChildAt(0);
            labels.addView(colored(inclusion, 12, MUTED));
            labels.addView(colored("SMS import: " + (account.importEnabled ? "on" : "off"), 12, MUTED));
            group.addView(row);
            if (i < accounts.size() - 1) addDivider(group);
        }
        entries.addView(group);
    }

    private void renderAccount(List<LedgerDatabase.Account> accounts, List<LedgerDatabase.Entry> records,
                               List<LedgerDatabase.Loan> loans) {
        LedgerDatabase.Account selected = null;
        for (LedgerDatabase.Account account : accounts) {
            if (account.id == selectedAccountId) selected = account;
        }
        if (selected == null) {
            sectionTitle("Account", null);
            settingsButton("Back to accounts", () -> navigate(Screen.ACCOUNTS));
            entries.addView(emptyCard("Account not found", "This profile is no longer available."));
            return;
        }
        LedgerDatabase.Account account = selected;
        List<LedgerDatabase.Entry> linked = AccountRecords.forAccount(records, account.id);
        String bank = AccountRecords.bankName(linked);
        List<String> senders = AccountRecords.senderNames(linked);
        sectionTitle(accountLabel(account, bank, senders), "Manage this account and its records.");
        settingsButton("Back to accounts", () -> navigate(Screen.ACCOUNTS));
        gap(entries, 12);
        entries.addView(bold("ACCOUNT SETTINGS", 11, MUTED));
        gap(entries, 8);
        accountEditor = new AccountEditor(account, accountDraft);
        entries.addView(accountEditor.form);
        Button save = actionButton("Save account settings", true);
        save.setOnClickListener(v -> accountEditor.submit(() -> {
            accountEditor = null;
            accountDraft = null;
        }));
        entries.addView(save, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44)));
        gap(entries, 12);
        entries.addView(bold("ACCOUNT IDENTIFIERS", 11, MUTED));
        if (account.identifiers.isEmpty()) {
            entries.addView(colored("No SMS identifiers.", 12, MUTED));
        } else {
            entries.addView(colored("Primary: " + account.identifier, 12, MUTED));
            for (int i = 1; i < account.identifiers.size(); i++) {
                String identifier = account.identifiers.get(i);
                settingsButton("Separate " + identifier, () -> confirmSeparateIdentifier(account, identifier));
            }
            if (account.identifiers.size() > 1) {
                entries.addView(colored("These identifiers stay merged unless you separate them.", 12, MUTED));
            }
            List<LedgerDatabase.Account> mergeCandidates = new ArrayList<>();
            for (LedgerDatabase.Account candidate : accounts) {
                if (candidate.id != account.id && candidate.identifier != null) mergeCandidates.add(candidate);
            }
            if (!mergeCandidates.isEmpty()) {
                settingsButton("Merge another account", () -> chooseAccountToMerge(account, mergeCandidates));
            }
        }
        if (bank != null) {
            gap(entries, 8);
            entries.addView(colored("Bank name detected from linked SMS. Verify it against your statement.", 12, MUTED));
        }
        if (!senders.isEmpty()) {
            gap(entries, 8);
            entries.addView(colored("SMS senders: " + android.text.TextUtils.join(", ", senders) +
                    ". Sender names are not verified.", 12, MUTED));
        }
        gap(entries, 18);
        entries.addView(bold("TRANSACTION CALCULATIONS", 11, MUTED));
        entries.addView(colored("Unchecked transactions follow Transaction handling in Settings.", 12, MUTED));
        int included = 0;
        for (LedgerDatabase.Entry entry : linked) if (entry.included) included++;
        boolean allIncluded = !linked.isEmpty() && included == linked.size();
        boolean mixed = included > 0 && included < linked.size();
        CheckBox includeAll = new CheckBox(this);
        includeAll.setText("Use standard calculations for all (" + included + "/" + linked.size() + ")");
        includeAll.setChecked(allIncluded);
        includeAll.setEnabled(!linked.isEmpty());
        includeAll.setOnClickListener(v -> {
            boolean desired = includeAll.isChecked();
            includeAll.setChecked(allIncluded);
            confirmAccountInclusion(account, desired);
        });
        entries.addView(includeAll);
        if (mixed) {
            entries.addView(colored("Some transactions use standard calculations. Check the box to mark all.", 12, MUTED));
            Button exclude = actionButton("Follow setting for all transactions", false);
            exclude.setOnClickListener(v -> confirmAccountInclusion(account, false));
            entries.addView(exclude, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(40)));
        }
        gap(entries, 18);
        settingsButton("Transactions (" + linked.size() + ") " +
                        (accountTransactionsExpanded ? "- Hide" : "- Show"), () -> {
            accountTransactionsExpanded = !accountTransactionsExpanded;
            refreshEntries();
        });
        if (accountTransactionsExpanded) {
            if (linked.isEmpty()) {
                entries.addView(emptyCard("No linked transactions", "Assign an account when reviewing a record."));
            } else {
                renderStatementSections(linked, loans, false);
            }
        }
        gap(entries, 18);
        entries.addView(bold("DANGER ZONE", 11, dark ? 0xffffaaa2 : 0xffa23232));
        settingsButton("Delete account and its transactions", () -> confirmDeleteAccount(account));
    }

    private void confirmDeleteAccount(LedgerDatabase.Account account) {
        if (importing || fileBusy) {
            Toast.makeText(this, "Wait for the current operation to finish.", Toast.LENGTH_LONG).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Delete account and transactions?")
                .setMessage("Permanently delete " + account.name + ", all its SMS identifiers and all " +
                        "transactions linked to this account? Other accounts and loan accounts remain, " +
                        "but totals and loan balances can change. Reopen settled loans first.\n\n" +
                        "SMS on your phone are not deleted. A later manual or automatic import can recreate " +
                        "the account and its transactions. Create a backup first if needed.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete account", (dialog, which) -> {
                    if (importing || fileBusy) {
                        Toast.makeText(this, "Wait for the current operation to finish.", Toast.LENGTH_LONG).show();
                        return;
                    }
                    try (LedgerDatabase database = new LedgerDatabase(this)) {
                        database.deleteAccount(account.id);
                        selectedAccountId = 0;
                        accountEditor = null;
                        accountDraft = null;
                        accountTransactionsExpanded = false;
                        navigate(Screen.ACCOUNTS);
                        Toast.makeText(this, "Account and linked transactions deleted.", Toast.LENGTH_LONG).show();
                    } catch (IllegalStateException e) {
                        Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                    } catch (RuntimeException e) {
                        android.util.Log.e("SmsLedger", "Could not delete account", e);
                        Toast.makeText(this, "Could not delete account and transactions.", Toast.LENGTH_LONG).show();
                    }
                }).show();
    }

    private String accountLabel(LedgerDatabase.Account account, String bank, List<String> senders) {
        String type = "bank".equals(account.kind) ? "Bank" : "wallet".equals(account.kind) ? "Wallet" : "Account";
        return AccountRecords.displayName(account.name, bank, senders) + " (" + type + ")";
    }

    private void confirmSeparateIdentifier(LedgerDatabase.Account account, String identifier) {
        if (importing || fileBusy) {
            Toast.makeText(this, "Wait for the current operation to finish.", Toast.LENGTH_LONG).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Separate this identifier?")
                .setMessage("Create a separate account for " + identifier + " using the same account type and " +
                        "import setting. Only transactions originally recorded with this exact identifier move; " +
                        "other transactions stay here. Amounts, categories, inclusion and loans do not change.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Separate", (dialog, which) -> {
                    if (importing || fileBusy) {
                        Toast.makeText(this, "Wait for the current operation to finish.", Toast.LENGTH_LONG).show();
                        return;
                    }
                    try (LedgerDatabase database = new LedgerDatabase(this)) {
                        database.separateAccountIdentifier(account.id, identifier);
                        refreshEntries();
                        Toast.makeText(this, "Identifier separated into a new account.", Toast.LENGTH_LONG).show();
                    } catch (RuntimeException e) {
                        android.util.Log.e("SmsLedger", "Could not separate account identifier", e);
                        Toast.makeText(this, "Could not separate the identifier.", Toast.LENGTH_LONG).show();
                    }
                }).show();
    }

    private void chooseAccountToMerge(LedgerDatabase.Account target, List<LedgerDatabase.Account> candidates) {
        if (importing || fileBusy) {
            Toast.makeText(this, "Wait for the current operation to finish.", Toast.LENGTH_LONG).show();
            return;
        }
        String[] labels = new String[candidates.size()];
        for (int i = 0; i < candidates.size(); i++) {
            LedgerDatabase.Account candidate = candidates.get(i);
            labels[i] = candidate.label() + " - " + TextUtils.join(", ", candidate.identifiers);
        }
        new AlertDialog.Builder(this).setTitle("Merge into " + target.name)
                .setItems(labels, (dialog, position) -> confirmMergeAccounts(target, candidates.get(position)))
                .setNegativeButton("Cancel", null).show();
    }

    private void confirmMergeAccounts(LedgerDatabase.Account target, LedgerDatabase.Account source) {
        new AlertDialog.Builder(this).setTitle("Merge accounts?")
                .setMessage("Move all transactions and identifiers from " + source.name + " into " + target.name +
                        " and remove the " + source.name + " profile? The merged account uses " + target.name +
                        "'s name, type and import setting. Amounts, categories, inclusion and loans do not change. " +
                        "Identifiers can be separated later.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Merge", (dialog, which) -> {
                    if (importing || fileBusy) {
                        Toast.makeText(this, "Wait for the current operation to finish.", Toast.LENGTH_LONG).show();
                        return;
                    }
                    try (LedgerDatabase database = new LedgerDatabase(this)) {
                        database.mergeAccounts(target.id, source.id);
                        refreshEntries();
                        Toast.makeText(this, "Accounts merged.", Toast.LENGTH_LONG).show();
                    } catch (RuntimeException e) {
                        android.util.Log.e("SmsLedger", "Could not merge accounts", e);
                        Toast.makeText(this, "Could not merge accounts.", Toast.LENGTH_LONG).show();
                    }
                }).show();
    }

    private void confirmAccountInclusion(LedgerDatabase.Account account, boolean include) {
        if (importing) {
            Toast.makeText(this, "Wait for the SMS import to finish.", Toast.LENGTH_LONG).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(include ? "Use standard calculations for all?" : "Follow setting for all transactions?")
                .setMessage("Apply to all currently linked transactions for " + account.name +
                        ". Records needing review cannot affect totals until their details are complete. " +
                        "Unchecked transactions follow the global Transaction handling setting. " +
                        "Future SMS use standard calculations. Reopen settled loans before changing linked transactions.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Apply", (confirmation, which) -> {
                    try (LedgerDatabase database = new LedgerDatabase(this)) {
                        int changed = database.setAccountTransactionsIncluded(account.id, include);
                        Toast.makeText(this, changed + " transactions updated.", Toast.LENGTH_SHORT).show();
                        refreshEntries();
                    } catch (IllegalStateException e) {
                        Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                    } catch (RuntimeException e) {
                        android.util.Log.e("SmsLedger", "Could not update account transactions", e);
                        Toast.makeText(this, "Could not update transactions.", Toast.LENGTH_LONG).show();
                    }
                }).show();
    }

    private void editAccount(LedgerDatabase.Account account) {
        AccountEditor editor = new AccountEditor(account, null);
        editor.form.setPadding(dp(20), 0, dp(20), 0);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(editor.form);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(account == null ? "Add account or wallet" : "Edit account or wallet")
                .setView(scroll).setNegativeButton("Cancel", null)
                .setPositiveButton("Save", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> editor.submit(dialog::dismiss)));
        dialog.show();
    }

    private static final class AccountDraft {
        String name;
        String kind;
        String identifier;
        boolean importEnabled;
        boolean deleteRecords;
    }

    private final class AccountEditor {
        final LedgerDatabase.Account account;
        final LinearLayout form;
        final EditText name;
        final EditText identifier;
        final Spinner kind;
        final CheckBox importEnabled;
        final CheckBox deleteRecords;
        final String[] kindValues = {"bank", "wallet", "other"};

        AccountEditor(LedgerDatabase.Account account, AccountDraft draft) {
            this.account = account;
            form = new LinearLayout(MainActivity.this);
            form.setOrientation(LinearLayout.VERTICAL);
            form.addView(bold("DISPLAY NAME", 11, MUTED));
            name = new EditText(MainActivity.this);
            name.setSingleLine(true);
            name.setHint("For example, Savings or eSewa");
            if (draft != null) name.setText(draft.name);
            else if (account != null) name.setText(account.name);
            form.addView(name);
            gap(form, 8);
            form.addView(bold("TYPE", 11, MUTED));
            kind = new Spinner(MainActivity.this);
            ArrayAdapter<String> adapter = new ArrayAdapter<>(MainActivity.this,
                    android.R.layout.simple_spinner_item, new String[]{"Bank account", "Wallet", "Other account"});
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            kind.setAdapter(adapter);
            String selectedKind = draft != null ? draft.kind : account == null ? "bank" : account.kind;
            for (int i = 0; i < kindValues.length; i++) {
                if (kindValues[i].equals(selectedKind)) kind.setSelection(i);
            }
            form.addView(kind);
            gap(form, 12);
            form.addView(bold("EXACT SMS IDENTIFIER (OPTIONAL)", 11, MUTED));
            identifier = new EditText(MainActivity.this);
            identifier.setSingleLine(true);
            identifier.setHint("For example, 1111#####2222");
            if (draft != null) identifier.setText(draft.identifier);
            else if (account != null && account.identifier != null) identifier.setText(account.identifier);
            form.addView(identifier);
            form.addView(colored("One token; use *, # or - if shown. Matching masked variants can share " +
                    "this profile. An identifier is required to disable imports.", 12, MUTED));
            importEnabled = new CheckBox(MainActivity.this);
            importEnabled.setText("Import messages for this account");
            importEnabled.setChecked(draft != null ? draft.importEnabled : account == null || account.importEnabled);
            form.addView(importEnabled);
            deleteRecords = new CheckBox(MainActivity.this);
            if (account != null) {
                gap(form, 8);
                deleteRecords.setText("Delete existing transactions linked to this account");
                deleteRecords.setChecked(draft != null && draft.deleteRecords);
                form.addView(deleteRecords);
                form.addView(colored("Leave unchecked to keep them. The account itself will be kept.", 12, MUTED));
            }
        }

        AccountDraft snapshot() {
            AccountDraft result = new AccountDraft();
            result.name = name.getText().toString();
            result.kind = kindValues[kind.getSelectedItemPosition()];
            result.identifier = identifier.getText().toString();
            result.importEnabled = importEnabled.isChecked();
            result.deleteRecords = deleteRecords.isChecked();
            return result;
        }

        void submit(Runnable onSaved) {
            AccountDraft value = snapshot();
            value.name = value.name.trim();
            value.identifier = value.identifier.trim();
            if (value.name.isEmpty()) {
                name.setError("Enter a name");
                return;
            }
            if (!value.identifier.isEmpty() && !AccountImportPolicy.validIdentifier(value.identifier)) {
                identifier.setError("Enter one identifier without spaces or other punctuation");
                return;
            }
            if (value.identifier.isEmpty() && !value.importEnabled) {
                identifier.setError("Add an identifier before disabling import");
                return;
            }
            if (value.identifier.isEmpty() && account != null && account.identifiers.size() > 1) {
                identifier.setError("Separate additional identifiers before removing the primary one");
                return;
            }
            if (account != null && value.deleteRecords) {
                new AlertDialog.Builder(MainActivity.this).setTitle("Delete account transactions?")
                        .setMessage("Delete all imported transactions linked to " + account.name +
                                "? This changes totals and loan balances. The account will be kept. " +
                                "SMS messages remain on your phone and may be imported again unless import is disabled. " +
                                "Reopen any settled loans first.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Delete transactions", (confirmation, which) -> save(value, onSaved)).show();
            } else {
                save(value, onSaved);
            }
        }

        private void save(AccountDraft value, Runnable onSaved) {
            try (LedgerDatabase database = new LedgerDatabase(MainActivity.this)) {
                String smsId = value.identifier.isEmpty() ? null : value.identifier;
                if (account == null) database.createAccount(value.name, value.kind, smsId, value.importEnabled);
                else database.updateAccount(account.id, value.name, value.kind, smsId,
                        value.importEnabled, value.deleteRecords);
                onSaved.run();
                refreshEntries();
            } catch (SQLiteConstraintException e) {
                identifier.setError("This SMS identifier is already in use");
            } catch (IllegalStateException e) {
                Toast.makeText(MainActivity.this, e.getMessage(), Toast.LENGTH_LONG).show();
            } catch (RuntimeException e) {
                android.util.Log.e("SmsLedger", "Could not save account", e);
                Toast.makeText(MainActivity.this, "Could not save account.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void renderLoans(List<LedgerDatabase.Entry> records, List<LedgerDatabase.Loan> loans,
                             List<LedgerDatabase.LoanAdjustment> adjustments) {
        sectionTitle("Loans", "Keep track of money lent and borrowed.");
        settingsButton(loansFromDashboard ? "Back to dashboard" : "Back to settings",
                () -> navigate(loansFromDashboard ? Screen.DASHBOARD : Screen.SETTINGS));
        Button create = actionButton("Create loan account", true);
        create.setOnClickListener(v -> createLoan());
        entries.addView(create, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48)));
        gap(entries, 12);
        entries.addView(colored("Loan balances are NPR only. Link transactions from their review screen or add " +
                "manual adjustments. Transaction handling determines which records are counted.", 12, MUTED));
        gap(entries, 18);
        if (loans.isEmpty()) {
            entries.addView(emptyCard("No loan accounts yet",
                    "Create an account to track a loan and its repayments."));
            return;
        }
        LinearLayout group = card();
        group.setPadding(0, 0, 0, 0);
        for (int i = 0; i < loans.size(); i++) {
            LedgerDatabase.Loan loan = loans.get(i);
            LoanBalance balance = loanBalance(loan, records, adjustments, "NPR");
            String subtitle = (loan.lent ? "Given" : "Borrowed") + " | " + (loan.settled ? "Settled" : "Open") +
                    (balance.outstanding().signum() < 0 ? " | Needs review" : "");
            LinearLayout row = listRow(loan.name, subtitle,
                    "NPR " + LedgerTotals.format(balance.outstanding()), () -> {
                        selectedLoanId = loan.id;
                        navigate(Screen.LOAN_DETAIL);
                    });
            ImageView role = new ImageView(this);
            role.setImageResource(loan.lent ? R.drawable.ic_arrow_up : R.drawable.ic_arrow_down);
            role.setColorFilter(loan.lent ? (dark ? 0xff168553 : 0xff196743) :
                    (dark ? 0xffbd3f3f : 0xffa23232));
            role.setBackground(rounded(loan.lent ? (dark ? 0xffe6f5eb : 0xffc7e1d1) :
                    (dark ? 0xfffceaea : 0xffe8cfca), 10));
            role.setPadding(dp(6), dp(6), dp(6), dp(6));
            role.setContentDescription(loan.lent ? "Money given, receivable" : "Money borrowed, payable");
            LinearLayout.LayoutParams roleParams = new LinearLayout.LayoutParams(dp(32), dp(32));
            roleParams.setMargins(dp(8), 0, 0, 0);
            row.addView(role, row.getChildCount() - 1, roleParams);
            group.addView(row);
            if (i < loans.size() - 1) addDivider(group);
        }
        entries.addView(group);
    }

    private LoanBalance loanBalance(LedgerDatabase.Loan loan, List<LedgerDatabase.Entry> records,
                                    List<LedgerDatabase.LoanAdjustment> adjustments, String currency) {
        LoanBalance balance = new LoanBalance(loan.lent);
        for (LedgerDatabase.Entry record : records) {
            if (record.loanId != null && record.loanId == loan.id && currency.equals(record.currency)) {
                balance.add(record.countsForTotals, record.directionKnown, record.deposit, record.paisa);
            }
        }
        for (LedgerDatabase.LoanAdjustment adjustment : adjustments) {
            if (adjustment.loanId == loan.id && currency.equals(adjustment.currency)) {
                balance.addAdjustment(adjustment.increase, adjustment.paisa);
            }
        }
        return balance;
    }

    private void renderLoanDetail(List<LedgerDatabase.Entry> records, List<LedgerDatabase.Loan> loans,
                                  List<LedgerDatabase.LoanAdjustment> adjustments) {
        LedgerDatabase.Loan selected = null;
        for (LedgerDatabase.Loan loan : loans) {
            if (loan.id == selectedLoanId) selected = loan;
        }
        if (selected == null) {
            sectionTitle("Loan account", null);
            settingsButton("Back to loans", () -> navigate(Screen.LOANS));
            entries.addView(emptyCard("Loan not found", "This loan account is no longer available."));
            return;
        }
        LedgerDatabase.Loan loan = selected;
        LoanBalance balance = loanBalance(loan, records, adjustments, "NPR");
        boolean hiddenActivity = false;
        for (LedgerDatabase.Entry record : records) {
            if (record.loanId != null && record.loanId == loan.id && !"NPR".equals(record.currency)) {
                hiddenActivity = true;
            }
        }
        for (LedgerDatabase.LoanAdjustment adjustment : adjustments) {
            if (adjustment.loanId == loan.id && !"NPR".equals(adjustment.currency)) hiddenActivity = true;
        }
        sectionTitle(loan.name, (loan.lent ? "Given" : "Borrowed") + " | " +
                (loan.settled ? "Settled" : "Open"));
        settingsButton("Back to loans", () -> navigate(Screen.LOANS));
        LinearLayout summary = card();
        summary.addView(colored(loan.lent ? "OWED TO YOU" : "YOU OWE", 11, MUTED));
        gap(summary, 4);
        summary.addView(bold("NPR " + LedgerTotals.format(balance.outstanding()), 20, INK));
        if (balance.outstanding().signum() < 0) {
            summary.addView(colored("Overpaid or needs review", 12, dark ? 0xffffaaa2 : 0xff8d413a));
        }
        entries.addView(summary);
        if (hiddenActivity) {
            gap(entries, 6);
            entries.addView(colored("Existing non-NPR loan activity is retained but hidden here. " +
                    "Transactions remain available in Transactions; adjustments remain in backups.", 12, MUTED));
        }
        gap(entries, 8);
        settingsButton("Rename loan account", () -> renameLoan(loan));
        colorSettingsButton("Loan color", loan.color, () -> chooseLoanColor(loan));
        final boolean hasHiddenActivity = hiddenActivity;
        settingsButton(loan.settled ? "Reopen loan" : "Mark loan settled",
                () -> changeLoanStatus(loan, balance, hasHiddenActivity));
        settingsButton("Add manual adjustment", () -> editLoanAdjustment(loan, null));
        settingsButton("Delete loan account", () -> confirmDeleteLoan(loan));
        gap(entries, 12);
        entries.addView(bold("Manual adjustments", 16, INK));
        gap(entries, 8);
        LinearLayout adjustmentGroup = card();
        adjustmentGroup.setPadding(0, 0, 0, 0);
        int adjustmentCount = 0;
        for (LedgerDatabase.LoanAdjustment adjustment : adjustments) {
            if (adjustment.loanId != loan.id || !"NPR".equals(adjustment.currency)) continue;
            if (adjustmentCount++ > 0) addDivider(adjustmentGroup);
            String subtitle = CalendarDates.dateLabel(
                    CalendarDates.localDate(adjustment.createdAt, ZoneId.systemDefault()), useNepali) +
                    (adjustment.remark.isEmpty() ? "" : " | " + adjustment.remark);
            adjustmentGroup.addView(listRow(adjustment.increase ? "Increase owed" : "Decrease owed",
                    subtitle, adjustment.currency + " " +
                            LedgerTotals.format(java.math.BigInteger.valueOf(adjustment.paisa)),
                    () -> editLoanAdjustment(loan, adjustment)));
        }
        if (adjustmentCount == 0) entries.addView(emptyCard("No NPR manual adjustments",
                "Add cash activity or an earlier loan balance."));
        else entries.addView(adjustmentGroup);
        gap(entries, 12);
        entries.addView(bold("Linked transactions", 16, INK));
        gap(entries, 8);
        LinearLayout group = card();
        group.setPadding(0, 0, 0, 0);
        int count = 0;
        for (LedgerDatabase.Entry record : records) {
            if (record.loanId != null && record.loanId == loan.id && "NPR".equals(record.currency)) {
                if (count++ > 0) addDivider(group);
                group.addView(transactionCard(record, null, false, false));
            }
        }
        if (count == 0) entries.addView(emptyCard("No NPR-linked transactions", "Link NPR records from their review screen."));
        else entries.addView(group);
    }

    private void editLoanAdjustment(LedgerDatabase.Loan loan, LedgerDatabase.LoanAdjustment adjustment) {
        if (loan.settled) {
            Toast.makeText(this, "Reopen the settled loan before changing adjustments.", Toast.LENGTH_LONG).show();
            return;
        }
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), 0, dp(20), 0);
        form.addView(colored(loan.lent ? "Changes the amount owed to you." : "Changes the amount you owe.", 12, MUTED));
        RadioGroup direction = new RadioGroup(this);
        RadioButton increase = new RadioButton(this);
        increase.setId(View.generateViewId());
        increase.setText("Increase amount owed (loan or opening balance)");
        direction.addView(increase);
        RadioButton decrease = new RadioButton(this);
        decrease.setId(View.generateViewId());
        decrease.setText("Decrease amount owed (repayment)");
        direction.addView(decrease);
        if (adjustment != null) direction.check(adjustment.increase ? increase.getId() : decrease.getId());
        form.addView(direction);
        form.addView(bold("CURRENCY: NPR", 11, MUTED));
        EditText amount = new EditText(this);
        amount.setSingleLine(true);
        amount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        amount.setHint("Amount");
        amount.setContentDescription("Adjustment amount");
        if (adjustment != null) amount.setText(LedgerTotals.format(java.math.BigInteger.valueOf(adjustment.paisa)));
        form.addView(amount);
        EditText remark = new EditText(this);
        remark.setSingleLine(true);
        remark.setHint("Remark (optional)");
        remark.setContentDescription("Adjustment remark");
        if (adjustment != null) remark.setText(adjustment.remark);
        form.addView(remark);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(adjustment == null ? "Add manual adjustment" : "Edit manual adjustment")
                .setView(scroll).setNegativeButton("Cancel", null).setPositiveButton("Save", null);
        if (adjustment != null) builder.setNeutralButton("Delete", null);
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(ignored -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (direction.getCheckedRadioButtonId() == -1) {
                    Toast.makeText(this, "Choose whether the amount increases or decreases the balance.",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                long paisa;
                try {
                    paisa = TransactionParser.parseAmount(amount.getText().toString().trim());
                } catch (IllegalArgumentException e) {
                    amount.setError(e.getMessage());
                    return;
                }
                try (LedgerDatabase database = new LedgerDatabase(this)) {
                    database.saveLoanAdjustment(adjustment == null ? null : adjustment.id, loan.id,
                            direction.getCheckedRadioButtonId() == increase.getId(), paisa,
                            "NPR", remark.getText().toString());
                    dialog.dismiss();
                    refreshEntries();
                } catch (IllegalStateException e) {
                    Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                } catch (RuntimeException e) {
                    android.util.Log.e("SmsLedger", "Could not save loan adjustment", e);
                    Toast.makeText(this, "Could not save loan adjustment.", Toast.LENGTH_LONG).show();
                }
            });
            if (adjustment != null) dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v ->
                    new AlertDialog.Builder(this).setTitle("Delete adjustment?")
                            .setMessage("This changes the calculated loan balance.")
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Delete", (confirm, which) -> {
                                try (LedgerDatabase database = new LedgerDatabase(this)) {
                                    database.deleteLoanAdjustment(adjustment.id, loan.id);
                                    dialog.dismiss();
                                    refreshEntries();
                                } catch (IllegalStateException e) {
                                    Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                                } catch (RuntimeException e) {
                                    android.util.Log.e("SmsLedger", "Could not delete loan adjustment", e);
                                    Toast.makeText(this, "Could not delete loan adjustment.", Toast.LENGTH_LONG).show();
                                }
                            }).show());
        });
        dialog.show();
    }

    private void createLoan() {
        createLoan(loan -> refreshEntries());
    }

    private void createLoan(java.util.function.Consumer<LedgerDatabase.Loan> onCreated) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), 0, dp(20), 0);
        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setHint("Person's name");
        form.addView(bold("PERSON", 11, MUTED));
        form.addView(name);
        gap(form, 10);
        form.addView(bold("LOAN TYPE", 11, MUTED));
        RadioGroup role = new RadioGroup(this);
        RadioButton lent = new RadioButton(this);
        lent.setId(View.generateViewId());
        lent.setText("I lent money to this person");
        role.addView(lent);
        RadioButton borrowed = new RadioButton(this);
        borrowed.setId(View.generateViewId());
        borrowed.setText("I borrowed money from this person");
        role.addView(borrowed);
        form.addView(role);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Create loan account")
                .setView(form).setNegativeButton("Cancel", null)
                .setPositiveButton("Create", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String value = name.getText().toString().trim();
            if (value.isEmpty()) {
                name.setError("Enter a name");
                return;
            }
            if (role.getCheckedRadioButtonId() == -1) {
                Toast.makeText(this, "Choose whether you lent or borrowed.", Toast.LENGTH_LONG).show();
                return;
            }
            LedgerDatabase.Loan created;
            boolean isLent = role.getCheckedRadioButtonId() == lent.getId();
            try (LedgerDatabase database = new LedgerDatabase(this)) {
                long id = database.createLoan(value, isLent);
                created = new LedgerDatabase.Loan(id, value, isLent, false);
            } catch (RuntimeException e) {
                android.util.Log.e("SmsLedger", "Could not create loan account", e);
                Toast.makeText(this, "Could not create loan account.", Toast.LENGTH_LONG).show();
                return;
            }
            dialog.dismiss();
            onCreated.accept(created);
        }));
        dialog.show();
    }

    private void renameLoan(LedgerDatabase.Loan loan) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(loan.name);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Rename loan account")
                .setView(input).setNegativeButton("Cancel", null)
                .setPositiveButton("Save", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String value = input.getText().toString().trim();
            if (value.isEmpty()) {
                input.setError("Enter a name");
                return;
            }
            try (LedgerDatabase database = new LedgerDatabase(this)) {
                database.renameLoan(loan.id, value);
                dialog.dismiss();
                refreshEntries();
            } catch (RuntimeException e) {
                android.util.Log.e("SmsLedger", "Could not rename loan account", e);
                Toast.makeText(this, "Could not rename loan account.", Toast.LENGTH_LONG).show();
            }
        }));
        dialog.show();
    }

    private void chooseLoanColor(LedgerDatabase.Loan loan) {
        chooseColor("Loan account color", loan.color, selected -> {
            try (LedgerDatabase database = new LedgerDatabase(this)) {
                database.setLoanColor(loan.id, selected);
            }
        });
    }

    private void chooseColor(String title, Integer current, java.util.function.Consumer<Integer> save) {
        LinearLayout colors = new LinearLayout(this);
        colors.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(colors);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title)
                .setView(scroll).setNegativeButton("Cancel", null).create();
        for (int i = 0; i < CategoryColors.NAMES.length; i++) {
            final int choice = i;
            LinearLayout option = (LinearLayout) colorOption(i);
            if (java.util.Objects.equals(current, CategoryColors.VALUES[i])) {
                TextView selected = bold("Selected", 12, TEAL);
                selected.setPadding(dp(12), 0, 0, 0);
                option.addView(selected);
            }
            option.setFocusable(true);
            option.setOnClickListener(v -> {
                try {
                    save.accept(CategoryColors.VALUES[choice]);
                    dialog.dismiss();
                    refreshEntries();
                } catch (RuntimeException e) {
                    android.util.Log.e("SmsLedger", "Could not save color", e);
                    Toast.makeText(this, "Could not save color.", Toast.LENGTH_LONG).show();
                }
            });
            colors.addView(option);
        }
        dialog.show();
    }

    private void changeLoanStatus(LedgerDatabase.Loan loan, LoanBalance balance, boolean hiddenActivity) {
        String message = loan.settled
                ? "Reopen this loan so transactions and adjustments can be changed?"
                : "Calculated outstanding: NPR " + LedgerTotals.format(balance.outstanding()) +
                  ". Marking it settled does not change this amount. " +
                  "Reopen it before changing transactions or adjustments." +
                  (hiddenActivity ? " Non-NPR activity is hidden here and will also be locked." : "");
        new AlertDialog.Builder(this).setTitle(loan.settled ? "Reopen loan?" : "Mark loan settled?")
                .setMessage(message).setNegativeButton("Cancel", null)
                .setPositiveButton(loan.settled ? "Reopen" : "Mark settled", (dialog, which) -> {
                    try (LedgerDatabase database = new LedgerDatabase(this)) {
                        database.setLoanSettled(loan.id, !loan.settled);
                        refreshEntries();
                    } catch (RuntimeException e) {
                        android.util.Log.e("SmsLedger", "Could not update loan status", e);
                        Toast.makeText(this, "Could not update loan status.", Toast.LENGTH_LONG).show();
                    }
                }).show();
    }

    private void confirmDeleteLoan(LedgerDatabase.Loan loan) {
        if (loan.settled) {
            new AlertDialog.Builder(this).setTitle("Reopen loan first")
                    .setMessage("Reopen this settled loan before deleting its account.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Delete loan account?")
                .setMessage("Delete " + loan.name + " and all its manual adjustments, including hidden non-NPR " +
                        "adjustments? Linked transactions will be kept and unlinked; counted transactions may " +
                        "then count as income or expenses. This cannot be undone.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (dialog, which) -> {
                    try (LedgerDatabase database = new LedgerDatabase(this)) {
                        database.deleteLoan(loan.id);
                        selectedLoanId = 0;
                        navigate(Screen.LOANS);
                    } catch (IllegalStateException e) {
                        Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                    } catch (RuntimeException e) {
                        android.util.Log.e("SmsLedger", "Could not delete loan account", e);
                        Toast.makeText(this, "Could not delete loan account.", Toast.LENGTH_LONG).show();
                    }
                }).show();
    }

    private void editRecord(LedgerDatabase.Entry entry) {
        List<LedgerDatabase.Loan> availableLoans;
        List<LedgerDatabase.Account> availableAccounts;
        List<String> incomeCategories;
        List<String> expenseCategories;
        try (LedgerDatabase database = new LedgerDatabase(this)) {
            availableLoans = database.loans();
            availableAccounts = database.accounts();
            incomeCategories = database.categories(true);
            expenseCategories = database.categories(false);
        } catch (RuntimeException e) {
            android.util.Log.e("SmsLedger", "Could not load transaction options", e);
            Toast.makeText(this, "Could not load transaction options.", Toast.LENGTH_LONG).show();
            return;
        }
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(20), 0, dp(20), 0);
        container.addView(bold("ACCOUNT OR WALLET", 11, MUTED));
        Spinner accountSpinner = new Spinner(this);
        List<LedgerDatabase.Account> accountOptions = new ArrayList<>();
        List<String> accountLabels = new ArrayList<>();
        accountOptions.add(null);
        accountLabels.add(entry.accountId == null ? "Unassigned (" + entry.account + ")" : "Unassigned");
        int selectedAccount = 0;
        for (LedgerDatabase.Account account : availableAccounts) {
            accountOptions.add(account);
            accountLabels.add(account.label());
            if (entry.accountId != null && entry.accountId == account.id) selectedAccount = accountOptions.size() - 1;
        }
        ArrayAdapter<String> accountAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, accountLabels);
        accountAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        accountSpinner.setAdapter(accountAdapter);
        accountSpinner.setSelection(selectedAccount);
        container.addView(accountSpinner);
        container.addView(colored("Create or edit profiles in Settings > Accounts & wallets.", 12, MUTED));

        gap(container, 8);
        EditText amount = new EditText(this);
        amount.setSingleLine(true);
        amount.setHint("Amount");
        amount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        if (entry.paisa > 0) {
            amount.setText(String.format(Locale.US, "%d.%02d", entry.paisa / 100, entry.paisa % 100));
        }
        container.addView(bold("AMOUNT", 11, MUTED));
        container.addView(amount);

        gap(container, 8);
        container.addView(bold("CURRENCY", 11, MUTED));
        Spinner currencySpinner = new Spinner(this);
        String[] currencies = {"UNKNOWN", "NPR", "USD"};
        ArrayAdapter<String> currencyAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, currencies);
        currencyAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        currencySpinner.setAdapter(currencyAdapter);
        currencySpinner.setSelection("NPR".equals(entry.currency) ? 1 : "USD".equals(entry.currency) ? 2 : 0);
        container.addView(currencySpinner);

        gap(container, 8);
        container.addView(bold("TRANSACTION TYPE", 11, MUTED));
        RadioGroup direction = new RadioGroup(this);
        RadioButton unknown = new RadioButton(this);
        unknown.setId(View.generateViewId());
        unknown.setText("Direction unknown");
        direction.addView(unknown);
        RadioButton deposit = new RadioButton(this);
        deposit.setId(View.generateViewId());
        deposit.setText("Deposit");
        direction.addView(deposit);
        RadioButton withdrawal = new RadioButton(this);
        withdrawal.setId(View.generateViewId());
        withdrawal.setText("Withdrawal");
        direction.addView(withdrawal);
        direction.check(!entry.directionKnown ? unknown.getId() : entry.deposit ? deposit.getId() : withdrawal.getId());
        container.addView(direction);

        gap(container, 8);
        TextView categoryLabel = bold("CATEGORY", 11, MUTED);
        container.addView(categoryLabel);
        Spinner categorySpinner = new Spinner(this);
        container.addView(categorySpinner);
        EditText customCategory = new EditText(this);
        customCategory.setSingleLine(true);
        customCategory.setHint("Enter a custom category");
        container.addView(customCategory);
        categorySpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                customCategory.setVisibility(position == parent.getCount() - 1 ? View.VISIBLE : View.GONE);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {
                customCategory.setVisibility(View.GONE);
            }
        });
        Boolean initialDirection = entry.directionKnown ? entry.deposit : null;
        setCategoryOptions(categoryLabel, categorySpinner, customCategory, initialDirection,
                entry.deposit ? incomeCategories : expenseCategories, entry.category);
        direction.setOnCheckedChangeListener((group, checkedId) -> {
            Boolean isDeposit = checkedId == unknown.getId() ? null : checkedId == deposit.getId();
            setCategoryOptions(categoryLabel, categorySpinner, customCategory, isDeposit,
                    Boolean.TRUE.equals(isDeposit) ? incomeCategories : expenseCategories, "Uncategorized");
        });

        gap(container, 8);
        container.addView(bold("LOAN ACCOUNT (OPTIONAL)", 11, MUTED));
        Spinner loanSpinner = new Spinner(this);
        List<LedgerDatabase.Loan> options = new ArrayList<>();
        List<String> optionLabels = new ArrayList<>();
        options.add(null);
        optionLabels.add("Not a loan");
        int selected = 0;
        for (LedgerDatabase.Loan loan : availableLoans) {
            boolean current = entry.loanId != null && entry.loanId == loan.id;
            if (!loan.settled || current) {
                options.add(loan);
                optionLabels.add(loan.label());
                if (current) selected = options.size() - 1;
            }
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, optionLabels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        loanSpinner.setAdapter(adapter);
        loanSpinner.setSelection(selected);
        container.addView(loanSpinner);
        container.addView(colored("New loan links require NPR; existing non-NPR links are retained.", 12, MUTED));
        Button createLoan = actionButton("Create loan account", false);
        createLoan.setOnClickListener(v -> createLoan(loan -> {
            options.add(loan);
            adapter.add(loan.label());
            loanSpinner.setSelection(options.size() - 1);
        }));
        container.addView(createLoan, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44)));
        container.addView(colored("New loan accounts are saved immediately. Save this transaction to link it.",
                12, MUTED));

        gap(container, 8);
        LinearLayout personalSection = card();
        personalSection.setBackground(rounded(BACKGROUND, 12));
        personalSection.addView(bold("YOUR REMARK", 11, MUTED));
        EditText userRemark = new EditText(this);
        userRemark.setHint("Add your own remark (optional)");
        userRemark.setContentDescription("Your transaction remark");
        userRemark.setText(entry.userRemark);
        personalSection.addView(userRemark);
        personalSection.addView(colored("Your note is separate from the original message.", 12, MUTED));
        container.addView(personalSection);

        CheckBox include = new CheckBox(this);
        include.setText("Use standard calculations");
        include.setChecked(entry.included);
        container.addView(include);
        container.addView(colored("When unchecked, follow the global Transaction handling setting. " +
                "Calculations always require a known direction, positive amount and currency.", 12, MUTED));
        if (!entry.remark.isEmpty() || !entry.body.isEmpty()) {
            gap(container, 12);
            LinearLayout smsSection = card();
            smsSection.setBackground(rounded(BACKGROUND, 12));
            if (!entry.remark.isEmpty()) {
                smsSection.addView(bold("SMS REMARK", 11, MUTED));
                TextView remark = colored(entry.remark, 13, INK);
                remark.setTextIsSelectable(true);
                smsSection.addView(remark);
            }
            if (!entry.body.isEmpty()) {
                if (!entry.remark.isEmpty()) gap(smsSection, 12);
                smsSection.addView(bold("ORIGINAL SMS", 11, MUTED));
                TextView message = colored(entry.body, 13, INK);
                message.setTextIsSelectable(true);
                message.setLineSpacing(dp(2), 1f);
                smsSection.addView(message);
            }
            container.addView(smsSection);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(container);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Review transaction")
                .setView(scroll).setNegativeButton("Cancel", null)
                .setNeutralButton("Delete", (ignored, which) -> confirmDelete(entry.id, 1))
                .setPositiveButton("Save", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            boolean custom = categorySpinner.getSelectedItemPosition() == categorySpinner.getCount() - 1;
            String categoryValue = custom ? customCategory.getText().toString().trim() :
                    categorySpinner.getSelectedItem().toString();
            if (categoryValue.isEmpty()) {
                customCategory.setError("Enter a category");
                return;
            }
            String amountText = amount.getText().toString().trim();
            long paisa = 0;
            if (!amountText.isEmpty()) {
                try {
                    paisa = TransactionParser.parseAmount(amountText);
                } catch (IllegalArgumentException e) {
                    amount.setError(e.getMessage());
                    return;
                }
            }
            boolean directionKnown = direction.getCheckedRadioButtonId() != unknown.getId();
            String currency = currencySpinner.getSelectedItem().toString();
            LedgerDatabase.Loan selectedLoan = options.get(loanSpinner.getSelectedItemPosition());
            LedgerDatabase.Account selectedProfile = accountOptions.get(accountSpinner.getSelectedItemPosition());
            try (LedgerDatabase database = new LedgerDatabase(this)) {
                database.update(entry.id, selectedProfile == null ? null : selectedProfile.id, categoryValue,
                        direction.getCheckedRadioButtonId() == deposit.getId(), directionKnown, paisa,
                        include.isChecked(), selectedLoan == null ? null : selectedLoan.id, currency,
                        userRemark.getText().toString());
                dialog.dismiss();
                refreshEntries();
            } catch (IllegalStateException e) {
                Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
            } catch (RuntimeException e) {
                android.util.Log.e("SmsLedger", "Could not update record", e);
                Toast.makeText(this, "Could not save. Try again.", Toast.LENGTH_LONG).show();
            }
        }));
        dialog.show();
    }

    private void setCategoryOptions(TextView label, Spinner spinner, EditText custom, Boolean deposit,
                                    List<String> saved, String selected) {
        label.setText(deposit == null ? "CATEGORY" : deposit ? "INCOME CATEGORY" : "EXPENSE CATEGORY");
        List<String> choices = CategoryChoices.forDirection(deposit, saved, selected);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, choices);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        int index = 0;
        for (int i = 0; i < choices.size() - 1; i++) {
            if (choices.get(i).equalsIgnoreCase(selected)) index = i;
        }
        spinner.setSelection(index);
        custom.setText("");
        custom.setVisibility(View.GONE);
    }

    private TextView text(String value, int size) {
        return colored(value, size, INK);
    }

    private TextView colored(String value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.START);
        return view;
    }

    private TextView bold(String value, int size, int color) {
        TextView view = colored(value, size, color);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return view;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private Button actionButton(String label, boolean primary) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setTextColor(primary ? (dark ? 0xff102421 : Color.WHITE) : TEAL);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setPadding(dp(16), 0, dp(16), 0);
        button.setElevation(0);
        button.setStateListAnimator(null);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22087d73),
                rounded(primary ? TEAL : PALE_TEAL, 14), null));
        return button;
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(rounded(SURFACE, 18));
        return card;
    }

    private int darkCategoryBackground(int color) {
        return Color.rgb((Color.red(SURFACE) * 7 + Color.red(color)) / 8,
                (Color.green(SURFACE) * 7 + Color.green(color)) / 8,
                (Color.blue(SURFACE) * 7 + Color.blue(color)) / 8);
    }

    private int darkColorAccent(int color) {
        return Color.rgb((Color.red(color) + 2 * 255) / 3,
                (Color.green(color) + 2 * 255) / 3,
                (Color.blue(color) + 2 * 255) / 3);
    }

    private LinearLayout listRow(String title, String subtitle, String value, Runnable action) {
        return listRow(title, subtitle, value, 0, true, action);
    }

    private LinearLayout listRow(String title, String subtitle, String value,
                                 int iconResource, boolean deposit, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(8), dp(12), dp(8));
        row.setMinimumHeight(dp(48));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22087d73), rounded(SURFACE, 12), null));
        row.setFocusable(true);
        row.setOnClickListener(v -> action.run());
        if (iconResource != 0) {
            ImageView icon = new ImageView(this);
            icon.setImageResource(iconResource);
            icon.setColorFilter(deposit ? TEAL : dark ? 0xffb34d45 : 0xff993c34);
            icon.setBackground(rounded(deposit ? PALE_TEAL : dark ? 0xfffcecea : 0xffe8cfca, 10));
            icon.setPadding(dp(7), dp(7), dp(7), dp(7));
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(36), dp(36));
            iconParams.setMargins(0, 0, dp(12), 0);
            row.addView(icon, iconParams);
        }
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView primary = bold(title, 14, INK);
        primary.setMaxLines(2);
        primary.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(primary);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView secondary = colored(subtitle, 12, MUTED);
            secondary.setMaxLines(1);
            secondary.setEllipsize(TextUtils.TruncateAt.END);
            labels.addView(secondary);
        }
        row.addView(labels, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        if (value != null && !value.isEmpty()) {
            TextView detail = bold(value, 12, TEAL);
            detail.setPadding(dp(8), 0, 0, 0);
            row.addView(detail);
        }
        TextView arrow = colored(">", 16, MUTED);
        arrow.setPadding(dp(10), 0, 0, 0);
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(arrow);
        return row;
    }

    private void addDivider(LinearLayout parent) {
        View divider = new View(this);
        divider.setBackgroundColor(BACKGROUND);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        params.setMargins(dp(12), 0, dp(12), 0);
        parent.addView(divider, params);
    }

    private LinearLayout metricCard(String label, java.math.BigInteger npr, java.math.BigInteger usd, int accent) {
        LinearLayout metric = card();
        metric.setPadding(dp(12), dp(12), dp(12), dp(12));
        metric.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22087d73), rounded(SURFACE, 18), null));
        metric.addView(bold(label, 11, accent));
        gap(metric, 8);
        metric.addView(bold("NPR " + LedgerTotals.format(npr), 15, INK));
        if (showDashboardUsd) metric.addView(bold("USD " + LedgerTotals.format(usd), 15, INK));
        return metric;
    }

    private LinearLayout emptyCard(String title, String detail) {
        LinearLayout empty = card();
        empty.setPadding(dp(18), dp(20), dp(18), dp(20));
        empty.addView(bold(title, 15, INK));
        gap(empty, 5);
        empty.addView(colored(detail, 13, MUTED));
        return empty;
    }

    private void gap(LinearLayout parent, int height) {
        parent.addView(new View(this), new LinearLayout.LayoutParams(1, dp(height)));
    }

    private void sectionTitle(String title, String subtitle) {
        entries.addView(bold(title, 24, INK));
        if (subtitle != null && !subtitle.isEmpty()) {
            gap(entries, 4);
            entries.addView(colored(subtitle, 13, MUTED));
        }
        gap(entries, 18);
    }

    private int dp(int value) {
        return (int) (getResources().getDisplayMetrics().density * value + 0.5f);
    }
}

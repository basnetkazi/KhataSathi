# KhataSathi

An Android-only, on-device transaction ledger. Import existing SMS messages or enable
automatic recording of new messages. Messages with deposit, withdrawal, credited,
debited, `Cr by` or `Dr by` keywords
are saved for review unless excluded by the account import controls. Tap a transaction
row to see its original SMS, edit its account, category, amount and direction, and
choose whether it uses standard calculations or follows the global transaction handling preference.
Add an optional personal remark in the transaction review; it appears on the record
and is separate from the original SMS remark. Search can find either remark.
New SMS records use standard calculations by default. Records with an unclear
direction, amount or currency are labeled **Needs review** and do not affect
totals until their details are corrected. Uncheck a transaction to make it follow
the global preference, or tap the row to review its details.
Previously imported records retain their existing marks, and
reimporting duplicates does not change them.
The launch screen and dashboard show the KhataSathi name, "Your Book Keeping Companion"
tagline, and developer credit.

## Local sign-in and appearance

On first launch, create a local username and password of at least eight characters.
Under **Settings > Login & security**, choose the default app-password lock,
phone screen lock, or staying signed in. Phone screen lock requires a device PIN,
pattern or password; anyone who can unlock the phone can open the ledger. Staying
signed in persists after the app closes. **Lock now** revokes that session.
The same page lets you change your username or password after verifying your current
password, and optionally block screenshots, screen recording and recent-app previews.

The password is not stored: its salted verifier is encrypted with an Android Keystore
key, which may be hardware-backed depending on the device. Existing verifiers are
upgraded after authentication; if the upgrade fails, sign-in remains available and
the app warns you. After five incorrect password attempts, the wait increases with
further failures. There is no cloud account or password recovery. Clearing app data
deletes the local ledger; a previously saved backup can restore ledger contents after
creating a new local account. This is an app lock, **not ledger encryption**:
ledger data and exported files are not encrypted by this feature. Existing ledger
data remains in place when the account is created, and automatic SMS recording can
continue while the app is locked.

On Android 10 and newer, **Settings > Login & security** can enable biometric
unlock when the device has a supported strong biometric enrolled. Confirm the
biometric to enable it; the local password remains available. Changes to biometric
enrollment can invalidate biometric unlock, requiring password sign-in and
re-enabling it. Tap the fingerprint icon on the login screen to use the enrolled
strong biometric. Password credentials and biometric setup are device-local and are
not included in ledger backups. Under **Login & security**, remove the local login
with its current password to create a new login while keeping the ledger. Until a
new login is created, anyone with access to the app can set one up and open the
ledger. Keep backups securely; they do not recover a forgotten password.

Choose **Settings > Theme** for light, dark, or the system setting. Light mode uses
subdued backgrounds and cards. The theme is device-local. **About KhataSathi** shows the app icon, description, version and
copyright, and **Contact developer**
opens an email app for arunkr.basnet@gmail.com.

The initial parser recognizes messages shaped like:

```
Dear customer, your 1111#####2222 has been deposited by NRS 100 on <date timestamp>
remark: Sent to XYZ
```

The keywords `deposit`, `deposited`, `credited`, `withdraw`, `withdrawal`, `withdrawn`,
`withdrawen`, `withdrawed`, `withdrew`, `debited` and `debiyted` are recognized,
without regard to case. If both incoming and outgoing keywords occur, the direction
is unclear and the record does not affect totals until reviewed. `Cr by` and
`Dr by` are also recognized as deposit and withdrawal, including an optional
period after `Cr` or `Dr`. An amount immediately following that phrase is used
instead of a separate balance amount. If it has no currency marker, the amount
is saved but its currency remains unknown until reviewed.
An identifier such as `AC#008XX4321` or `C#008XX4321` immediately before `Cr by`
or `Dr by` is recognized as an account identifier; the full token, including its prefix, must match
any configured account identifier.
Messages with an unclear direction or amount still appear, but must be corrected
before they affect totals. A single amount preceded by NPR, NRS or Rs is identified as NPR;
USD and US$ are identified as USD. A bare $ is ambiguous and requires a currency
selection. Other currencies, missing markers, and
multiple recognized amounts require manual review. Select NPR or USD and enter
an amount before an uncertain transaction affects totals. Existing records from earlier
versions retain their previously assumed NPR currency; review and correct them as needed.
Always review extracted details, especially
when an SMS contains a balance or fee. The displayed date comes from SMS metadata,
not the date text in the message. Totals reflect counted records only; net movement
is not an account balance. Verify records against your bank statement.

## Date format

The default is Nepali (Bikram Sambat). Under **Settings > Date preference**, choose
BS or Gregorian (AD) as the primary date. **Transactions** groups messages by date,
with the newest dates and messages first, and shows the other calendar underneath.
Each transaction row shows its account and time, with an icon for its type. Beside
the category, it shows your personal remark if present, otherwise the SMS remark.
The app recognizes labeled remarks and supported transfer-message formats; when
an older record has no saved remark, it checks the SMS text stored with that record.
For older records without stored SMS text, Refresh SMS can recover missing details
if the original message is still available and included in the scan.
Transactions initially shows the last 30 days; use its period dropdown for the last
90 or 120 days, this BS year, custom dates or all time.
The category buttons and their icons filter that period by All, Loan, Income, Expense or
Uncategorized. Loan includes linked loan records; Income and Expense include
non-loan deposits and withdrawals with a known direction. Uncategorized includes
records of any direction, including loans, with that category. Preference-managed and
needs-review records can still appear, depending on transaction handling. Dashboard totals are unaffected.
Search within those filters by amount, account name or identifier, loan owner's
name, transaction category, or remark. Matching is case-insensitive. Use **Amount** to
filter by an exact amount or an inclusive minimum/maximum range; either range
endpoint may be left blank. Amounts are compared numerically in each currency
without conversion, and records with unknown amounts are excluded while the
amount filter is active. These filters do not change dashboard totals.
Active filters appear as removable chips on Transactions and the dashboard; removing
one chip leaves the other filters in place. Empty results offer a relevant next action.
The dashboard also defaults to the last 30 days. Days are inclusive and rolling ranges include today.
Other transaction dates use the chosen primary calendar. Dates and
times use the phone's time zone; the stored timestamp is unchanged.
Nepali conversion supports 1975-01-01 through 2100-12-30 BS. Dates outside that range
are explicitly marked as unavailable in BS, with the AD date shown instead.

When there are no imported transactions, Transactions shows sample transactions for illustration.
The samples are not saved and do not affect totals; they disappear when real
transactions are imported.

Nepali conversion uses [nepdate](https://github.com/AagitoEx/nepdate), an MIT-licensed
library. The project enables Android Java time desugaring for older supported devices.

## Accounts, wallets and categories

Use **Settings > Accounts & wallets** to create and edit bank account or wallet
profiles. Tap a profile to edit its settings, then expand **Transactions** to
see its date-grouped statement. Recognized SMS
account identifiers create bank profiles automatically; you can change the type to
wallet or other. Existing profile types and labels are preserved when upgrading.
The account list shows how many linked transactions use standard calculations, including
mixed or empty accounts, separately from whether SMS import is on or off. Marked
records with unclear details still need review before they affect totals.
Tap a transaction to assign its profile. Profile names and
types are for organization; they do not represent account balances.
The account page lists the primary SMS identifier and any merged identifiers.
Use **Separate** beside an additional identifier to create a new profile for it;
only transactions whose original source identifier exactly matches move to the new
profile. The new profile inherits the account type and import setting. Other
transactions remain where they are. Use **Merge another account** to move an
existing profile's transactions and identifiers into the selected account. This
removes the other profile and keeps the selected account's name, type and import
setting. Confirm either operation before it is applied; amounts, categories,
inclusion and loan links are unchanged.
From an account's detail page, use **Use standard calculations for all** to change
the marks of its currently linked records. When only some use standard calculations,
use **Follow setting for all transactions** to make every linked record follow the
global preference instead.
This does not change other accounts or the default for future imports. Records
needing review do not affect totals until their details are complete. Reopen any
settled loans before changing inclusion of their linked transactions.
When linked SMS contain one unambiguous bank name in an explicit `Bank:` / `Bank name:`
line or a standalone bank signature, it is appended to the displayed account name.
An automatically created account also saves the detected bank in its initial name;
existing custom names are not overwritten. Detection uses SMS text, not the sender,
and is not guaranteed; the displayed suffix for an existing account may disappear
if those records are deleted or conflicting names are found. Verify it against
your statement.

Account labels include sender names from linked transactions, with trailing `SMS`
and `ALERT` removed for display. The account page also shows the original sender
names. These may be phone numbers and are not verified bank names. Older records
may need an inbox re-import to recover sender information from matching messages
that are still available. Editable account names and stored sender details are unchanged.
After an inbox refresh, the app offers to link previously imported unassigned
records when it can now recognize their accounts. Confirming creates missing
profiles where allowed by account import settings; existing transaction details
and inclusion choices are retained. Choose **Not now** to leave them unassigned.

Enter the exact identifier as a single token appearing in the SMS, including any
masking characters (`*`, `#`, or `-`). Identifiers are case-insensitive and unique.
Add an identifier before turning off **Import new messages** for a profile. This
setting affects both inbox scans (including older, unimported messages) and automatic
SMS, not existing records or totals.
If any profile is disabled, messages that do not match a known enabled profile are
skipped, including new or unidentifiable accounts; add their exact identifiers first.
Messages matching multiple enabled profiles are skipped, as are messages containing
a disabled identifier even if another identifier is also present. The inbox import
reports skipped counts; Accounts displays a count of unresolved automatic messages.
Skipped messages remain in the SMS inbox and can be imported after changing settings.

For numeric masked identifiers with at least two `#` or `*` characters and four or
five visible trailing digits, recognized account variants can match when their
visible suffixes and any overlapping leading digits agree. For example,
`1##56789` matches `1###6789`. A missing prefix may match on the visible suffix.
Only the recognized account token is matched this way; exact matches elsewhere in
the SMS are still considered. An exact match for the recognized account takes
precedence over masked similarity, allowing explicitly separated identifiers to
stay separate. If multiple profiles match, the message is skipped;
matching a disabled profile also prevents import. Existing profiles and linked
transactions are not merged or reassigned automatically.

Different accounts can share visible digits, and transfers may contain multiple
identifiers, so review the results. The app cannot reliably identify an account
from an SMS that does not contain a matching identifier. Profiles without identifiers can still be assigned
manually, but their import setting cannot be disabled until an identifier is added.
Tap an account and optionally check **Delete existing transactions linked to this
account** when saving. The account remains; leaving the box unchecked keeps its
transactions. Deletion requires confirmation and changes totals and loan balances.
Reopen settled loans before deleting linked transactions. SMS remain on the phone
and may be imported again unless import is disabled.

To delete a bank, wallet or other account profile itself, open it and choose
**Delete account and its transactions**. After confirmation, all transactions
linked to that profile and its merged SMS identifiers are deleted together. Other
accounts and loan accounts remain, but loan balances may change. Reopen settled
loans first. SMS remain on the phone, and a later manual or automatic import may
recreate the profile and transactions.

Deposits offer income categories and withdrawals offer expense categories. Use
**Settings > Income & expense categories** to add, rename or delete categories.
Switch between the Income and Expenses tabs, then tap a category row to edit it.
Recognized category names have matching icons; other names use a tag icon.
Choose an optional color when adding a category, or tap an existing category and
select **Change color**. Matching transactions are highlighted in that color; income
and expense categories are configured separately. Choose **None** to remove the
highlight. Colors are included in backups and older backups restore without colors.
Loan-linked transactions show the loan icon instead of a direction arrow.
Renaming updates linked transactions in that direction; deleting makes them
Uncategorized without changing amounts or inclusion. You can also enter custom
categories on a transaction, which become choices for the same direction. Existing
categories are retained; changing a transaction's direction resets its category to
Uncategorized so a new appropriate category can be selected.

Under **Settings > Default import categories**, use the Deposits and Withdrawals
tabs to optionally enable one rule for each direction. For each, select NPR or USD, enter inclusive minimum and
maximum amounts, and choose a category for that direction. A zero minimum is
allowed; the maximum must be positive. Newly imported SMS transactions with a known
direction, positive amount and matching currency within the range receive the
default category. When a rule is enabled or changed, confirm to apply it to matching
existing transactions too, including manually categorized and loan-linked records.
Transactions outside the new rule retain their categories; disabling or saving an
unchanged rule does not recategorize existing records. No currency conversion is
performed. Duplicate imports keep their existing category, and categories can
still be edited later.
Renaming a category updates its rule; deleting it disables that rule. Rules are
included in backups and removed by app reset.

## Dashboard and loans

Under **Settings > Transaction handling**, choose how every transaction with
**Use standard calculations** unchecked is treated:

1. Show in Transactions, but not dashboard recent activity or calculations (default).
2. Hide from Transactions and dashboard recent activity, and do not count.
3. Show in both and count in calculations.

This setting also applies to transactions previously marked excluded. It changes no
individual marks, so switching back restores their earlier treatment. Incomplete
records never count, regardless of the setting. Account and loan detail pages retain
access to their linked records. Reopen settled loans with affected transactions before
switching into or out of the counting option. The preference is included in backups;
older backups and upgraded installations default to option 1.

The dashboard's **Accounts** selector can include multiple accounts and unassigned
transactions; by default it includes all, including newly created accounts. The filter
applies to totals, both charts and recent activity. It is retained on activity
recreation. Income and expense drilldowns carry the selection into Transactions,
where it can be cleared. The loan section remains all-time and across all accounts.

Under **Settings > Show USD on dashboard**, turn USD off to show only NPR in
dashboard totals, charts and recent activity. Transactions and account/loan
balances still retain their original currencies. The preference is included in backups.

The dashboard treats counted deposits as income and counted withdrawals as
expenses, except transactions linked to a loan, which are excluded from those totals.
Choose all time, this week, this or last BS month, this BS year,
the last 15, 30, 60, 90 or 120 days, or a custom inclusive date range. Weeks begin
on Sunday; rolling periods include today, and current week/month/year end today.
Last month means the complete previous BS month. Custom dates on both screens use
the BS or AD picker selected in Settings. BS dates are limited to the supported
Nepali calendar range; use AD for dates outside it. Days use the phone's time zone.
NPR and USD totals are displayed separately with no conversion. These are not bank
balances or accounting advice.
The dashboard's loan section shows all-time outstanding amounts for open lent and
borrowed loans in NPR, including manual adjustments, independently of the selected period and accounts.
Settled loans are excluded; negative balances indicate overpayment or a need for
review. Tap the section to open loan accounts.

The category pie chart follows the selected dashboard period. Choose the Income or
Expenses tab and NPR or USD to see category totals and percentages, including
Uncategorized. It uses assigned category colors where available and applies the
same inclusion, review and loan rules as the dashboard totals.

The six-month chart shows the current calendar month through today and the previous
five months, independently of the dashboard's selected period. It uses the chosen
BS or AD date preference (falling back to AD when BS dates are unavailable).
Switch between NPR and USD; tap a month to see exact income and expense amounts.
Chart totals follow the dashboard's inclusion and loan rules. The entire net income
card is red when NPR net income is negative and green otherwise; currencies remain separate.
Tap **Income** or **Expenses** to open the corresponding Transactions filter for
the selected dashboard period and accounts. Depending on the preference, the list can
also show non-counted and needs-review transactions.

Create a loan account for a person under **Settings > Loan accounts**, choosing
whether you lent to or borrowed from them. Tap a loan to see its details, linked
records and management actions. Open each relevant transaction, select that loan account, and
choose how it is counted. Set **Loan color** on the loan account to highlight all its
linked transactions; None uses their category colors instead. Loan colors and personal
remarks can also be edited for a settled loan without changing its balance. On upgrade,
the color of the most recent previously colored transaction becomes the loan account
color; unlinked transaction colors do not carry over.
For money lent, withdrawals increase the
amount owed to you and deposits reduce it; for money borrowed, deposits increase
what you owe and withdrawals reduce it. The global transaction handling preference
also controls whether unchecked transactions affect the balance. A negative outstanding amount indicates an overpayment
or a record requiring review. Loan accounts currently show NPR balances only.
New loan links and manual adjustments must use NPR. Existing non-NPR loan activity
is retained but hidden on the loan pages; transactions remain visible in Transactions
and adjustments are retained in backups. No currencies are converted.
Loan accounts display the person's name, with a green indicator for money given
and a red indicator for money borrowed.

In a loan account, use **Add manual adjustment** for cash activity or an earlier
opening balance. Choose whether it increases or decreases the amount owed and enter
an NPR amount and optional remark. Tap an adjustment to edit or
delete it. Adjustments affect loan balances and settlement confirmations, but not dashboard
income/expense totals or transaction lists. Avoid recording the same activity twice.

You can also create a loan account from the transaction review screen. The new
account is saved immediately and selected there; save the transaction to link it.
Cancelling the transaction review leaves the newly created loan account intact.

Marking a loan settled is manual and does not change its calculated outstanding
amount. The confirmation shows the amount even if it is not zero. Settled loans
remain visible; reopen one before linking transactions or changing linked amounts,
directions, inclusion, the loan link, or manual adjustments. Their categories and bank account labels
can still be edited. A new loan with the same person can use a separate account.
To delete a loan account, reopen it first if settled, then use **Delete loan account**
in its details. After confirmation, its manual adjustments are deleted and linked
transactions are kept but unlinked; counted transactions may then count as income
or expenses. This cannot be undone.

## Settings and files

Settings uses expandable groups for SMS, security, preferences, management, files,
dangerous actions and About. Tap a group heading to expand or collapse it. Settings
groups date preferences, account and loan profiles, category management,
backup/restore, spreadsheet tools and transaction deletion. You can delete one
transaction from its review screen or delete all transactions in Settings.
Deletion changes totals and loan balances but leaves profiles and manual adjustments intact. Reopen
settled loans before deleting linked transactions. SMS still in the inbox can be
imported again after a record is deleted.

**Settings > Reset app** resets the app after confirmation. It
deletes all transactions, bank/wallet and loan profiles (including settled loans and adjustments),
custom categories, and the local login; restores default settings including theme;
and turns off automatic SMS. A new local login must be created after reset.
It does not delete phone SMS, backup/export files or Android
permissions. Inbox messages can be imported again after reset. Create a backup first
if you need the current ledger.

**Backup** creates a versioned JSON file containing transactions and their original
SMS text and senders, account and loan profiles and adjustments, merged identifiers, links, categories and date preference. The
file is **not encrypted**; store it securely. Android permissions and the automatic
SMS toggle are not included. **Restore replaces** the current ledger rather than
merging, and requires confirmation. Invalid files or broken links are rejected
without committing partial changes. Create a current backup before restoring.
New SMS can be added after a restore if automatic SMS is enabled.
Spreadsheet export contains transactions only; use a full backup to transfer manual loan adjustments.

CSV and Excel `.xlsx` files contain transactions, including SMS text and senders, and are also
unencrypted. Export a file first and use it as the import template. Imports require
the exact exported header and column order:

`reference,timestamp_utc,account_name,account_type,account_identifier,source_account,direction,amount,category,remark,included,loan_person,loan_type,sms_body,currency,sms_sender,user_remark,loan_color`

`reference` is a unique, stable identifier (1–256 characters); existing references
are skipped rather than updated. Use an ISO 8601 UTC timestamp (for example
`2026-01-01T12:00:00Z`), `deposit`, `withdrawal` or `unknown` for direction, an
amount with at most two decimals (or empty for unknown), and `true` or `false` for
the standard-calculation mark (`false` follows the global setting). Currency must be
`NPR`, `USD` or `UNKNOWN`. Transactions require a known currency and direction
and a positive amount to affect totals.
Older exports without `sms_sender` remain importable; exports with the `amount_npr`
column and no currency column are imported as NPR. Older files without `user_remark`
and `loan_color` import with an empty personal remark and use the existing loan
account's color. A nonempty `loan_color` must match that account's color before import;
otherwise set the loan color first or clear the cell. Backups retain loan account colors
and personal remarks. Previous backups with individual loan transaction colors adopt
the most recent colored transaction's color for each loan account.
For unassigned accounts, leave account type and identifier empty and enter a
nonempty source account. For linked profiles, the account name, type (`bank`,
`wallet` or `other`) and identifier must match exactly one existing profile.
Loan person and loan type (`lent` or `borrowed`) must both be empty or match
exactly one existing open loan, and linked rows must use NPR. Reopen settled loans
before importing linked rows. For legacy non-NPR loan links, use a full backup
to preserve the links; spreadsheet import cannot recreate them.
Malformed new rows roll back the entire import; the result reports skipped
duplicate references. Spreadsheet imports do not create or restore profiles or
their additional identifiers.
Use a full backup to transfer profiles and all ledger data. The importer supports
CSV and the first worksheet of `.xlsx` files, not legacy `.xls` or formula cells.
Dates and amounts must be text or values in the format above, not Excel date
serials. CSV values beginning with spreadsheet formula characters are escaped on
export and unescaped on import; exercise care when opening files from others.
Files are limited to 32 MB.

The app requests permission before reading the inbox or receiving new SMS. The full
text and sender of matching messages, which may contain personal information, and a fingerprint
for duplicate detection are stored locally; no SMS data is sent to a server. For
records imported before this update, the original SMS text is not available in the
app. Automatic Android backups are disabled for this app; the manual backup above
is separate. Uninstalling the app deletes its
records, categories, accounts and loan accounts. Turning off automatic recording does not revoke Android's SMS permission; revoke it in app
settings if desired. SMS received while automatic recording is disabled can be
imported later.
Under **Settings > SMS import**, choose all time, the last three or six calendar
months, one year, or a custom start date. Scans include the start date in the
phone's time zone, using the SMS sent timestamp where available, otherwise its
received timestamp. The last scan summary counts all SMS scanned in the range,
new transactions, existing transactions, non-transactions, and messages skipped by
account rules. Duplicates keep their existing edits.

For a custom start date, **Import messages** asks before permanently removing
all ledger transactions before that date, including spreadsheet records. Accounts
and loans remain, but totals and loan balances can change. Reopen settled loans
first; back up the ledger if needed. The removal and scan roll back together if
the scan fails. SMS in the phone are not deleted. **Refresh SMS** never removes
transactions; when Auto SMS is off it uses the selected lookback.

**Auto SMS** records matching new incoming messages and schedules periodic scans
of the last calendar month when inbox access is granted. Android controls when
these scans run; they are not immediate or exact. While Auto SMS is on, Refresh
SMS also scans the last month regardless of the selected lookback. Grant SMS inbox
access through Import messages or Refresh SMS for automatic scans; receiving new
SMS alone does not grant inbox access. Transactions or dashboard updates when new
records arrive. If a custom start date is selected and is more recent than one
month ago, automatic scans and incoming SMS also respect that date; choosing a
different lookback removes the custom cutoff.

## Build and run

Open the project in Android Studio with JDK 17 and Android SDK 35 installed, sync
Gradle, and run on an Android device. Grant permissions only when prompted after
choosing an SMS feature. The app does not need to be the default SMS app.
Alternatively, run `./gradlew assembleDebug` with those prerequisites configured.
In Android Studio, select JDK 17 under **Settings > Build, Execution, Deployment >
Build Tools > Gradle > Gradle JDK**. The project's Gradle version cannot run on JDK 25.

**Device tests:** `connectedDebugAndroidTest` installs and then uninstalls the app,
deleting its on-device data. Run it only on a separate disposable emulator.

iOS does not allow apps to read the SMS inbox. Google Play restricts SMS permissions,
and this use case may not qualify for distribution there; publishing is not guaranteed.

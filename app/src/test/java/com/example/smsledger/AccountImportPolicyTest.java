package com.example.smsledger;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;

public class AccountImportPolicyTest {
    private LedgerDatabase.Account account(long id, String identifier, boolean enabled) {
        return new LedgerDatabase.Account(id, "Account", "bank", identifier, enabled);
    }

    @Test public void exactTokensMatchCaseInsensitivelyButNotSubstrings() {
        List<LedgerDatabase.Account> accounts = Collections.singletonList(account(1, "abc#1234", false));
        assertEquals(AccountImportPolicy.Action.DISABLED,
                AccountImportPolicy.decide("ABC#1234 deposited", "Unknown", accounts).action);
        assertEquals(AccountImportPolicy.Action.UNIDENTIFIED,
                AccountImportPolicy.decide("xabc#1234 deposited", "xabc#1234", accounts).action);
        assertEquals(AccountImportPolicy.Action.CREATE_PROFILE,
                AccountImportPolicy.decide("xabc#1234 deposited", "xabc#1234",
                        Collections.singletonList(account(1, "abc#1234", true))).action);
    }

    @Test public void disabledMatchesWinAndMultipleEnabledMatchesAreAmbiguous() {
        List<LedgerDatabase.Account> accounts = Arrays.asList(
                account(1, "1111", true), account(2, "2222", false), account(3, "3333", true));
        assertEquals(AccountImportPolicy.Action.DISABLED,
                AccountImportPolicy.decide("1111 to 2222 withdrawal", "1111", accounts).action);
        assertEquals(AccountImportPolicy.Action.AMBIGUOUS,
                AccountImportPolicy.decide("1111 to 3333 withdrawal", "1111", accounts).action);
        AccountImportPolicy.Decision one = AccountImportPolicy.decide("1111 1111 deposited", "1111", accounts);
        assertEquals(AccountImportPolicy.Action.USE_PROFILE, one.action);
        assertEquals(Long.valueOf(1), one.profileId);
    }

    @Test public void unidentifiableMessagesAreBlockedWhenAFilterIsActive() {
        assertEquals(AccountImportPolicy.Action.UNIDENTIFIED,
                AccountImportPolicy.decide("deposited nrs 100", "Unknown",
                        Collections.singletonList(account(1, "1111", false))).action);
        assertEquals(AccountImportPolicy.Action.UNASSIGNED,
                AccountImportPolicy.decide("deposited nrs 100", "Unknown",
                        Collections.singletonList(account(1, "1111", true))).action);
        assertFalse(AccountImportPolicy.validIdentifier("with spaces"));
        assertTrue(AccountImportPolicy.validIdentifier("1111#####2222"));
    }

    @Test public void matchesOnlyCompatibleVisibleMaskedDigits() {
        assertTrue(AccountImportPolicy.maskedIdentifiersMatch("1##56789", "1###6789"));
        assertTrue(AccountImportPolicy.maskedIdentifiersMatch("1###6789", "1##56789"));
        assertTrue(AccountImportPolicy.maskedIdentifiersMatch("12##56789", "1###6789"));
        assertTrue(AccountImportPolicy.maskedIdentifiersMatch("###6789", "1##56789"));
        assertTrue(AccountImportPolicy.maskedIdentifiersMatch("1**56789", "1###6789"));
        assertFalse(AccountImportPolicy.maskedIdentifiersMatch("1##56789", "2###6789"));
        assertFalse(AccountImportPolicy.maskedIdentifiersMatch("12##56789", "13###6789"));
        assertFalse(AccountImportPolicy.maskedIdentifiersMatch("1##56789", "1###6790"));
        assertFalse(AccountImportPolicy.maskedIdentifiersMatch("1##56789", "1##16789"));
        assertFalse(AccountImportPolicy.maskedIdentifiersMatch("123456789", "1###6789"));
        assertFalse(AccountImportPolicy.maskedIdentifiersMatch("AC#005XX6789", "1###6789"));
        assertFalse(AccountImportPolicy.maskedIdentifiersMatch("1#56789", "1###6789"));
    }

    @Test public void aliasesRespectDisabledAndAmbiguousProfilesAndIgnoreReferences() {
        String body = "Your 1###6789 was debited NPR 50";
        assertEquals(Long.valueOf(1), AccountImportPolicy.decide(body, "1###6789",
                Collections.singletonList(account(1, "1##56789", true))).profileId);
        assertEquals(AccountImportPolicy.Action.DISABLED, AccountImportPolicy.decide(body, "1###6789",
                Collections.singletonList(account(1, "1##56789", false))).action);
        List<LedgerDatabase.Account> ambiguous = Arrays.asList(
                account(1, "1##56789", true), account(2, "1##16789", true));
        assertEquals(AccountImportPolicy.Action.AMBIGUOUS,
                AccountImportPolicy.decide(body, "1###6789", ambiguous).action);
        assertEquals(AccountImportPolicy.Action.DISABLED, AccountImportPolicy.decide(body, "1###6789",
                Arrays.asList(account(1, "1##56789", true), account(2, "1##16789", false))).action);
        assertEquals(AccountImportPolicy.Action.CREATE_PROFILE, AccountImportPolicy.decide(
                "Your 2##12345 was debited NPR 50 ref 1###6789", "2##12345",
                Collections.singletonList(account(1, "1##56789", true))).action);
    }

    @Test public void explicitlySeparatedExactIdentifierWinsOverMaskedSimilarity() {
        List<LedgerDatabase.Account> profiles = Arrays.asList(
                account(1, "1##56789", false), account(2, "1###6789", true));
        AccountImportPolicy.Decision result = AccountImportPolicy.decide(
                "Your 1###6789 was debited NPR 50", "1###6789", profiles);
        assertEquals(AccountImportPolicy.Action.USE_PROFILE, result.action);
        assertEquals(Long.valueOf(2), result.profileId);
        assertEquals(AccountImportPolicy.Action.DISABLED, AccountImportPolicy.decide(
                "Your 1###6789 debited NPR 50 to 1##56789", "1###6789", profiles).action);
    }

    @Test public void shortAliasCannotOverrideConflictingVisibleDigits() {
        LedgerDatabase.Account profile = account(1, "1##56789", true);
        profile.identifiers.add("1###6789");
        assertEquals(AccountImportPolicy.Action.CREATE_PROFILE, AccountImportPolicy.decide(
                "Your 1##16789 was debited NPR 50", "1##16789",
                Collections.singletonList(profile)).action);
        assertEquals(AccountImportPolicy.Action.USE_PROFILE, AccountImportPolicy.decide(
                "Your 1###6789 was debited NPR 50", "1###6789",
                Collections.singletonList(profile)).action);
    }
}

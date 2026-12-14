package com.example.smsledger;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class AccountImportPolicy {
    enum Action { USE_PROFILE, CREATE_PROFILE, UNASSIGNED, DISABLED, AMBIGUOUS, UNIDENTIFIED }

    static final class Decision {
        final Action action;
        final Long profileId;

        Decision(Action action, Long profileId) {
            this.action = action;
            this.profileId = profileId;
        }
    }

    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9*#-]+");
    private static final Pattern MASKED_ACCOUNT = Pattern.compile("([0-9]*)([#*]{2,})([0-9]{4,5})");

    static boolean validIdentifier(String identifier) {
        return identifier != null && TOKEN.matcher(identifier).matches();
    }

    static boolean maskedIdentifiersMatch(String first, String second) {
        if (first == null || second == null) return false;
        Matcher a = MASKED_ACCOUNT.matcher(first);
        Matcher b = MASKED_ACCOUNT.matcher(second);
        if (!a.matches() || !b.matches()) return false;
        String prefixA = a.group(1), prefixB = b.group(1);
        if (!prefixA.startsWith(prefixB) && !prefixB.startsWith(prefixA)) return false;
        String suffixA = a.group(3), suffixB = b.group(3);
        return suffixA.endsWith(suffixB) || suffixB.endsWith(suffixA);
    }

    static boolean maskedIdentifierMatchesProfile(List<String> identifiers, String candidate) {
        Matcher parsed = MASKED_ACCOUNT.matcher(candidate == null ? "" : candidate);
        if (!parsed.matches()) return false;
        String prefix = parsed.group(1), suffix = parsed.group(3);
        boolean found = false;
        for (String identifier : identifiers) {
            Matcher known = MASKED_ACCOUNT.matcher(identifier);
            if (!known.matches()) continue;
            String knownPrefix = known.group(1), knownSuffix = known.group(3);
            if (!knownSuffix.substring(knownSuffix.length() - 4).equals(suffix.substring(suffix.length() - 4))) continue;
            if (!prefix.isEmpty() && !knownPrefix.isEmpty() && prefix.charAt(0) != knownPrefix.charAt(0)) continue;
            if (!maskedIdentifiersMatch(identifier, candidate)) return false;
            found = true;
        }
        return found;
    }

    static Decision decide(String body, String parsedAccount, List<LedgerDatabase.Account> accounts) {
        LedgerDatabase.Account match = null;
        boolean disabledIdentifierExists = false;
        boolean multipleMatches = false;
        boolean exactSourceExists = false;
        for (LedgerDatabase.Account account : accounts) {
            for (String identifier : account.identifiers) {
                if (identifier.equalsIgnoreCase(parsedAccount)) exactSourceExists = true;
            }
        }
        for (LedgerDatabase.Account account : accounts) {
            if (account.identifiers.isEmpty()) continue;
            if (!account.importEnabled) disabledIdentifierExists = true;
            Matcher tokens = TOKEN.matcher(body);
            boolean found = false;
            while (tokens.find()) {
                for (String identifier : account.identifiers) {
                    if (tokens.group().equalsIgnoreCase(identifier)) {
                        found = true;
                        break;
                    }
                }
                if (found) break;
            }
            if (!found && !exactSourceExists) {
                found = maskedIdentifierMatchesProfile(account.identifiers, parsedAccount);
            }
            if (!found) continue;
            if (!account.importEnabled) return new Decision(Action.DISABLED, account.id);
            if (match != null) multipleMatches = true;
            match = account;
        }
        if (multipleMatches) return new Decision(Action.AMBIGUOUS, null);
        if (match != null) return new Decision(Action.USE_PROFILE, match.id);
        if (disabledIdentifierExists) return new Decision(Action.UNIDENTIFIED, null);
        if (!"Unknown".equalsIgnoreCase(parsedAccount) && validIdentifier(parsedAccount)) {
            return new Decision(Action.CREATE_PROFILE, null);
        }
        return new Decision(Action.UNASSIGNED, null);
    }

    private AccountImportPolicy() {}
}

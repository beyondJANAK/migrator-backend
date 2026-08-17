package com.migrator.app.service.profile;

import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;

/**
 * Name-similarity scoring behind auto table and column mapping (Project_Requirement.md §8, §9, and
 * §25's "auto column mapping by similarity").
 *
 * <p>Everything here is a <b>guess</b>, and it is confined to this class so it stays one. Callers
 * get a 0-100 score and decide what to do with it; nothing in this file writes a mapping. The
 * scoring is deliberately unclever - normalise, compare, measure edit distance - because a matcher
 * that is right 95% of the time and confidently wrong the rest is worse than one whose mistakes are
 * obvious. Two databases that were meant to line up have names that differ by case, separators and
 * pluralisation, and that is what this covers.</p>
 */
@Component
public class NameMatcher {

    /** Below this, a pairing is not worth proposing - the user is better served by an empty slot. */
    public static final int SUGGESTION_THRESHOLD = 70;

    /** Prefixes some schemas put on every table; they carry no information about which table it is. */
    private static final Set<String> NOISE_PREFIXES = Set.of("tbl_", "tb_", "t_", "dim_", "fact_");

    /**
     * 0-100. 100 is an exact match once case and separators are ignored, not a promise that the
     * two columns hold the same thing.
     */
    public int score(String left, String right) {
        if (left == null || right == null) {
            return 0;
        }
        String a = normalize(left);
        String b = normalize(right);
        if (a.isEmpty() || b.isEmpty()) {
            return 0;
        }
        if (a.equals(b)) {
            return 100;
        }
        // users -> user, addresses -> address: the same table named on either side of an ORM.
        if (singular(a).equals(singular(b))) {
            return 95;
        }

        int distance = levenshtein(a, b);
        int longest = Math.max(a.length(), b.length());
        int similarity = (int) Math.round(100.0 * (longest - distance) / longest);

        // customer_id vs id inside a customer table: a containment is worth more than the edit
        // distance suggests, but never enough to outrank a real match on its own.
        if (a.contains(b) || b.contains(a)) {
            similarity = Math.max(similarity, 80);
        }
        return Math.max(0, Math.min(100, similarity));
    }

    /** True when the score is worth showing as a proposal. */
    public boolean isMatch(int score) {
        return score >= SUGGESTION_THRESHOLD;
    }

    /**
     * Case, separators and noise prefixes removed, so {@code CustomerID}, {@code customer_id} and
     * {@code tbl_customer_id} all reduce to the same thing.
     */
    public String normalize(String raw) {
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        for (String prefix : NOISE_PREFIXES) {
            if (lower.startsWith(prefix) && lower.length() > prefix.length()) {
                lower = lower.substring(prefix.length());
                break;
            }
        }
        return lower.replaceAll("[^a-z0-9]", "");
    }

    /**
     * A crude English de-pluralisation - enough for {@code users}/{@code user} and
     * {@code addresses}/{@code address}, which is what database naming actually throws at this.
     * Anything more would need a dictionary, and would still be wrong on {@code data} and
     * {@code status}.
     */
    private String singular(String normalized) {
        if (normalized.endsWith("ies") && normalized.length() > 4) {
            return normalized.substring(0, normalized.length() - 3) + "y";
        }
        if (normalized.endsWith("ses") || normalized.endsWith("xes") || normalized.endsWith("zes")) {
            return normalized.substring(0, normalized.length() - 2);
        }
        if (normalized.endsWith("s") && !normalized.endsWith("ss") && normalized.length() > 3) {
            return normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    /**
     * Edit distance, two rows rather than a full matrix - identifiers are short, but this runs
     * once per source-column-by-destination-column pair and a wide table squares quickly.
     */
    private int levenshtein(String a, String b) {
        int[] previous = new int[b.length() + 1];
        int[] current = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            previous[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int substitution = previous[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1);
                current[j] = Math.min(substitution, Math.min(previous[j] + 1, current[j - 1] + 1));
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[b.length()];
    }
}

package users_auth.auth;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * How much a user looks like what was typed in the share autocomplete (US #7). It is not an exact
 * match: a prefix, a word of the name or email, a typo or the letters in order also count, best
 * first. 0 means it does not look like it.
 */
final class UserMatcher {

    static final int NO_MATCH = 0;

    private static final int EXACT = 100;
    private static final int PREFIX = 90;
    private static final int WORD_PREFIX = 80;
    private static final int CONTAINS = 70;
    private static final int TYPO = 60;
    private static final int TYPO_PENALTY = 10;
    private static final int IN_ORDER = 30;

    /** Shorter queries are not compared with typos: two letters look like everything. */
    private static final int MIN_FUZZY_LENGTH = 3;

    private static final int SHORT_QUERY = 4;

    private static final Pattern SEPARATORS = Pattern.compile("[\\s._@+\\-]+");
    private static final Pattern ACCENTS = Pattern.compile("\\p{M}");

    private UserMatcher() {}

    /** The best score of the query against any of the user's fields (name, nickname, email). */
    static int score(String query, List<String> fields) {
        String q = normalize(query);
        if (q.isEmpty()) {
            return 1;
        }
        int best = NO_MATCH;
        for (String field : fields) {
            best = Math.max(best, scoreField(q, normalize(field)));
        }
        return best;
    }

    static String normalize(String text) {
        if (text == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(text.trim(), Normalizer.Form.NFD);
        return ACCENTS.matcher(decomposed).replaceAll("").toLowerCase(Locale.ROOT);
    }

    private static int scoreField(String q, String field) {
        if (field.isEmpty()) {
            return NO_MATCH;
        }
        if (field.equals(q)) {
            return EXACT;
        }
        if (field.startsWith(q)) {
            return PREFIX;
        }
        List<String> words = words(field);
        if (words.stream().anyMatch(w -> w.startsWith(q))) {
            return WORD_PREFIX;
        }
        if (field.contains(q)) {
            return CONTAINS;
        }
        return Math.max(typoScore(q, words), inOrder(q, field) ? IN_ORDER : NO_MATCH);
    }

    /** "pepr" is "pepe" with one letter wrong: compared with the start of every word. */
    private static int typoScore(String q, List<String> words) {
        if (q.length() < MIN_FUZZY_LENGTH) {
            return NO_MATCH;
        }
        int allowed = q.length() <= SHORT_QUERY ? 1 : 2;
        int best = Integer.MAX_VALUE;
        for (String word : words) {
            String start = word.length() > q.length() ? word.substring(0, q.length()) : word;
            best = Math.min(best, Math.min(distance(q, start), distance(q, word)));
        }
        return best <= allowed ? TYPO - TYPO_PENALTY * best : NO_MATCH;
    }

    /** "ppe" is in "pepe": every letter appears, in the same order. */
    private static boolean inOrder(String q, String field) {
        if (q.length() < MIN_FUZZY_LENGTH) {
            return false;
        }
        int next = 0;
        for (int i = 0; i < field.length() && next < q.length(); i++) {
            if (field.charAt(i) == q.charAt(next)) {
                next++;
            }
        }
        return next == q.length();
    }

    private static List<String> words(String field) {
        List<String> words = new ArrayList<>();
        for (String word : SEPARATORS.split(field)) {
            if (!word.isEmpty()) {
                words.add(word);
            }
        }
        return words;
    }

    /** Levenshtein distance: letters to add, remove or change to go from one text to the other. */
    static int distance(String a, String b) {
        int[] previous = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            previous[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            previous = nextRow(previous, a.charAt(i - 1), b, i);
        }
        return previous[b.length()];
    }

    private static int[] nextRow(int[] previous, char letter, String b, int row) {
        int[] current = new int[b.length() + 1];
        current[0] = row;
        for (int j = 1; j <= b.length(); j++) {
            int change = letter == b.charAt(j - 1) ? 0 : 1;
            current[j] =
                    Math.min(
                            Math.min(current[j - 1] + 1, previous[j] + 1),
                            previous[j - 1] + change);
        }
        return current;
    }
}

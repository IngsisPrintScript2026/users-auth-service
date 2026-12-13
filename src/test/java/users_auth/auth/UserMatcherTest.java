package users_auth.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class UserMatcherTest {

    private static int score(String query, String... fields) {
        return UserMatcher.score(query, List.of(fields));
    }

    @Test
    void ranksExactThenPrefixThenWordThenContained() {
        int exact = score("pepe", "pepe");
        int prefix = score("pep", "pepe");
        int word = score("perez", "Ana Perez");
        int contained = score("epe", "pepe");

        assertTrue(exact > prefix && prefix > word && word > contained);
    }

    @Test
    void toleratesTyposAndLettersInOrder() {
        assertTrue(score("pepr", "pepe@gmail.com") > UserMatcher.NO_MATCH);
        assertTrue(score("ppe", "pepe") > UserMatcher.NO_MATCH);
        int inOrder = score("pegm", "pepe@gmail.com");
        assertTrue(inOrder > UserMatcher.NO_MATCH);
        assertTrue(score("pepr", "pepe") > inOrder);
    }

    @Test
    void ignoresCaseAndAccents() {
        assertEquals(score("perez", "Ana Perez"), score("PÉREZ", "Ana Pérez"));
    }

    @Test
    void shortOrUnrelatedQueriesDoNotMatchByAccident() {
        assertEquals(UserMatcher.NO_MATCH, score("zq", "pepe"));
        assertEquals(UserMatcher.NO_MATCH, score("xyz", "pepe", "pepe@gmail.com"));
        assertEquals(UserMatcher.NO_MATCH, score("pepe", "", "  "));
    }

    @Test
    void aBlankQueryMatchesEveryone() {
        assertEquals(1, score("  ", "pepe"));
        assertEquals(1, UserMatcher.score(null, List.of("pepe")));
    }

    @Test
    void distanceCountsEdits() {
        assertEquals(0, UserMatcher.distance("ana", "ana"));
        assertEquals(1, UserMatcher.distance("pepr", "pepe"));
        assertEquals(3, UserMatcher.distance("", "abc"));
    }
}

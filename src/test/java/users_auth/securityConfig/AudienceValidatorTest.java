package users_auth.securityConfig;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class AudienceValidatorTest {

    private final AudienceValidator validator =
            new AudienceValidator("https://snippet-search-ingsis");

    private static Jwt tokenFor(String audience) {
        return Jwt.withTokenValue("t").header("alg", "none").audience(List.of(audience)).build();
    }

    @Test
    void acceptsTheExpectedAudience() {
        assertFalse(validator.validate(tokenFor("https://snippet-search-ingsis")).hasErrors());
    }

    @Test
    void rejectsAnotherAudience() {
        assertTrue(validator.validate(tokenFor("https://otra-api")).hasErrors());
    }
}

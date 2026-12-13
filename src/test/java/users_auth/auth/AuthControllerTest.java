package users_auth.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import users_auth.dto.PaginatedUsers;
import users_auth.dto.UserResult;

class AuthControllerTest {

    private final AuthService service = mock(AuthService.class);
    private final AuthController controller = new AuthController(service);

    @Test
    void delegatesExistenceAndSearch() {
        PaginatedUsers page = new PaginatedUsers(0, 10, 1, List.of(new UserResult("a", "Ana")));
        when(service.userExists("a")).thenReturn(true);
        when(service.getUsers("an", 0, 10, null)).thenReturn(page);
        when(service.getUsers("an", 0, 10, "auth0|me")).thenReturn(page);

        assertTrue(controller.userExists(null, "a"));
        assertEquals(page, controller.getUsers(null, "an", 0, 10).getBody());
        Jwt me = Jwt.withTokenValue("t").header("alg", "none").subject("auth0|me").build();
        assertEquals(page, controller.getUsers(me, "an", 0, 10).getBody());
    }

    @Test
    void namesTheUserOrSaysUnknown() {
        when(service.getUserById("a")).thenReturn(new UserResult("a", "Ana"));
        when(service.getUserById("b")).thenReturn(null);
        when(service.getUserById("c")).thenThrow(new RuntimeException("Auth0 down"));

        assertEquals("Ana", controller.findUserName(null, "a"));
        assertEquals("Unknown", controller.findUserName(null, "b"));
        assertEquals("Unknown", controller.findUserName(null, "c"));
    }
}

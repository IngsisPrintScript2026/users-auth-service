package users_auth.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import users_auth.dto.PaginatedUsers;
import users_auth.dto.UserResult;

/** Auth0's Management API answered by a mock server. */
class AuthServiceTest {

    private static final String USERS =
            "[{\"user_id\":\"auth0|1\",\"name\":\"Ana Perez\",\"email\":\"ana@test.com\"},"
                    + "{\"user_id\":\"auth0|2\",\"nickname\":\"pepe\",\"email\":\"pepe@test.com\"},"
                    + "{\"user_id\":\"auth0|3\",\"email\":\"sin-nombre@test.com\"}]";

    private MockRestServiceServer auth0;
    private AuthService service;

    @BeforeEach
    void setUp() {
        RestTemplate rest = new RestTemplate();
        auth0 = MockRestServiceServer.bindTo(rest).ignoreExpectOrder(true).build();
        service = new AuthService(rest);
        ReflectionTestUtils.setField(service, "domain", "tenant.auth0.com");
        ReflectionTestUtils.setField(service, "clientId", "id");
        ReflectionTestUtils.setField(service, "clientSecret", "secret");
        ReflectionTestUtils.setField(service, "usersConnection", "snippet-searcher-users");
        auth0.expect(ExpectedCount.manyTimes(), requestTo("https://tenant.auth0.com/oauth/token"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"access_token\":\"mgmt\"}", MediaType.APPLICATION_JSON));
    }

    private void usersAnswer() {
        auth0.expect(
                        ExpectedCount.manyTimes(),
                        requestTo(Matchers.startsWith("https://tenant.auth0.com/api/v2/users?")))
                .andExpect(header("Authorization", "Bearer mgmt"))
                .andExpect(requestTo(Matchers.containsString("snippet-searcher-users")))
                .andRespond(withSuccess(USERS, MediaType.APPLICATION_JSON));
    }

    @Test
    void searchesByNameNicknameOrEmail() {
        usersAnswer();
        assertEquals(
                List.of(new UserResult("auth0|1", "Ana Perez")), service.getUsersByName("ana"));
        assertEquals(List.of(new UserResult("auth0|2", "pepe")), service.getUsersByName("PEPE"));
        assertEquals(
                List.of(new UserResult("auth0|3", "Unknown")),
                service.getUsersByName("sin-nombre"));
    }

    @Test
    void aBlankNameListsEveryUserPaginated() {
        usersAnswer();
        PaginatedUsers first = service.getUsers(null, 0, 2);
        PaginatedUsers last = service.getUsers("", 1, 2);
        PaginatedUsers beyond = service.getUsers(" ", 5, 2);

        assertEquals(3, first.count());
        assertEquals(2, first.users().size());
        assertEquals(List.of(new UserResult("auth0|3", "Unknown")), last.users());
        assertTrue(beyond.users().isEmpty());
    }

    @Test
    void userExistsTreatsNotFoundAndMalformedIdsAsMissing() {
        auth0.expect(requestTo("https://tenant.auth0.com/api/v2/users/auth0%7C1"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        auth0.expect(requestTo("https://tenant.auth0.com/api/v2/users/auth0%7C9"))
                .andRespond(withResourceNotFound());
        auth0.expect(requestTo("https://tenant.auth0.com/api/v2/users/basura"))
                .andRespond(withBadRequest());

        assertTrue(service.userExists("auth0|1"));
        assertFalse(service.userExists("auth0|9"));
        assertFalse(service.userExists("basura"));
    }

    @Test
    void anAuth0FailureIsReported() {
        auth0.expect(requestTo("https://tenant.auth0.com/api/v2/users/auth0%7C1"))
                .andRespond(withServerError());
        assertThrows(RuntimeException.class, () -> service.userExists("auth0|1"));
    }

    @Test
    void getsAUserByIdWithItsDisplayName() {
        auth0.expect(requestTo("https://tenant.auth0.com/api/v2/users/auth0%7C2"))
                .andRespond(
                        withSuccess(
                                "{\"user_id\":\"auth0|2\",\"nickname\":\"pepe\"}",
                                MediaType.APPLICATION_JSON));
        auth0.expect(requestTo("https://tenant.auth0.com/api/v2/users/auth0%7C7"))
                .andRespond(withBadRequest());

        assertEquals(new UserResult("auth0|2", "pepe"), service.getUserById("auth0|2"));
        assertThrows(RuntimeException.class, () -> service.getUserById("auth0|7"));
    }

    @Test
    void failsWithoutAManagementToken() {
        RestTemplate rest = new RestTemplate();
        MockRestServiceServer noToken = MockRestServiceServer.bindTo(rest).build();
        AuthService broken = new AuthService(rest);
        ReflectionTestUtils.setField(broken, "domain", "tenant.auth0.com");
        noToken.expect(requestTo("https://tenant.auth0.com/oauth/token"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThrows(RuntimeException.class, () -> broken.userExists("auth0|1"));
    }
}

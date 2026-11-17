package users_auth.auth;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;
import users_auth.dto.PaginatedUsers;
import users_auth.dto.UserResult;

@Service
public class AuthService {

    @Value("${AUTH0_DOMAIN}")
    private String domain;

    @Value("${AUTH0_MGMT_CLIENT_ID}")
    private String clientId;

    @Value("${AUTH0_MGMT_CLIENT_SECRET}")
    private String clientSecret;

    @Value("${AUTH0_MGMT_AUDIENCE}")
    private String audience;

    /**
     * Conexión de Auth0 de la que salen los usuarios del TP. El tenant es compartido con otras
     * apps: sin este filtro se listarían sus usuarios. Vacío = todos los usuarios del tenant.
     */
    @Value("${AUTH0_USERS_CONNECTION:}")
    private String usersConnection;

    private final RestTemplate restTemplate;

    public AuthService() {
        this(new RestTemplate());
    }

    /** For tests: lets them answer the Auth0 calls. */
    AuthService(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    private String getManagementToken() {
        ResponseEntity<Map> response =
                restTemplate.exchange(
                        "https://" + domain + "/oauth/token",
                        HttpMethod.POST,
                        tokenRequest(),
                        Map.class);
        if (response.getBody() == null || !response.getBody().containsKey("access_token")) {
            throw new RuntimeException("Failed to obtain management token");
        }
        return (String) response.getBody().get("access_token");
    }

    private HttpEntity<Map<String, String>> tokenRequest() {
        Map<String, String> body =
                Map.of(
                        "client_id",
                        clientId,
                        "client_secret",
                        clientSecret,
                        "audience",
                        "https://" + domain + "/api/v2/",
                        "grant_type",
                        "client_credentials");
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return new HttpEntity<>(body, headers);
    }

    private HttpEntity<Void> authorized() {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(getManagementToken());
        headers.setContentType(MediaType.APPLICATION_JSON);
        return new HttpEntity<>(headers);
    }

    /**
     * Whether the user exists. A malformed id is answered by Auth0 with 400: it does not exist
     * either (before, it ended as a 500 when sharing a snippet).
     */
    public boolean userExists(String userId) {
        String url = String.format("https://%s/api/v2/users/%s", domain, userId);
        try {
            return restTemplate
                            .exchange(url, HttpMethod.GET, authorized(), String.class)
                            .getStatusCode()
                    == HttpStatus.OK;
        } catch (HttpClientErrorException.NotFound | HttpClientErrorException.BadRequest e) {
            return false;
        } catch (Exception e) {
            throw new RuntimeException("Error querying Auth0", e);
        }
    }

    /** Users of the connection whose name, nickname or email contains the text (all if blank). */
    public List<UserResult> getUsersByName(String name) {
        String search = name == null ? "" : name.toLowerCase().trim();
        List<UserResult> results = new ArrayList<>();
        for (Map<String, Object> user : fetchUsers()) {
            if (search.isEmpty() || matches(user, search)) {
                results.add(new UserResult((String) user.get("user_id"), displayName(user)));
            }
        }
        return results;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> fetchUsers() {
        UriComponentsBuilder uri =
                UriComponentsBuilder.fromUriString("https://" + domain + "/api/v2/users")
                        .queryParam("per_page", 100)
                        .queryParam("page", 0);
        if (usersConnection != null && !usersConnection.isBlank()) {
            uri.queryParam("search_engine", "v3")
                    .queryParam("q", "identities.connection:\"" + usersConnection.trim() + "\"");
        }
        URI url = uri.encode().build().toUri();
        try {
            List<Map<String, Object>> users =
                    restTemplate.exchange(url, HttpMethod.GET, authorized(), List.class).getBody();
            return users == null ? List.of() : users;
        } catch (HttpClientErrorException e) {
            throw new RuntimeException(
                    "Error searching users in Auth0: " + e.getResponseBodyAsString(), e);
        }
    }

    private static boolean matches(Map<String, Object> user, String search) {
        return displayName(user).toLowerCase().contains(search)
                || String.valueOf(user.getOrDefault("nickname", "")).toLowerCase().contains(search)
                || String.valueOf(user.getOrDefault("email", "")).toLowerCase().contains(search);
    }

    private static String displayName(Map<?, ?> user) {
        Object name = user.get("name") != null ? user.get("name") : user.get("nickname");
        return name != null ? name.toString() : "Unknown";
    }

    public UserResult getUserById(String userId) {
        String url = String.format("https://%s/api/v2/users/%s", domain, userId);
        try {
            Map<?, ?> user =
                    restTemplate.exchange(url, HttpMethod.GET, authorized(), Map.class).getBody();
            return user == null
                    ? null
                    : new UserResult((String) user.get("user_id"), displayName(user));
        } catch (HttpClientErrorException e) {
            throw new RuntimeException(
                    "Error getting user from Auth0: " + e.getResponseBodyAsString(), e);
        }
    }

    public PaginatedUsers getUsers(String name, int page, int pageSize) {
        // Blank name = every user (it used to search for a literal "*" and find none).
        List<UserResult> allUsers = getUsersByName(name);

        int total = allUsers.size();
        int fromIndex = Math.max(0, page * pageSize);
        if (fromIndex >= total) {
            return new PaginatedUsers(page, pageSize, total, List.of());
        }
        int toIndex = Math.min(fromIndex + pageSize, total);
        List<UserResult> paginated = allUsers.subList(fromIndex, toIndex);
        return new PaginatedUsers(page, pageSize, total, paginated);
    }
}

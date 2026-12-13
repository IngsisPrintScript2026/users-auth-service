package users_auth.auth;

import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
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

    /** Auth0 answers at most 100 users a page and 1000 in all with page and per_page. */
    private static final int AUTH0_PAGE_SIZE = 100;

    private static final int AUTH0_MAX_PAGES = 10;

    private static final int MAX_PAGE_SIZE = 50;

    private static final long TOKEN_MARGIN_SECONDS = 60;

    private final RestTemplate restTemplate;

    private String cachedToken;

    private long tokenExpiresAt;

    public AuthService() {
        this(new RestTemplate());
    }

    /** For tests: lets them answer the Auth0 calls. */
    AuthService(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    /** The management token lasts hours: it is asked for again only a minute before it expires. */
    private synchronized String getManagementToken() {
        if (cachedToken != null && System.currentTimeMillis() < tokenExpiresAt) {
            return cachedToken;
        }
        ResponseEntity<Map> response =
                restTemplate.exchange(
                        "https://" + domain + "/oauth/token",
                        HttpMethod.POST,
                        tokenRequest(),
                        Map.class);
        if (response.getBody() == null || !response.getBody().containsKey("access_token")) {
            throw new RuntimeException("Failed to obtain management token");
        }
        Object expiresIn = response.getBody().get("expires_in");
        long seconds = expiresIn instanceof Number n ? n.longValue() : 0;
        cachedToken = (String) response.getBody().get("access_token");
        tokenExpiresAt =
                System.currentTimeMillis() + Math.max(0, seconds - TOKEN_MARGIN_SECONDS) * 1000;
        return cachedToken;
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

    /**
     * Users of the connection that look like the text (US #7), the most alike first: exact, prefix,
     * a word of the name or email, a typo or the letters in order. All of them, by name, if blank.
     */
    public List<UserResult> getUsersByName(String name) {
        return search(name, null);
    }

    private List<UserResult> search(String name, String excludedUserId) {
        List<Ranked> ranked = new ArrayList<>();
        for (Map<String, Object> user : fetchUsers()) {
            String userId = (String) user.get("user_id");
            int score = UserMatcher.score(name, fields(user));
            if (score > UserMatcher.NO_MATCH && !userId.equals(excludedUserId)) {
                ranked.add(new Ranked(new UserResult(userId, displayName(user)), score));
            }
        }
        ranked.sort(
                Comparator.comparingInt(Ranked::score)
                        .reversed()
                        .thenComparing(r -> r.user().name(), String.CASE_INSENSITIVE_ORDER));
        return ranked.stream().map(Ranked::user).toList();
    }

    private record Ranked(UserResult user, int score) {}

    private static List<String> fields(Map<String, Object> user) {
        String email = String.valueOf(user.getOrDefault("email", ""));
        return List.of(
                displayName(user),
                String.valueOf(user.getOrDefault("nickname", "")),
                email,
                email.contains("@") ? email.substring(0, email.indexOf('@')) : email);
    }

    /** Every page of users of the connection, not only the first 100. */
    private List<Map<String, Object>> fetchUsers() {
        List<Map<String, Object>> users = new ArrayList<>();
        for (int page = 0; page < AUTH0_MAX_PAGES; page++) {
            List<Map<String, Object>> batch = fetchUsersPage(page);
            users.addAll(batch);
            if (batch.size() < AUTH0_PAGE_SIZE) {
                break;
            }
        }
        return users;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> fetchUsersPage(int page) {
        UriComponentsBuilder uri =
                UriComponentsBuilder.fromUriString("https://" + domain + "/api/v2/users")
                        .queryParam("per_page", AUTH0_PAGE_SIZE)
                        .queryParam("page", page);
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

    /**
     * A page of the users that look like the name (10 by default), without the one asking: a
     * snippet is not shared with its own owner.
     */
    public PaginatedUsers getUsers(String name, int page, int pageSize, String excludedUserId) {
        List<UserResult> matches = search(name, excludedUserId);
        int size = Math.min(Math.max(1, pageSize), MAX_PAGE_SIZE);
        int current = Math.max(0, page);
        int total = matches.size();
        long fromIndex = (long) current * size;
        if (fromIndex >= total) {
            return new PaginatedUsers(current, size, total, List.of());
        }
        int toIndex = (int) Math.min(fromIndex + size, total);
        return new PaginatedUsers(current, size, total, matches.subList((int) fromIndex, toIndex));
    }
}

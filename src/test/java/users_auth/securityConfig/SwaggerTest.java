package users_auth.securityConfig;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** The docs are public and their URLs relative, so they also work behind the /auth/ prefix. */
@SpringBootTest(
        properties = {
            "spring.datasource.url=jdbc:h2:mem:swagger",
            "spring.datasource.driver-class-name=org.h2.Driver",
            "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
            "AUTH0_ISSUER_URI=https://issuer.test/",
            "AUTH0_AUDIENCE=aud",
            "AUTH0_DOMAIN=tenant.test",
            "AUTH0_MGMT_CLIENT_ID=id",
            "AUTH0_MGMT_CLIENT_SECRET=secret",
            "AUTH0_MGMT_AUDIENCE=mgmt"
        })
@AutoConfigureMockMvc
class SwaggerTest {

    @Autowired private MockMvc mvc;

    @MockitoBean private JwtDecoder jwtDecoder;

    @Test
    void apiDocsArePublicAndUseARelativeServer() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.servers[0].url").value("../"))
                .andExpect(jsonPath("$.paths['/users']").exists())
                .andExpect(
                        jsonPath("$.components.securitySchemes['bearer-jwt'].scheme")
                                .value("bearer"));
    }

    @Test
    void swaggerUiLoadsItsConfigWithRelativeUrls() throws Exception {
        mvc.perform(get("/v3/api-docs/swagger-config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value("../v3/api-docs"));
        mvc.perform(get("/swagger-ui/swagger-initializer.js"))
                .andExpect(status().isOk())
                .andExpect(
                        org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                                .string(containsString("../v3/api-docs/swagger-config")));
    }

    @Test
    void endpointsStillNeedAToken() throws Exception {
        mvc.perform(get("/users")).andExpect(status().isUnauthorized());
    }
}

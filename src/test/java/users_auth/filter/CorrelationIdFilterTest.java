package users_auth.filter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    private String[] seenAndReturned(String incoming) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (incoming != null) {
            request.addHeader("X-Correlation-Id", incoming);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> seen = new AtomicReference<>();
        filter.doFilter(request, response, (req, res) -> seen.set(MDC.get("correlationId")));
        return new String[] {seen.get(), response.getHeader("X-Correlation-Id")};
    }

    @Test
    void keepsAValidIncomingIdAndEchoesIt() throws Exception {
        String[] result = seenAndReturned("abc-123");
        assertEquals("abc-123", result[0]);
        assertEquals("abc-123", result[1]);
        assertNull(MDC.get("correlationId"));
    }

    @Test
    void createsOneWhenMissingOrInvalid() throws Exception {
        String[] missing = seenAndReturned(null);
        assertEquals(36, missing[0].length());
        assertEquals(missing[0], missing[1]);

        String[] invalid = seenAndReturned("bad id\nwith newline");
        assertNotEquals("bad id\nwith newline", invalid[0]);
        assertEquals(36, invalid[0].length());
    }
}

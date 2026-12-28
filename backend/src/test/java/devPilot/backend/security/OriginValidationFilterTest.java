package devPilot.backend.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.FilterChain;

class OriginValidationFilterTest {

    private final OriginValidationFilter filter =
            new OriginValidationFilter("http://localhost:3000/, https://DEVPILOT.APP ");

    @Test
    void allowsMutatingRequestFromAllowedOrigin() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/chat/sessions/1/messages");
        req.addHeader("Origin", "http://localhost:3000");
        MockHttpServletResponse res = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(req, res, chain);

        verify(chain).doFilter(req, res);
    }

    @Test
    void allowsMutatingRequestFromAllowedRefererWhenOriginMissing() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("DELETE", "/api/chat/sessions/1");
        req.addHeader("Referer", "https://devpilot.app/chat/abc?tab=1");
        MockHttpServletResponse res = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(req, res, chain);

        verify(chain).doFilter(req, res);
    }

    @Test
    void skipsSafeGetRequests() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/repos");
        req.addHeader("Origin", "https://evil.example");
        MockHttpServletResponse res = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(req, res, chain);

        verify(chain).doFilter(req, res);
    }

    @Test
    void rejectsDisallowedOriginWithForbidden() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/repos/1/cancel");
        req.addHeader("Origin", "https://evil.example");
        MockHttpServletResponse res = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(req, res, chain);

        assertEquals(403, res.getStatus());
        assertTrue(res.getContentAsString().contains("Request origin is not allowed"));
        verify(chain, never()).doFilter(req, res);
    }

    @Test
    void rejectsMalformedOrDisallowedRefererWhenOriginMissing() throws Exception {
        MockHttpServletRequest badRef = new MockHttpServletRequest("PATCH", "/api/repos/1");
        badRef.addHeader("Referer", "not a valid uri");
        MockHttpServletResponse res = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(badRef, res, chain);

        assertEquals(403, res.getStatus());
        verify(chain, never()).doFilter(badRef, res);
    }
}

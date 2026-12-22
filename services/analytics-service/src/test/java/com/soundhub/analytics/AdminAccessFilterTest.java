package com.soundhub.analytics;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AdminAccessFilterTest {
    private static final String KEY = "internal-key-for-filter-unit-test";
    private final AdminAccessFilter filter = new AdminAccessFilter(KEY);

    private int status(String path, String key, String role) throws Exception {
        var request = new MockHttpServletRequest("GET", path);
        request.addHeader("X-SoundHub-Token", key);
        request.addHeader("X-SoundHub-Role", role);
        request.addHeader("X-SoundHub-Uid", "test");
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> response.setStatus(204));
        return response.getStatus();
    }

    @Test
    void requiresBothTrustedGatewayAndAdmin() throws Exception {
        assertEquals(401, status("/api/v1/analytics", "fake", "ADMIN"));
        assertEquals(403, status("/api/v1/analytics", KEY, "ARTIST"));
        assertEquals(403, status("/api/v1/analytics", KEY, "LISTENER"));
        assertEquals(204, status("/api/v1/analytics", KEY, "ADMIN"));
        assertEquals(204, status("/actuator/health", "", ""));
    }
}

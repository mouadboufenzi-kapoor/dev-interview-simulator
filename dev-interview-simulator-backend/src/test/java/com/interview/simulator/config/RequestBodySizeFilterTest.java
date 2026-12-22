package com.interview.simulator.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class RequestBodySizeFilterTest {

    private final RequestBodySizeFilter filter = new RequestBodySizeFilter();

    @Test
    void contentLengthOverLimitIsRejectedWith413() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
        request.setContent(new byte[RequestBodySizeFilter.MAX_BODY_BYTES + 1]);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(413, response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    void bodyWithoutContentLengthOverLimitIsRejectedWith413() throws Exception {
        MockHttpServletRequest request = chunkedRequest("POST", "/api/auth/login");
        request.setContent(new byte[RequestBodySizeFilter.MAX_BODY_BYTES + 1]);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(413, response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    void bodyWithoutContentLengthUnderLimitIsForwardedReadable() throws Exception {
        MockHttpServletRequest request = chunkedRequest("POST", "/api/auth/login");
        request.setContent("{\"message\":\"Bonjour\"}".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertNotNull(chain.getRequest());
        assertEquals("{\"message\":\"Bonjour\"}",
                new String(chain.getRequest().getInputStream().readAllBytes(), StandardCharsets.UTF_8));
    }

    @Test
    void contentLengthUnderLimitIsForwarded() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/assistant/chat");
        request.setContent("{\"message\":\"Bonjour\"}".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertNotNull(chain.getRequest());
        assertEquals(200, response.getStatus());
    }

    @Test
    void adminImportPathIsExcluded() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/admin/challenges/import");
        request.setContent(new byte[RequestBodySizeFilter.MAX_BODY_BYTES + 1]);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertNotNull(chain.getRequest());
    }

    @Test
    void nonApiPathIsIgnored() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/other");
        request.setContent(new byte[RequestBodySizeFilter.MAX_BODY_BYTES + 1]);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertNotNull(chain.getRequest());
    }

    private static MockHttpServletRequest chunkedRequest(String method, String path) {
        return new MockHttpServletRequest(method, path) {
            @Override
            public long getContentLengthLong() {
                return -1L;
            }

            @Override
            public int getContentLength() {
                return -1;
            }
        };
    }
}

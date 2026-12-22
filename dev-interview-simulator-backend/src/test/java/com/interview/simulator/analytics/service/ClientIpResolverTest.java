package com.interview.simulator.analytics.service;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientIpResolverTest {

    private static final String PEER_ADDRESS = "10.0.0.5";

    private final ClientIpResolver disabled = new ClientIpResolver("X-Forwarded-For", 0);
    private final ClientIpResolver oneHop = new ClientIpResolver("X-Forwarded-For", 1);
    private final ClientIpResolver twoHops = new ClientIpResolver("X-Forwarded-For", 2);

    @Test
    void zeroTrustedHopsKeepsTheSocketAddress() {
        MockHttpServletRequest request = request("198.51.100.77");
        assertEquals(PEER_ADDRESS, disabled.resolve(request));
    }

    @Test
    void forgedLeftEntriesAreIgnoredWithOneHop() {
        MockHttpServletRequest request = request("198.51.100.66, 198.51.100.77");
        assertEquals("198.51.100.77", oneHop.resolve(request));
    }

    @Test
    void takesTheSecondAddressFromTheRightWithTwoHops() {
        MockHttpServletRequest request = request("198.51.100.66, 198.51.100.77, 10.0.0.9");
        assertEquals("198.51.100.77", twoHops.resolve(request));
    }

    @Test
    void invalidValueFallsBackToTheSocketAddress() {
        assertEquals(PEER_ADDRESS, oneHop.resolve(request("not-an-ip")));
        assertEquals(PEER_ADDRESS, oneHop.resolve(request("999.999.999.999")));
    }

    @Test
    void hopsGreaterThanListLengthFallsBackToTheSocketAddress() {
        assertEquals(PEER_ADDRESS, twoHops.resolve(request("198.51.100.77")));
    }

    @Test
    void missingHeaderFallsBackToTheSocketAddress() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(PEER_ADDRESS);
        assertEquals(PEER_ADDRESS, oneHop.resolve(request));
    }

    @Test
    void configuredHeaderNameIsUsed() {
        ClientIpResolver custom = new ClientIpResolver("X-Real-IP", 1);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(PEER_ADDRESS);
        request.addHeader("X-Real-IP", "203.0.113.42");
        assertEquals("203.0.113.42", custom.resolve(request));
    }

    private static MockHttpServletRequest request(String forwardedFor) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(PEER_ADDRESS);
        request.addHeader("X-Forwarded-For", forwardedFor);
        return request;
    }
}

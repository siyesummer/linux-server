package com.siyesummer.linuxserver.util;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientIpResolverTest {

    @Test
    void shouldIgnoreForwardedHeaderFromPublicClient() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("203.0.113.10");
        request.addHeader("X-Forwarded-For", "198.51.100.20");

        assertEquals("203.0.113.10", ClientIpResolver.resolve(request));
    }

    @Test
    void shouldUseFirstForwardedAddressFromTrustedProxy() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        request.addHeader("X-Forwarded-For", "198.51.100.20, 127.0.0.1");

        assertEquals("198.51.100.20", ClientIpResolver.resolve(request));
    }

    @Test
    void shouldNormalizeIpv4MappedAddress() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("::ffff:203.0.113.10");

        assertEquals("203.0.113.10", ClientIpResolver.resolve(request));
    }
}

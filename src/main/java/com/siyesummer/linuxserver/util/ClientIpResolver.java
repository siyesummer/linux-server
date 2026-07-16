package com.siyesummer.linuxserver.util;

import jakarta.servlet.http.HttpServletRequest;

import java.net.InetAddress;
import java.net.UnknownHostException;

public final class ClientIpResolver {

    private static final int MAX_IP_LENGTH = 45;

    private ClientIpResolver() {
    }

    public static String resolve(HttpServletRequest request) {
        String remoteAddress = normalize(request.getRemoteAddr());
        if (!isTrustedProxy(remoteAddress)) {
            return remoteAddress;
        }

        String forwardedAddress = normalize(request.getHeader("X-Forwarded-For"));
        if (forwardedAddress != null) {
            return forwardedAddress;
        }

        String realAddress = normalize(request.getHeader("X-Real-IP"));
        return realAddress != null ? realAddress : remoteAddress;
    }

    private static boolean isTrustedProxy(String address) {
        if (address == null) {
            return false;
        }
        try {
            InetAddress inetAddress = InetAddress.getByName(address);
            return inetAddress.isAnyLocalAddress()
                    || inetAddress.isLoopbackAddress()
                    || inetAddress.isLinkLocalAddress()
                    || inetAddress.isSiteLocalAddress()
                    || address.toLowerCase().startsWith("fc")
                    || address.toLowerCase().startsWith("fd");
        } catch (UnknownHostException ignored) {
            return false;
        }
    }

    private static String normalize(String rawAddress) {
        if (rawAddress == null) {
            return null;
        }

        String address = rawAddress.split(",", 2)[0].trim();
        if (address.isEmpty() || "unknown".equalsIgnoreCase(address)) {
            return null;
        }
        if (address.startsWith("[") && address.endsWith("]")) {
            address = address.substring(1, address.length() - 1);
        }
        if (address.regionMatches(true, 0, "::ffff:", 0, 7)) {
            address = address.substring(7);
        }

        int zoneIndex = address.indexOf('%');
        if (zoneIndex >= 0) {
            address = address.substring(0, zoneIndex);
        }
        if (address.length() > MAX_IP_LENGTH || (!address.contains(".") && !address.contains(":"))) {
            return null;
        }

        try {
            return InetAddress.getByName(address).getHostAddress();
        } catch (UnknownHostException ignored) {
            return null;
        }
    }
}

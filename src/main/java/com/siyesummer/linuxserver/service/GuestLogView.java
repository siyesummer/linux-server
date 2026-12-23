package com.siyesummer.linuxserver.service;

import java.util.regex.Pattern;

/** Remove source fields and address literals before filtering or paging public results. */
final class GuestLogView {
    private static final Pattern CLIENT_IP = Pattern.compile(
            "\"clientIp\"\\s*:\\s*\"(?:[^\"\\\\]++|\\\\.)*+\"\\s*,?");
    private static final Pattern IPV4 = Pattern.compile("(?<![0-9])(?:[0-9]{1,3}\\.){3}[0-9]{1,3}(?![0-9])");
    // IPv6 has at least three colons or a compressed double colon. Exclude clock times.
    private static final Pattern IPV6 = Pattern.compile(
            "(?i)(?<![a-f0-9:])(?=[a-f0-9:]{0,43}::|(?:[a-f0-9]{0,4}:){3})[a-f0-9:]{2,45}(?:%[a-z0-9_.-]+)?");

    private GuestLogView() {
    }

    static String hideAddresses(String line) {
        if (line.contains("\"clientIp\"")) {
            line = CLIENT_IP.matcher(line).replaceAll("").replace(",}", "}");
        }
        if (line.indexOf('.') >= 0) line = IPV4.matcher(line).replaceAll("[IP]");
        if (line.indexOf(':') >= 0) line = IPV6.matcher(line).replaceAll("[IP]");
        return line;
    }
}

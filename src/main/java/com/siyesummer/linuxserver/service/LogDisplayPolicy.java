package com.siyesummer.linuxserver.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Match only the structured file formats used by music-api and easy-chat. */
final class LogDisplayPolicy {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> NUMERIC = Set.of("id", "uid", "limit", "offset", "type", "s", "br");
    private static final Set<String> SEARCH = Set.of("/", "/search", "/cloudsearch", "/search/suggest", "/search/multimatch");
    private static final String TIMESTAMP = "\\[\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d{3}\\] ";
    private static final Pattern MUSIC = Pattern.compile("^" + TIMESTAMP
            + "\\[(INFO|WARN|ERROR)\\] \\[music-api\\] \\[(\\w+)\\] ");
    private static final Pattern HTTP = Pattern.compile("([A-Z]+) ([^? ]+)(\\?[^ ]*)? (\\d{3}) \\d+ms( .*)?");
    private static final Pattern SOCKET = Pattern.compile("^" + TIMESTAMP
            + "\\[(INFO|WARN|ERROR)\\] \\[socket\\] \\[(\\w+)\\] ");
    private static final Pattern NORMAL_CLOSE = Pattern.compile(
            "socket disconnected \\{(?:\"socketId\":\"[^\"]*\",)?\"reason\":\"(?:transport close|client namespace disconnect)\"}");
    // Keep these 404s on disk for operators, but omit them from the viewer.
    private static final Set<String> CONFIG_PROBES = Set.of(
            "/.env", "/.env.local", "/.env.production", "/.git/config", "/docker-compose.yml", "/application.yml",
            "/appsettings.json", "/config.json", "/config.js", "/env.js", "/env-config.js", "/runtime-config.js",
            "/firebase-config.json", "/openapi.json", "/swagger.json", "/.well-known/openid-configuration",
            "/.vite/manifest.json", "/manifest.json", "/asset-manifest.json", "/web.config", "/wp-config.php.backup");
    private static final Set<String> ROUTINE_SOCKET_EVENTS = Set.of("linkStart", "clientMsg");
    private static final Set<String> OPTIONAL = Set.of("/robots.txt", "/favicon.ico", "/sitemap.xml");
    private static final Set<String> MAPS = Set.of("/audio_match_demo/afp.js.map", "/audio_match_demo/rec.js.map");
    private static final Set<String> DEMOS = Set.of("/qrlogin.html", "/qrlogin-nocookie.html",
            "/audio_match_demo/", "/audio_match_demo/index.html", "/audio_match_demo/afp.js",
            "/audio_match_demo/afp.wasm", "/audio_match_demo/rec.js");

    private LogDisplayPolicy() {
    }

    static String visibleLine(String service, String line) {
        return switch (service) {
            case "music-api" -> music(line);
            case "socket" -> socket(line);
            default -> line;
        };
    }

    private static String music(String line) {
        Matcher prefix = MUSIC.matcher(line);
        if (!prefix.find()) return line;
        boolean info = "INFO".equals(prefix.group(1));
        String scope = prefix.group(2);
        if (info && "bootstrap".equals(scope)) return null;

        String message = line.substring(prefix.end());
        if ("legacy".equals(scope) && message.startsWith("[ERR] ")) {
            // Old errors included decoded query values and upstream response bodies.
            return prefix.group() + "[ERR] upstream request failed";
        }
        if (!"http".equals(scope)) return line;
        Matcher http = HTTP.matcher(message);
        if (!http.matches()) {
            int query = message.indexOf('?');
            return query < 0 ? line : prefix.group() + message.substring(0, query) + "?[redacted]";
        }
        String method = http.group(1);
        String path = http.group(2);
        int status = Integer.parseInt(http.group(4));
        if (info && "GET".equals(method) && "/".equals(path) && status == 200
                && http.group(3) == null && http.group(5) == null) {
            // Old probes have no query or metadata. Keep marked public visits.
            return null;
        }
        if (info && routineRequest(method, path, status)) return null;
        if (http.group(3) == null) return line;
        String params = legacyParams(path, http.group(3));
        return prefix.group() + message.substring(0, http.start(3)) + (params.isEmpty() ? "?[redacted]" : "?[params]")
                + message.substring(http.end(3)) + params;
    }

    // Old Express logs sometimes retained only "/" and a raw query.
    // Never infer the original endpoint, and never replay the entire query.
    private static String legacyParams(String path, String query) {
        if (query.length() > 8192) return "";
        var params = JSON.createObjectNode();
        for (String pair : query.substring(1).split("&", 65)) {
            int separator = pair.indexOf('=');
            if (separator <= 0) continue;
            try {
                String name = URLDecoder.decode(pair.substring(0, separator), StandardCharsets.UTF_8);
                String value = URLDecoder.decode(pair.substring(separator + 1), StandardCharsets.UTF_8);
                if (NUMERIC.contains(name) && value.matches("[0-9]{1,20}")) {
                    params.put(name, value);
                } else if ("ids".equals(name) && value.matches("[0-9]{1,20}(,[0-9]{1,20}){0,19}")) {
                    params.put(name, value);
                } else if ("level".equals(name) && value.matches("[a-zA-Z0-9_]{1,20}")) {
                    params.put(name, value);
                } else if ("keywords".equals(name) && SEARCH.contains(path)) {
                    String words = value.substring(0, Math.min(100, value.length()))
                            .replaceAll("[\\p{Cc}\\p{Cf}\\u2028\\u2029]", " ").trim();
                    if (!words.isEmpty()) params.put(name, words);
                }
            } catch (IllegalArgumentException ignored) {
                // Skip malformed percent encoding without exposing the raw text.
            }
        }
        return params.isEmpty() ? "" : " " + JSON.createObjectNode().set("params", params);
    }

    private static boolean routineRequest(String method, String path, int status) {
        boolean success = status >= 200 && status < 300;
        if ("OPTIONS".equals(method)) return success;
        if (!"GET".equals(method) && !"HEAD".equals(method)) return false;
        if (status == 404) {
            return OPTIONAL.contains(path) || MAPS.contains(path) || CONFIG_PROBES.contains(path);
        }
        return (success || status == 304) && (OPTIONAL.contains(path) || DEMOS.contains(path));
    }

    private static String socket(String line) {
        Matcher prefix = SOCKET.matcher(line);
        if (!prefix.find()) return line;
        String scope = prefix.group(2);
        if ("INFO".equals(prefix.group(1)) && "connect".equals(scope)) {
            String summary = prefix.group() + "socket.io client connected";
            int start = line.indexOf('{', prefix.end());
            if (start < 0) return summary;
            try {
                var raw = JSON.readTree(line.substring(start));
                var fields = JSON.createObjectNode();
                // Legacy clientIp came from the first forwarded value and is unverified.
                for (String key : List.of("clientIp", "site", "client", "transport")) {
                    if (raw.path(key).isTextual()) fields.put(key, raw.get(key).textValue());
                }
                fields.put("via", raw.path("via").asText("legacy"));
                return summary + " " + fields;
            } catch (JsonProcessingException ignored) {
                return summary;
            }
        }
        if ("INFO".equals(prefix.group(1)) && ROUTINE_SOCKET_EVENTS.contains(scope)) return null;
        if ("WARN".equals(prefix.group(1)) && "disconnect".equals(scope)
                && NORMAL_CLOSE.matcher(line.substring(prefix.end())).matches()) return null;
        return line;
    }
}

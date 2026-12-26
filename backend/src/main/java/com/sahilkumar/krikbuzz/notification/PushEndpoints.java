package com.sahilkumar.krikbuzz.notification;

import java.net.URI;
import java.util.List;
import java.util.Locale;

/**
 * The server POSTs to whatever endpoint a browser registers, so only the real push services are accepted. Without this
 * check a fan could aim requests at internal hosts.
 */
final class PushEndpoints {

    private static final List<String> HOSTS = List.of("fcm.googleapis.com", "updates.push.services.mozilla.com",
            "web.push.apple.com");
    private static final List<String> SUFFIXES = List.of(".push.services.mozilla.com", ".push.apple.com", ".notify.windows.com");

    private PushEndpoints() {
    }

    static boolean isAllowed(String endpoint) {
        try {
            URI uri = URI.create(endpoint);
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
            return "https".equals(uri.getScheme()) && uri.getUserInfo() == null && (uri.getPort() == -1 || uri.getPort() == 443)
                    && (HOSTS.contains(host) || SUFFIXES.stream().anyMatch(host::endsWith));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}

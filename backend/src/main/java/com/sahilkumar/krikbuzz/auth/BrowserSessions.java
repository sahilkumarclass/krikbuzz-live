package com.sahilkumar.krikbuzz.auth;

import com.sahilkumar.krikbuzz.auth.dto.AuthResponse;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.time.Instant;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

/** The browser and API clients use the same JWT decoder, expiration and revocation checks. */
@Component
public class BrowserSessions implements BearerTokenResolver {
    public static final String HEADER = "X-Krikbuzz-Session";
    private static final String COOKIE = "krikbuzz_session";
    private final DefaultBearerTokenResolver bearer = new DefaultBearerTokenResolver();

    @Override
    public String resolve(HttpServletRequest request) {
        // Only explicit browser API calls can authenticate with a cookie. Cross-site forms
        // cannot set this header and CORS does not allow credentialed cross-origin requests.
        if ("use".equals(request.getHeader(HEADER))) {
            Cookie cookie = WebUtils.getCookie(request, COOKIE);
            if (cookie != null) return cookie.getValue();
        }
        return bearer.resolve(request);
    }

    public AuthResponse start(AuthResponse session, HttpServletRequest request, HttpServletResponse response) {
        if (!"start".equals(request.getHeader(HEADER))) return session;
        writeCookie(request, response, session.token(), session.expiresAt());
        return new AuthResponse(null, session.user(), session.expiresAt());
    }

    public void writeCookie(HttpServletRequest request, HttpServletResponse response, String token, Instant expiresAt) {
        long seconds = Math.max(0, Duration.between(Instant.now(), expiresAt).toSeconds());
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        boolean secure = request.isSecure() || (origin != null && origin.startsWith("https://"));
        ResponseCookie cookie = ResponseCookie.from(COOKIE, token)
                .path("/api").httpOnly(true).secure(secure).sameSite("Strict").maxAge(seconds).build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}

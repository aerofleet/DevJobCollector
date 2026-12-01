package kr.itsdev.devjobcollector.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.web.filter.OncePerRequestFilter;

/** Cookie authentication requires an explicit trusted origin and a non-simple request header. */
public class MemberCookieCsrfFilter extends OncePerRequestFilter {
    private static final Set<String> SAFE = Set.of("GET", "HEAD", "OPTIONS", "TRACE");
    private static final Set<String> LOCAL_ORIGINS = Set.of(
            "http://localhost:5173", "http://localhost:4173", "http://127.0.0.1:5173",
            "http://127.0.0.1:4173", "http://127.0.0.1:4174");
    private final boolean allowLocalOrigins;
    private final boolean legacyTransition;

    public MemberCookieCsrfFilter(boolean allowLocalOrigins, boolean legacyTransition) {
        this.allowLocalOrigins = allowLocalOrigins;
        this.legacyTransition = legacyTransition;
    }

    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                               FilterChain chain) throws ServletException, IOException {
        if (!SAFE.contains(request.getMethod()) && request.getRequestURI().startsWith("/api/")
                && (hasMemberCookie(request) || request.getRequestURI().equals("/api/v1/auth/login")
                || request.getRequestURI().equals("/api/v1/auth/signup/personal/verify-email")
                || request.getRequestURI().equals("/api/v1/auth/logout"))) {
            boolean legacyLogin = legacyTransition && (request.getRequestURI().equals("/api/v1/auth/login")
                    || request.getRequestURI().equals("/api/v1/auth/signup/personal/verify-email"));
            if (!trustedOrigin(request)
                    || (!"1".equals(request.getHeader("X-DJC-Request")) && !legacyLogin)) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
        }
        chain.doFilter(request, response);
    }

    private boolean trustedOrigin(HttpServletRequest request) {
        String origin = request.getHeader("Origin");
        if ("https://djc.itsdev.kr".equals(origin)) return true;
        if (origin == null) return false;
        return allowLocalOrigins && LOCAL_ORIGINS.contains(origin);
    }

    private boolean hasMemberCookie(HttpServletRequest request) {
        if (request.getCookies() == null) return false;
        for (var cookie : request.getCookies()) if (MemberCookie.NAME.equals(cookie.getName())) return true;
        return false;
    }
}

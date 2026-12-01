package kr.itsdev.devjobcollector.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class MemberCookie {
    public static final String NAME = "DJC_MEMBER_SESSION";
    private final AuthTokenProperties properties;
    private final boolean allowLocalOrigins;

    public MemberCookie(AuthTokenProperties properties,
            @org.springframework.beans.factory.annotation.Value("${auth.member-cookie.allow-local-origins:false}") boolean allowLocalOrigins) {
        this.properties = properties;
        this.allowLocalOrigins = allowLocalOrigins;
    }

    public void set(HttpServletRequest request, HttpServletResponse response, String token) {
        write(request, response, token, Duration.ofMinutes(properties.getExpiresMinutes()));
    }

    public void clear(HttpServletRequest request, HttpServletResponse response) {
        write(request, response, "", Duration.ZERO);
    }

    private void write(HttpServletRequest request, HttpServletResponse response, String token, Duration age) {
        String host = request.getServerName();
        boolean local = "localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host) || "::1".equals(host);
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(NAME, token)
                .httpOnly(true).secure(request.isSecure() || !allowLocalOrigins || !local).sameSite("Lax")
                .path("/").maxAge(age).build().toString());
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
    }
}

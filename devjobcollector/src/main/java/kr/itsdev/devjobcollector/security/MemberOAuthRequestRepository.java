package kr.itsdev.devjobcollector.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;

/** Binds the client's response format to the one-time OAuth state. */
public final class MemberOAuthRequestRepository implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {
    static final String COOKIE_FLOW = MemberOAuthRequestRepository.class.getName() + ".cookieFlow";
    private final AuthorizationRequestRepository<OAuth2AuthorizationRequest> delegate;

    public MemberOAuthRequestRepository(AuthorizationRequestRepository<OAuth2AuthorizationRequest> delegate) {
        this.delegate = delegate;
    }

    @Override public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        return delegate.loadAuthorizationRequest(request);
    }

    @Override public void saveAuthorizationRequest(OAuth2AuthorizationRequest authorization,
            HttpServletRequest request, HttpServletResponse response) {
        if (authorization == null) { delegate.saveAuthorizationRequest(null, request, response); return; }
        var marked = OAuth2AuthorizationRequest.from(authorization)
                .attributes(attributes -> attributes.put(COOKIE_FLOW, "1".equals(request.getParameter("cookie_session"))))
                .build();
        delegate.saveAuthorizationRequest(marked, request, response);
    }

    @Override public OAuth2AuthorizationRequest removeAuthorizationRequest(HttpServletRequest request,
            HttpServletResponse response) {
        var authorization = delegate.removeAuthorizationRequest(request, response);
        if (authorization != null) request.setAttribute(COOKIE_FLOW, authorization.getAttribute(COOKIE_FLOW));
        return authorization;
    }
}

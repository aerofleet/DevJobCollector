package kr.itsdev.devjobcollector.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import java.time.Duration;
import java.util.Map;
import kr.itsdev.auth.common.config.AuthCommonProperties;
import kr.itsdev.auth.common.model.AuthenticatedUser;
import kr.itsdev.auth.common.oauth.AuthCommonAttributeKeys;
import kr.itsdev.auth.common.oauth.SessionOAuth2StateRegistry;
import kr.itsdev.auth.common.spi.TokenIssueService;
import kr.itsdev.devjobcollector.controller.AuthController;
import kr.itsdev.devjobcollector.dto.auth.LoginRequest;
import kr.itsdev.devjobcollector.dto.auth.LoginResponse;
import kr.itsdev.devjobcollector.security.service.AccountLinkService;
import kr.itsdev.devjobcollector.security.service.LocalCredentialAuthService;
import kr.itsdev.devjobcollector.security.signup.PersonalSignupService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.user.OAuth2User;

class MemberTransitionTest {
    @Test void transitionStillRejectsUntrustedOrigins() throws Exception {
        var filter = new MemberCookieCsrfFilter(false, true);
        var request = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        request.addHeader("Origin", "https://evil.example");
        var response = new MockHttpServletResponse();
        var chain = new org.springframework.mock.web.MockFilterChain();
        filter.doFilter(request, response, chain);
        assertThat(response.getStatus()).isEqualTo(403);
        var allowed = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        allowed.addHeader("Origin", "https://djc.itsdev.kr");
        var allowedResponse = new MockHttpServletResponse();
        var allowedChain = new org.springframework.mock.web.MockFilterChain();
        filter.doFilter(allowed, allowedResponse, allowedChain);
        assertThat(allowedChain.getRequest()).isNotNull();
    }

    @Test void passwordLoginReturnsLegacyTokenOnlyDuringExplicitTransition() {
        var auth = mock(LocalCredentialAuthService.class);
        var tokens = mock(TokenIssueService.class);
        var user = new AuthenticatedUser(42L, "user@example.com", "User", "USER");
        when(auth.authenticate("user@example.com", "pw")).thenReturn(user);
        when(tokens.issueAccessToken(user)).thenReturn("secret-token");
        var cookie = new MemberCookie(new AuthTokenProperties(), false);
        var controller = new AuthController(auth, tokens, mock(PersonalSignupService.class), mock(AccountLinkService.class), cookie, true);
        var request = new MockHttpServletRequest(); request.setSecure(true);
        var response = new MockHttpServletResponse();
        var legacy = controller.login(new LoginRequest("user@example.com", "pw"), request, response);
        assertThat(((LoginResponse) legacy.getBody()).accessToken()).isEqualTo("secret-token");
        assertThat(response.getHeader("Set-Cookie")).isNull();
        request.addHeader("X-DJC-Request", "1");
        var modernResponse = new MockHttpServletResponse();
        var modern = controller.login(new LoginRequest("user@example.com", "pw"), request, modernResponse);
        assertThat(modern.getStatusCode().value()).isEqualTo(204);
        assertThat(modern.getBody()).isNull();
        assertThat(modernResponse.getHeader("Set-Cookie")).contains("HttpOnly", "Secure");
    }

    @Test void concurrentOauthStatesKeepTheirOwnResponseMode() throws Exception {
        var delegate = new SessionOAuth2StateRegistry(Duration.ofMinutes(5), 8);
        var repo = new MemberOAuthRequestRepository(delegate);
        var session = new org.springframework.mock.web.MockHttpSession();
        var modernStart = new MockHttpServletRequest(); modernStart.setSession(session);
        modernStart.addParameter("cookie_session", "1");
        var legacyStart = new MockHttpServletRequest(); legacyStart.setSession(session);
        var response = new MockHttpServletResponse();
        repo.saveAuthorizationRequest(authorization("new-state"), modernStart, response);
        repo.saveAuthorizationRequest(authorization("old-state"), legacyStart, response);
        var modernCallback = callback(session, "new-state");
        var legacyCallback = callback(session, "old-state");
        assertThat(repo.removeAuthorizationRequest(legacyCallback, response)).isNotNull();
        assertThat(repo.removeAuthorizationRequest(modernCallback, response)).isNotNull();
        assertThat(modernCallback.getAttribute(MemberOAuthRequestRepository.COOKIE_FLOW)).isEqualTo(true);
        assertThat(legacyCallback.getAttribute(MemberOAuthRequestRepository.COOKIE_FLOW)).isEqualTo(false);
        assertThat(repo.removeAuthorizationRequest(modernCallback, response)).isNull();
    }

    @Test void oauthReturnsLegacyOnlyWhenTransitionEnabledAndStateIsLegacy() throws Exception {
        var properties = new AuthCommonProperties();
        var tokens = mock(TokenIssueService.class);
        when(tokens.issueAccessToken(any())).thenReturn("secret-token");
        var principal = mock(OAuth2User.class);
        when(principal.getAttributes()).thenReturn(Map.of(AuthCommonAttributeKeys.APP_USER_ID, 42L,
                AuthCommonAttributeKeys.APP_USER_EMAIL, "u@example.com", AuthCommonAttributeKeys.APP_USER_NAME, "U",
                AuthCommonAttributeKeys.APP_USER_ROLE, "USER"));
        var authentication = mock(Authentication.class); when(authentication.getPrincipal()).thenReturn(principal);
        var cookie = new MemberCookie(new AuthTokenProperties(), false);
        var handler = new MemberSocialLoginConfiguration().socialLoginSuccessHandler(properties, tokens, cookie, true);
        var legacyRequest = new MockHttpServletRequest(); legacyRequest.setSecure(true);
        var legacy = new MockHttpServletResponse(); handler.onAuthenticationSuccess(legacyRequest, legacy, authentication);
        assertThat(legacy.getRedirectedUrl()).contains("secret-token");
        var modernRequest = new MockHttpServletRequest(); modernRequest.setSecure(true);
        modernRequest.setAttribute(MemberOAuthRequestRepository.COOKIE_FLOW, true);
        var modern = new MockHttpServletResponse(); handler.onAuthenticationSuccess(modernRequest, modern, authentication);
        assertThat(modern.getRedirectedUrl()).doesNotContain("secret-token").contains("success=1");
        assertThat(modern.getHeader("Set-Cookie")).contains("HttpOnly", "Secure");
    }

    private OAuth2AuthorizationRequest authorization(String state) {
        return OAuth2AuthorizationRequest.authorizationCode().authorizationUri("https://example.com/auth")
                .clientId("client").redirectUri("https://example.com/callback").state(state).build();
    }
    private MockHttpServletRequest callback(org.springframework.mock.web.MockHttpSession session, String state) {
        var request = new MockHttpServletRequest(); request.setSession(session); request.addParameter("state", state); return request;
    }
}

package kr.itsdev.devjobcollector.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import java.util.Map;
import kr.itsdev.auth.common.config.AuthCommonProperties;
import kr.itsdev.auth.common.oauth.AuthCommonAttributeKeys;
import kr.itsdev.auth.common.spi.TokenIssueService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.user.OAuth2User;

class MemberSocialLoginConfigurationTest {
    @Test void cookieIsSecureByDefaultEvenWhenForwardedRequestIsNotSecure() {
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        new MemberCookie(new AuthTokenProperties(), false).set(request, response, "token");
        assertThat(response.getHeader("Set-Cookie")).contains("Secure", "HttpOnly");
    }

    @Test void setsHttpOnlyCookieWithoutTokenInRedirect() throws Exception {
        var properties = new AuthCommonProperties();
        var tokenService = mock(TokenIssueService.class);
        when(tokenService.issueAccessToken(any())).thenReturn("sensitive-token");
        var handler = new MemberSocialLoginConfiguration().socialLoginSuccessHandler(properties,
                tokenService, new MemberCookie(new AuthTokenProperties(), false), false);
        var user = mock(OAuth2User.class);
        when(user.getAttributes()).thenReturn(Map.of(AuthCommonAttributeKeys.APP_USER_ID, 42L,
                AuthCommonAttributeKeys.APP_USER_EMAIL, "user@example.com",
                AuthCommonAttributeKeys.APP_USER_NAME, "User", AuthCommonAttributeKeys.APP_USER_ROLE, "USER"));
        var authentication = mock(Authentication.class);
        when(authentication.getPrincipal()).thenReturn(user);
        var request = new MockHttpServletRequest(); request.setSecure(true);
        var response = new MockHttpServletResponse();
        handler.onAuthenticationSuccess(request, response, authentication);
        assertThat(response.getRedirectedUrl()).contains("success=1").doesNotContain("sensitive-token");
        assertThat(response.getHeader("Set-Cookie")).contains("HttpOnly", "Secure", "SameSite=Lax");
    }
}

package kr.itsdev.devjobcollector.security;

import kr.itsdev.auth.common.config.AuthCommonProperties;
import kr.itsdev.auth.common.model.AuthenticatedUser;
import kr.itsdev.auth.common.oauth.AuthCommonAttributeKeys;
import kr.itsdev.auth.common.spi.TokenIssueService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

@Configuration
public class MemberSocialLoginConfiguration {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(MemberSocialLoginConfiguration.class);
    @Bean("socialLoginSuccessHandler")
    AuthenticationSuccessHandler socialLoginSuccessHandler(AuthCommonProperties properties,
            TokenIssueService tokenService, MemberCookie cookie,
            @org.springframework.beans.factory.annotation.Value("${auth.member-cookie.legacy-transition:false}") boolean legacyTransition) {
        return (request, response, authentication) -> {
            try {
                var attributes = ((OAuth2User) authentication.getPrincipal()).getAttributes();
                Object id = attributes.get(AuthCommonAttributeKeys.APP_USER_ID);
                var user = new AuthenticatedUser(Long.valueOf(id.toString()),
                        (String) attributes.get(AuthCommonAttributeKeys.APP_USER_EMAIL),
                        (String) attributes.get(AuthCommonAttributeKeys.APP_USER_NAME),
                        (String) attributes.get(AuthCommonAttributeKeys.APP_USER_ROLE));
                String token = tokenService.issueAccessToken(user);
                String uri = properties.getFrontendSuccessUri();
                if (legacyTransition && !Boolean.TRUE.equals(request.getAttribute(MemberOAuthRequestRepository.COOKIE_FLOW))) {
                    log.warn("LEGACY_MEMBER_AUTH_USED method=oauth");
                    response.setHeader("Cache-Control", "no-store");
                    response.sendRedirect(uri + (uri.contains("?") ? "&" : "?")
                            + properties.getTokenQueryParam() + "="
                            + java.net.URLEncoder.encode(token, java.nio.charset.StandardCharsets.UTF_8));
                    return;
                }
                cookie.set(request, response, token);
                response.sendRedirect(uri + (uri.contains("?") ? "&" : "?") + "success=1");
            } catch (RuntimeException exception) {
                String uri = properties.getFrontendFailureUri();
                response.sendRedirect(uri + (uri.contains("?") ? "&" : "?") + "error=OAUTH_LOGIN_FAILED");
            }
        };
    }
}

package kr.itsdev.devjobcollector.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.auth0.jwt.interfaces.Claim;
import com.auth0.jwt.interfaces.DecodedJWT;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.Date;
import kr.itsdev.auth.common.spi.TokenIssueService;
import kr.itsdev.devjobcollector.admin.auth.AdminAuthenticationService;
import kr.itsdev.devjobcollector.admin.auth.AdminSecurityConfiguration;
import kr.itsdev.devjobcollector.admin.auth.AdminTokenCodec;
import kr.itsdev.devjobcollector.config.PerfLogProperties;
import kr.itsdev.devjobcollector.dto.auth.AccountLinkStartResponse;
import kr.itsdev.devjobcollector.dto.auth.PersonalSignupResponse;
import kr.itsdev.devjobcollector.security.JwtAuthenticationFilter;
import kr.itsdev.devjobcollector.security.JwtTokenVerifier;
import kr.itsdev.devjobcollector.security.SecurityConfig;
import kr.itsdev.devjobcollector.security.MemberCookie;
import kr.itsdev.devjobcollector.security.service.AccountLinkService;
import kr.itsdev.devjobcollector.security.service.LocalCredentialAuthService;
import kr.itsdev.devjobcollector.security.signup.PersonalSignupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AuthController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class,
        AdminSecurityConfiguration.class, AdminTokenCodec.class, MemberCookie.class})
class AuthControllerSecurityTest {
    @Autowired MockMvc mockMvc;

    @MockitoBean LocalCredentialAuthService localCredentialAuthService;
    @MockitoBean TokenIssueService tokenIssueService;
    @MockitoBean PersonalSignupService personalSignupService;
    @MockitoBean AccountLinkService accountLinkService;
    @MockitoBean JwtTokenVerifier jwtTokenVerifier;
    @MockitoBean PerfLogProperties perfLogProperties;
    @MockitoBean AdminAuthenticationService adminAuthenticationService;

    @Test
    void publicSignupIsNotBlockedByAdminOriginPolicy() throws Exception {
        when(personalSignupService.signup(any(), any())).thenReturn(
                new PersonalSignupResponse("recruiter@example.com", "PENDING_EMAIL", 10, null));

        mockMvc.perform(post("/api/v1/auth/signup/personal")
                        .header("Origin", "https://djc.itsdev.kr")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"recruiter@example.com","name":"Recruiter",
                                 "password":"Password123!","termsAccepted":true,
                                 "privacyAccepted":true}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("recruiter@example.com"));

        verify(personalSignupService).signup(any(), any());
    }

    @BeforeEach
    void validToken() {
        DecodedJWT jwt = org.mockito.Mockito.mock(DecodedJWT.class);
        Claim roleClaim = org.mockito.Mockito.mock(Claim.class);
        when(jwtTokenVerifier.verify("valid-token")).thenReturn(jwt);
        when(jwt.getSubject()).thenReturn("42");
        when(jwt.getClaim("role")).thenReturn(roleClaim);
        when(roleClaim.asString()).thenReturn("USER");
        when(jwt.getIssuedAt()).thenReturn(Date.from(Instant.now()));
    }

    @Test
    void rejectsAccountLinkStartWithoutExistingAccountAuthentication() throws Exception {
        mockMvc.perform(post("/api/v1/auth/account-links/google/start"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(accountLinkService);
    }

    @Test
    void startsAccountLinkForAuthenticatedExistingAccount() throws Exception {
        when(accountLinkService.start(eq("42"), eq("google"), any(Instant.class), any(HttpServletRequest.class)))
                .thenReturn(new AccountLinkStartResponse("/oauth2/authorization/google", 300));

        mockMvc.perform(post("/api/v1/auth/account-links/google/start")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authorizationPath").value("/oauth2/authorization/google"))
                .andExpect(jsonPath("$.expiresInSeconds").value(300));

        verify(accountLinkService).start(eq("42"), eq("google"), any(Instant.class), any(HttpServletRequest.class));
    }

    @Test
    void loginSetsHttpOnlyCookieAndRejectsCrossOrigin() throws Exception {
        var user = new kr.itsdev.auth.common.model.AuthenticatedUser(42L, "u@example.com", "User", "USER");
        when(localCredentialAuthService.authenticate("u@example.com", "pw")).thenReturn(user);
        when(tokenIssueService.issueAccessToken(user)).thenReturn("valid-token");
        String body = "{\"identifier\":\"u@example.com\",\"password\":\"pw\"}";
        mockMvc.perform(post("/api/v1/auth/login").secure(true).header("Origin", "https://evil.example")
                .header("X-DJC-Request", "1").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/auth/login").secure(true).header("Origin", "https://djc.itsdev.kr")
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/auth/login").secure(true).header("Origin", "https://djc.itsdev.kr")
                .header("X-DJC-Request", "1").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNoContent())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Set-Cookie", org.hamcrest.Matchers.allOf(
                                org.hamcrest.Matchers.containsString("HttpOnly"),
                                org.hamcrest.Matchers.containsString("Secure"),
                                org.hamcrest.Matchers.containsString("SameSite=Lax"))));
    }

    @Test
    void cookieWritesRequireTrustedOriginAndHeader() throws Exception {
        var cookie = new jakarta.servlet.http.Cookie("DJC_MEMBER_SESSION", "valid-token");
        mockMvc.perform(post("/api/v1/auth/account-links/google/start").cookie(cookie)
                .header("Origin", "https://evil.example").header("X-DJC-Request", "1"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/auth/account-links/google/start").cookie(cookie)
                .header("Origin", "https://djc.itsdev.kr"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/auth/account-links/google/start").cookie(cookie)
                .with(request -> { request.setServerName("api.example.com"); return request; })
                .header("Origin", "http://localhost:5173").header("X-DJC-Request", "1"))
                .andExpect(status().isForbidden());
        when(accountLinkService.start(eq("42"), eq("google"), any(Instant.class), any(HttpServletRequest.class)))
                .thenReturn(new AccountLinkStartResponse("/oauth2/authorization/google", 300));
        mockMvc.perform(post("/api/v1/auth/account-links/google/start").cookie(cookie)
                .header("Origin", "https://djc.itsdev.kr").header("X-DJC-Request", "1"))
                .andExpect(status().isOk());
    }

    @Test
    void sessionRequiresAuthenticationAndLogoutExpiresCookie() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/auth/session"))
                .andExpect(status().isUnauthorized());
        var cookie = new jakarta.servlet.http.Cookie("DJC_MEMBER_SESSION", "valid-token");
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/auth/session").cookie(cookie))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/auth/logout").secure(true).cookie(cookie)
                .header("Origin", "https://djc.itsdev.kr").header("X-DJC-Request", "1"))
                .andExpect(status().isNoContent())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Set-Cookie", org.hamcrest.Matchers.containsString("Max-Age=0")));
    }

    @Test
    void invalidCookieDoesNotBlockPublicSignupButCannotAuthenticateSession() throws Exception {
        when(jwtTokenVerifier.verify("invalid-cookie"))
                .thenThrow(new com.auth0.jwt.exceptions.JWTVerificationException("invalid"));
        var cookie = new jakarta.servlet.http.Cookie("DJC_MEMBER_SESSION", "invalid-cookie");
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/auth/session").cookie(cookie))
                .andExpect(status().isUnauthorized());
        when(personalSignupService.signup(any(), any())).thenReturn(
                new PersonalSignupResponse("recruiter@example.com", "PENDING_EMAIL", 10, null));
        mockMvc.perform(post("/api/v1/auth/signup/personal").cookie(cookie)
                .header("Origin", "https://djc.itsdev.kr").header("X-DJC-Request", "1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"recruiter@example.com\",\"name\":\"Recruiter\",\"password\":\"Password123!\",\"termsAccepted\":true,\"privacyAccepted\":true}"))
                .andExpect(status().isCreated());
    }
}

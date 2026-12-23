package com.aboff.core.security;

import com.aboff.core.model.entity.ActiveToken;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.enums.Role;
import com.aboff.core.repository.ActiveTokenRepository;
import com.aboff.core.repository.UserRepository;
import com.aboff.core.service.AuthenticationService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;

import java.net.http.HttpResponse;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests signing in and out against the running server, with real cookies and sessions.
 * Google is replaced by {@link FakeOpenIdProvider}. Has its own database, because requests to a
 * running server are not rolled back.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(locations = "classpath:application-test.properties",
        properties = "spring.datasource.url=jdbc:h2:mem:signin;DB_CLOSE_DELAY=-1;MODE=PostgreSQL")
@ActiveProfiles("dev")
class SignInIntegrationTest {

    private static final String TOKEN = "AUTH_TOKEN";
    private static final String SESSION = "JSESSIONID";
    private static final String CALLBACK = "http://localhost:4200/auth/callback";

    private static FakeOpenIdProvider google;

    @LocalServerPort
    private int port;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ActiveTokenRepository activeTokenRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private AuthenticationService authenticationService;

    private TestBrowser browser;
    private String email;

    /** The ways to sign in. */
    enum SignIn { DEV_LOGIN, GOOGLE }

    @DynamicPropertySource
    static void useFakeGoogle(DynamicPropertyRegistry registry) throws Exception {
        google = new FakeOpenIdProvider();
        String provider = "spring.security.oauth2.client.provider.google.";
        registry.add(provider + "authorization-uri", () -> google.url("/authorize"));
        registry.add(provider + "token-uri", () -> google.url("/token"));
        registry.add(provider + "jwk-set-uri", () -> google.url("/keys"));
        registry.add(provider + "user-info-uri", () -> google.url("/userinfo"));
    }

    @AfterAll
    static void stopFakeGoogle() {
        google.stop();
    }

    @BeforeEach
    void openBrowser() {
        browser = new TestBrowser(port);
        email = UUID.randomUUID() + "@example.com";
    }

    // ==================== THE LOGIN IS IN THE TOKEN ONLY ====================

    @ParameterizedTest
    @EnumSource
    void requestWithoutToken_Returns401(SignIn signIn) {
        signIn(signIn);

        assertTokenIsRequired();
    }

    @Test
    void requestWithoutToken_RightAfterGoogleSignIn_Returns401() {
        signInWithGoogle();
        browser.setCookie(TOKEN, null);

        assertThat(browser.cookie(SESSION)).isNotNull();
        assertThat(browser.get("/api/dh/campaigns/mine").statusCode()).isEqualTo(401);
    }

    @ParameterizedTest
    @EnumSource
    void logout_NeedsNewSignIn(SignIn signIn) {
        signIn(signIn);
        String session = browser.cookie(SESSION);

        assertThat(browser.post("/api/auth/logout", "").statusCode()).isEqualTo(204);

        assertThat(browser.cookie(TOKEN)).isNull();
        assertThat(browser.cookie(SESSION)).isNull();
        browser.setCookie(SESSION, session);
        assertThat(me().statusCode()).isEqualTo(401);
    }

    @ParameterizedTest
    @EnumSource
    void signedOutEverywhere_NeedsNewSignIn(SignIn signIn) {
        User user = signIn(signIn);

        authenticationService.invalidateAllUserTokens(user.getId());

        assertThat(me().statusCode()).isEqualTo(401);
        assertTokenIsRequired();
    }

    @ParameterizedTest
    @EnumSource
    void revokedToken_NeedsNewSignIn(SignIn signIn) {
        signIn(signIn);
        ActiveToken token = activeToken();
        token.revoke();
        activeTokenRepository.save(token);

        assertThat(me().statusCode()).isEqualTo(401);
        assertTokenIsRequired();
    }

    @ParameterizedTest
    @EnumSource
    void expiredToken_NeedsNewSignIn(SignIn signIn) {
        signIn(signIn);
        ActiveToken token = activeToken();
        token.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        activeTokenRepository.save(token);

        assertThat(me().statusCode()).isEqualTo(401);
        assertTokenIsRequired();
    }

    @ParameterizedTest
    @EnumSource
    void deletedUser_NeedsNewSignIn(SignIn signIn) {
        User user = signIn(signIn);
        user.softDelete();
        userRepository.save(user);

        assertThat(me().statusCode()).isEqualTo(401);
        assertTokenIsRequired();
    }

    @ParameterizedTest
    @EnumSource
    void bannedUser_NeedsNewSignIn(SignIn signIn) {
        User user = signIn(signIn);
        user.ban("test");
        userRepository.save(user);

        assertThat(me().statusCode()).isEqualTo(401);
        assertTokenIsRequired();
    }

    @ParameterizedTest
    @EnumSource
    void changedRole_CountsFromNextRequest(SignIn signIn) {
        User user = signIn(signIn);
        user.setRole(Role.ADMIN);
        userRepository.save(user);
        assertThat(browser.get("/api/admin/users").statusCode()).isEqualTo(200);

        user.setRole(Role.USER);
        userRepository.save(user);

        assertThat(browser.get("/api/admin/users").statusCode()).isEqualTo(403);
        assertTokenIsRequired();
    }

    @Test
    void signInAsSomebodyElse_SameBrowser_AnswersAsTheNewUser() {
        signInWithGoogle();
        me();
        String secondEmail = UUID.randomUUID() + "@example.com";

        browser.post("/api/auth/dev-login", "{\"email\":\"%s\"}".formatted(secondEmail));

        assertThat(me().body()).contains(secondEmail).doesNotContain(email);
    }

    // ==================== THE SESSION IS ONLY FOR THE GOOGLE REDIRECT ====================

    @Test
    void requestWithToken_StartsNoSession() {
        signIn(SignIn.DEV_LOGIN);

        assertThat(browser.cookie(SESSION)).isNull();
    }

    @Test
    void refusedRequest_StartsNoSession() {
        assertThat(me().statusCode()).isEqualTo(401);

        assertThat(browser.cookie(SESSION)).isNull();
    }

    @Test
    void logout_DuringGoogleRedirect_EndsTheSession() {
        String callback = google.consent(startGoogleSignIn(), email);
        String session = browser.cookie(SESSION);
        browser.post("/api/auth/logout", "");
        browser.setCookie(SESSION, session);

        assertSignInFailed(browser.get(callback));
    }

    // ==================== GOOGLE SIGN-IN ====================

    @Test
    void google_NewUser_ChoosesUsername_AndSignsInAgainAfterSigningOut() {
        HttpResponse<String> firstSignIn = signInWithGoogle();
        assertThat(location(firstSignIn)).isEqualTo(CALLBACK + "?needsUsername=true");
        assertThat(me().body()).contains(email).contains("\"usernameChosen\":false");

        String username = "gm-" + email.substring(0, 8);
        HttpResponse<String> chosen = browser.post("/api/auth/choose-username",
                "{\"username\":\"%s\"}".formatted(username));

        assertThat(chosen.statusCode()).isEqualTo(200);
        assertThat(me().body()).contains(username).contains("\"usernameChosen\":true");

        browser.post("/api/auth/logout", "");
        assertThat(location(signInWithGoogle())).isEqualTo(CALLBACK + "?needsUsername=false");
        assertThat(me().body()).contains(username);
    }

    @Test
    void google_WrongState_IsRefused() {
        google.consent(startGoogleSignIn(), email);

        assertSignInFailed(browser.get("/login/oauth2/code/google?code=test-code&state=wrong"));
    }

    @Test
    void google_ReturnInAnotherBrowser_IsRefused() {
        String callback = google.consent(startGoogleSignIn(), email);
        browser = new TestBrowser(port);

        assertSignInFailed(browser.get(callback));
    }

    @Test
    void google_ConsentDenied_IsRefused() {
        String callback = google.consent(startGoogleSignIn(), email);

        assertSignInFailed(browser.get(callback.replace("code=test-code", "error=access_denied")));
    }

    @Test
    void google_BannedUser_IsRefused() {
        User user = signIn(SignIn.GOOGLE);
        user.ban("test");
        userRepository.save(user);
        browser = new TestBrowser(port);

        assertThat(location(signInWithGoogle())).isEqualTo(CALLBACK + "?error=banned");

        assertThat(browser.cookie(TOKEN)).isNull();
        assertThat(me().statusCode()).isEqualTo(401);
    }

    // ==================== HELPERS ====================

    /** Signs in and loads the profile, so that the server has seen a request with the token. */
    private User signIn(SignIn signIn) {
        if (signIn == SignIn.GOOGLE) {
            signInWithGoogle();
        } else {
            browser.post("/api/auth/dev-login", "{\"email\":\"%s\"}".formatted(email));
        }
        assertThat(me().statusCode()).isEqualTo(200);
        return userRepository.findById(jwtTokenProvider.getUserIdFromToken(browser.cookie(TOKEN))).orElseThrow();
    }

    private HttpResponse<String> signInWithGoogle() {
        return browser.get(google.consent(startGoogleSignIn(), email));
    }

    private String startGoogleSignIn() {
        String authorizationUrl = location(browser.get("/oauth2/authorization/google"));
        assertThat(authorizationUrl).startsWith(google.url("/authorize"));
        return authorizationUrl;
    }

    private HttpResponse<String> me() {
        return browser.get("/api/auth/me");
    }

    private ActiveToken activeToken() {
        return activeTokenRepository.findByTokenHash(jwtTokenProvider.hashToken(browser.cookie(TOKEN))).orElseThrow();
    }

    private void assertTokenIsRequired() {
        browser.setCookie(TOKEN, null);
        assertThat(me().statusCode()).isEqualTo(401);
    }

    private void assertSignInFailed(HttpResponse<String> response) {
        assertThat(location(response)).isEqualTo(CALLBACK + "?error=auth_failed");
        assertThat(browser.cookie(TOKEN)).isNull();
        assertThat(me().statusCode()).isEqualTo(401);
    }

    private static String location(HttpResponse<String> response) {
        return response.headers().firstValue("Location").orElseThrow();
    }
}

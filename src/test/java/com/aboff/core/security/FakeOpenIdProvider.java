package com.aboff.core.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.function.Supplier;

/**
 * A small OpenID provider on localhost that stands in for Google in tests.
 * Serves the token, signing key and user info endpoints, so the application runs its whole sign-in flow.
 */
class FakeOpenIdProvider {

    private static final String ISSUER = "https://accounts.google.com";

    private final HttpServer server;
    private final RSAKey signingKey;
    private String subject;
    private String email;
    private String nonce;

    /**
     * Starts the provider on a free port.
     *
     * @throws IOException   if the port cannot be opened
     * @throws JOSEException if the signing key cannot be generated
     */
    FakeOpenIdProvider() throws IOException, JOSEException {
        signingKey = new RSAKeyGenerator(2048).keyID("test-key").generate();
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        serveJson("/token", () -> """
                {"access_token":"access","token_type":"Bearer","expires_in":3600,"id_token":"%s"}"""
                .formatted(signedIdToken()));
        serveJson("/keys", () -> new JWKSet(signingKey.toPublicJWK()).toString());
        serveJson("/userinfo", () -> "{\"sub\":\"%s\",\"email\":\"%s\"}".formatted(subject, email));
        server.start();
    }

    /**
     * Builds the address of one of the provider's endpoints.
     *
     * @param path the endpoint path
     * @return the full address
     */
    String url(String path) {
        return "http://localhost:" + server.getAddress().getPort() + path;
    }

    /**
     * Acts as the consent screen: the person agrees, and is sent back to the application.
     *
     * @param authorizationUrl the address the application redirected the browser to
     * @param email            the email address of the account that signs in, also used as its subject
     * @return the path and query the browser returns to
     */
    String consent(String authorizationUrl, String email) {
        var request = UriComponentsBuilder.fromUriString(authorizationUrl).build().getQueryParams();
        this.subject = email;
        this.email = email;
        this.nonce = URLDecoder.decode(request.getFirst("nonce"), StandardCharsets.UTF_8);
        return "/login/oauth2/code/google?code=test-code&state=" + request.getFirst("state");
    }

    /** Stops the provider. */
    void stop() {
        server.stop(0);
    }

    private String signedIdToken() {
        Instant now = Instant.now();
        SignedJWT idToken = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(signingKey.getKeyID()).build(),
                new JWTClaimsSet.Builder()
                        .issuer(ISSUER)
                        .audience("test-client-id")
                        .subject(subject)
                        .claim("email", email)
                        .claim("nonce", nonce)
                        .issueTime(Date.from(now))
                        .expirationTime(Date.from(now.plusSeconds(300)))
                        .build());
        try {
            idToken.sign(new RSASSASigner(signingKey));
        } catch (JOSEException ex) {
            throw new IllegalStateException(ex);
        }
        return idToken.serialize();
    }

    private void serveJson(String path, Supplier<String> json) {
        server.createContext(path, exchange -> {
            byte[] body = json.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
    }
}

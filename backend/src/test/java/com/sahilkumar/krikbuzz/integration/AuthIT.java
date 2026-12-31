package com.sahilkumar.krikbuzz.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.sahilkumar.krikbuzz.auth.AuthExceptions.EmailDeliveryException;
import com.sahilkumar.krikbuzz.auth.service.VerificationMailer;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

class AuthIT extends IntegrationTest {

    @Autowired PasswordEncoder encoder;
    @Autowired StringRedisTemplate redis;
    @MockitoBean VerificationMailer mailer;
    private final Map<String, String> mailbox = new ConcurrentHashMap<>();

    @BeforeEach
    void captureMail() {
        Mockito.doAnswer(invocation -> {
            mailbox.put(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(mailer).send(Mockito.anyString(), Mockito.anyString(), Mockito.anyInt());
    }

    private ResponseEntity<JsonNode> verifyEmail(JsonNode pending, String code) {
        return call(HttpMethod.POST, "/api/auth/verify-email", null, Map.of(
                "email", pending.path("email").asText(), "verificationId", pending.path("verificationId").asText(),
                "code", code));
    }

    private static Map<String, String> signup(String email) {
        return Map.of("email", email, "password", "SecurePassword123!", "name", "Racer");
    }

    private JsonNode requestCode(String email) {
        var response = call(HttpMethod.POST, "/api/auth/signup", null, signup(email));
        assertThat(response.getStatusCode().value()).isEqualTo(202);
        JsonNode challenge = response.getBody();
        assertThat(challenge.has("verificationId")).isTrue();
        assertThat(challenge.has("token")).isFalse();
        assertThat(challenge.has("code")).isFalse();
        assertThat(challenge.has("password")).isFalse();
        return challenge;
    }

    @Test
    void browserSessionSurvivesNewTabsAndIsRevokedOnLogout() {
        String email = "tabs@test.local";
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Krikbuzz-Session", "use");
        var guest = http.postForEntity("/api/auth/session", new HttpEntity<>(headers), JsonNode.class);
        assertThat(guest.getStatusCode().value()).isEqualTo(204);

        var pending = requestCode(email);
        headers.set("X-Krikbuzz-Session", "start");
        var verify = Map.of("email", email, "verificationId", pending.get("verificationId").asText(),
                "code", mailbox.get(email));
        var signedIn = http.postForEntity("/api/auth/verify-email", new HttpEntity<>(verify, headers), JsonNode.class);
        assertThat(signedIn.getStatusCode().value()).isEqualTo(200);
        assertThat(signedIn.getBody().has("token")).isFalse();
        String setCookie = signedIn.getHeaders().getFirst(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).startsWith("krikbuzz_session=").contains("Path=/api", "HttpOnly", "SameSite=Strict", "Max-Age=");

        HttpHeaders tab = new HttpHeaders();
        tab.set(HttpHeaders.COOKIE, setCookie.split(";", 2)[0]);
        assertThat(http.postForEntity("/api/auth/logout", new HttpEntity<>(tab), JsonNode.class)
                .getStatusCode().value()).isEqualTo(401);
        tab.set("X-Krikbuzz-Session", "use");
        var restored = http.postForEntity("/api/auth/session", new HttpEntity<>(tab), JsonNode.class);
        assertThat(restored.getStatusCode().value()).isEqualTo(200);
        assertThat(restored.getHeaders().containsKey(HttpHeaders.SET_COOKIE)).isFalse();
        assertThat(restored.getBody()).isEqualTo(signedIn.getBody());
        assertThat(restored.getBody().at("/user/email").asText()).isEqualTo(email);
        assertThat(restored.getBody().hasNonNull("expiresAt")).isTrue();

        var logout = http.postForEntity("/api/auth/logout", new HttpEntity<>(tab), JsonNode.class);
        assertThat(logout.getStatusCode().value()).isEqualTo(204);
        assertThat(logout.getHeaders().getFirst(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");
        assertThat(http.postForEntity("/api/auth/session", new HttpEntity<>(tab), JsonNode.class)
                .getStatusCode().value()).isEqualTo(401);

        var login = http.postForEntity("/api/auth/login", new HttpEntity<>(signup(email), headers), JsonNode.class);
        assertThat(login.getStatusCode().value()).isEqualTo(200);
        assertThat(login.getBody().has("token")).isFalse();
        assertThat(login.getHeaders().getFirst(HttpHeaders.SET_COOKIE)).startsWith("krikbuzz_session=");
    }

    @Test
    void previousTabsCanUpgradeTheirBearerTokenWithoutIssuingANewJwt() {
        var fan = fan();
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Krikbuzz-Session", "use");
        headers.setBearerAuth(fan.token());
        var result = http.postForEntity("/api/auth/session", new HttpEntity<>(headers), JsonNode.class);
        assertThat(result.getStatusCode().value()).isEqualTo(200);
        assertThat(result.getBody().has("token")).isFalse();
        assertThat(result.getBody().at("/user/id").asText()).isEqualTo(fan.id().toString());
        assertThat(result.getHeaders().getFirst(HttpHeaders.SET_COOKIE)).startsWith("krikbuzz_session=" + fan.token() + ";");
    }

    @Test
    void verificationIsRequiredAndOnlyOneConcurrentRequestCanCreateTheAccount() throws Exception {
        var pending = requestCode("Race@Test.Local");
        String email = "race@test.local";
        String code = mailbox.get(email);
        assertThat(code).matches("[0-9]{6}");
        assertThat(count("select count(*) from users where email=?", email)).isZero();
        assertThat(call(HttpMethod.POST, "/api/auth/login", null, signup(email)).getStatusCode().value()).isEqualTo(401);
        List<Integer> statuses = race(8, () -> verifyEmail(pending, code).getStatusCode().value());
        assertThat(statuses).containsOnly(200, 400).containsOnlyOnce(200);
        String hash = jdbc.sql("select password_hash from users where email=? and email_verified_at is not null")
                .param(email).query(String.class).single();
        assertThat(hash).startsWith("$2").doesNotContain("SecurePassword");
        assertThat(verifyEmail(pending, code).getStatusCode().value()).isEqualTo(400);
        assertThat(call(HttpMethod.POST, "/api/auth/signup", null, signup(email)).getStatusCode().value()).isEqualTo(409);
        assertThat(call(HttpMethod.POST, "/api/auth/login", null, signup(email)).getBody().has("token")).isTrue();
    }

    @Test
    void validatesPasswordsAndEmailBeforeSending() {
        for (String password : List.of("123456789012345", "short", "X".repeat(18), "password123456789",
                "ok@test.local-extra-phrase", "界".repeat(25) + "abc")) {
            var body = Map.of("email", "ok@test.local", "password", password, "name", "Fan");
            assertThat(call(HttpMethod.POST, "/api/auth/signup", null, body).getStatusCode().value()).isEqualTo(400);
        }
        for (String email : List.of("missing", "tester@bad", "a@@domain.com", "a@-bad.com")) {
            assertThat(call(HttpMethod.POST, "/api/auth/signup", null, signup(email)).getStatusCode().value()).isEqualTo(400);
        }
        Mockito.verifyNoInteractions(mailer);
    }

    @Test
    void wrongCodesExhaustAttemptsAndResendRotatesChallenge() {
        String email = "resend@test.local";
        var first = requestCode(email);
        String code = mailbox.get(email);
        String wrong = code.equals("111111") ? "000000" : "111111";
        for (int i = 0; i < 5; i++) assertThat(verifyEmail(first, wrong).getStatusCode().value()).isEqualTo(400);
        assertThat(verifyEmail(first, code).getStatusCode().value()).isEqualTo(400);
        var limited = call(HttpMethod.POST, "/api/auth/resend-verification", null, first);
        assertThat(limited.getStatusCode().value()).isEqualTo(429);
        assertThat(limited.getHeaders().getFirst("Retry-After")).isNotNull();
        redis.delete(redis.keys("auth:email:*:cooldown"));
        JsonNode second = call(HttpMethod.POST, "/api/auth/resend-verification", null, first).getBody();
        assertThat(second.get("verificationId")).isNotEqualTo(first.get("verificationId"));
        assertThat(verifyEmail(first, code).getStatusCode().value()).isEqualTo(400);
        var session = verifyEmail(second, mailbox.get(email)).getBody();
        assertThat(session.has("token")).isTrue();
        assertThat(session.at("/user/emailVerified").asBoolean()).isTrue();
    }

    @Test
    void expiredOrMismatchedChallengesCannotActivateAnAccount() {
        String email = "expires@test.local";
        var pending = requestCode(email);
        String code = mailbox.get(email);
        var wrong = Map.of("email", "other@test.local", "verificationId", pending.get("verificationId"), "code", code);
        assertThat(call(HttpMethod.POST, "/api/auth/verify-email", null, wrong).getStatusCode().value()).isEqualTo(400);
        String key = redis.keys("auth:email:*").stream().filter(k -> k.matches("auth:email:[a-f0-9]{64}"))
                .filter(k -> pending.get("verificationId").asText().equals(redis.opsForHash().get(k, "id")))
                .findFirst().orElseThrow();
        assertThat(redis.getExpire(key)).isBetween(1L, 600L);
        assertThat(redis.opsForHash().get(key, "digest")).isNotEqualTo(code);
        assertThat(redis.opsForHash().get(key, "pending").toString()).doesNotContain("SecurePassword123!");
        redis.delete(key);
        assertThat(verifyEmail(pending, code).getStatusCode().value()).isEqualTo(400);
        assertThat(count("select count(*) from users where email=?", email)).isZero();
    }

    @Test
    void existingFansVerifyOnceAfterCorrectPassword() {
        String email = "legacy@test.local";
        jdbc.sql("insert into users(id, name, email, password_hash, role) values (?, 'Legacy', ?, ?, 'FAN')")
                .params(UUID.randomUUID(), email, encoder.encode("old-pass")).update();
        assertThat(call(HttpMethod.POST, "/api/auth/login", null, signup(email)).getStatusCode().value()).isEqualTo(401);
        assertThat(mailbox).isEmpty();
        var body = Map.of("email", email, "password", "old-pass");
        var challenge = call(HttpMethod.POST, "/api/auth/login", null, body);
        assertThat(challenge.getStatusCode().value()).isEqualTo(202);
        assertThat(verifyEmail(challenge.getBody(), mailbox.get(email)).getBody().has("token")).isTrue();
        assertThat(call(HttpMethod.POST, "/api/auth/login", null, body).getBody().has("token")).isTrue();
    }

    @Test
    void mailFailureDoesNotCreateAnAccount() {
        Mockito.doThrow(new EmailDeliveryException()).when(mailer).send(Mockito.anyString(), Mockito.anyString(), Mockito.anyInt());
        String email = "delivery@test.local";
        var res = call(HttpMethod.POST, "/api/auth/signup", null, signup(email));
        assertThat(res.getStatusCode().value()).isEqualTo(503);
        assertThat(res.getBody().path("code").asText()).isEqualTo("EMAIL_UNAVAILABLE");
        assertThat(count("select count(*) from users where email=?", email)).isZero();
    }

    @Test
    void onlyAdministratorsMaySimulate() {
        String admin = call(HttpMethod.POST, "/api/auth/login", null,
                Map.of("email", "admin@test.local", "password", "integration-admin")).getBody().path("token").asText();
        assertThat(call(HttpMethod.POST, "/api/matches/demo/simulate", null, null).getStatusCode().value()).isEqualTo(401);
        assertThat(call(HttpMethod.POST, "/api/matches/demo/simulate", fan().token(), null).getStatusCode().value()).isEqualTo(403);
        assertThat(call(HttpMethod.POST, "/api/matches/demo/simulate", admin, null).getBody().path("type").asText()).isEqualTo("ball");
    }

    @Test
    void repeatedLoginAttemptsAreThrottled() {
        Map<String, String> body = Map.of("email", "nobody@test.local", "password", "wrong-password");
        for (int i = 0; i < 10; i++) {
            assertThat(call(HttpMethod.POST, "/api/auth/login", null, body).getStatusCode().value()).isEqualTo(401);
        }
        var blocked = call(HttpMethod.POST, "/api/auth/login", null, body);
        assertThat(blocked.getStatusCode().value()).isEqualTo(429);
        assertThat(blocked.getHeaders().getFirst("Retry-After")).isNotNull();
    }
}

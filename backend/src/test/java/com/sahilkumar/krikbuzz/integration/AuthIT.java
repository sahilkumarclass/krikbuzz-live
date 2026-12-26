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

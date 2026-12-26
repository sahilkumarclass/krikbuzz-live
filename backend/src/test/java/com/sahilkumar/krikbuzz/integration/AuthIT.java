package com.sahilkumar.krikbuzz.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

class AuthIT extends IntegrationTest {

    @Test
    void racingSignupsCreateOneAccountWithAHashedPassword() throws Exception {
        List<Integer> statuses = race(8, () -> call(HttpMethod.POST, "/api/auth/signup", null,
                Map.of("email", "Race@Test.Local", "password", "SecurePassword123!", "name", "Racer")).getStatusCode().value());
        assertThat(statuses).containsOnly(201, 409).containsOnlyOnce(201);
        String hash = jdbc.sql("select password_hash from users where email = 'race@test.local'").query(String.class).single();
        assertThat(hash).startsWith("$2").doesNotContain("SecurePassword");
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

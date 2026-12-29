package ru.x5.practice.fleet;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** Пример теста. Нужна запущенная база: DATABASE_URL, как в README. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class HealthTest {

    @Autowired
    private TestRestTemplate client;

    @Test
    void healthAnswersAndSeesTheDatabase() {
        ResponseEntity<Map> response = client.getForEntity("/health", Map.class);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        // only "status": the contract adds "records" here, and the test must not break on it
        assertEquals("ok", response.getBody().get("status"));
    }
}

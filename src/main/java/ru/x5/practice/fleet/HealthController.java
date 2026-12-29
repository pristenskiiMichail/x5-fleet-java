package ru.x5.practice.fleet;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {
    private final Db db;

    public HealthController(Db db) {
        this.db = db;
    }

    @GetMapping("/health")
    public Health health() {
        return new Health("ok", db.counts());
    }

    public record Health(String status, Map<String, Long> records) {}
}

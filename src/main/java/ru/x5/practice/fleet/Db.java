package ru.x5.practice.fleet;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class Db {
    private final JdbcTemplate jdbc;

    public Db(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<String, Long> counts() {
        Map<String, Long> result = new LinkedHashMap<>();
        jdbc.query("""
                SELECT 'vehicles', count(*) FROM vehicles
                UNION ALL SELECT 'drivers', count(*) FROM drivers
                UNION ALL SELECT 'fuel_norms', count(*) FROM fuel_norms
                UNION ALL SELECT 'waybills', count(*) FROM waybills
                UNION ALL SELECT 'fuel_records', count(*) FROM fuel_records
                UNION ALL SELECT 'maintenance', count(*) FROM maintenance
                """, row -> { result.put(row.getString(1), row.getLong(2)); });
        return result;
    }
}

package ru.x5.practice.fleet.imports;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class ImportRepository {
    private final JdbcTemplate jdbc;

    ImportRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // Два одновременных импорта одного набора проверяют уникальность по очереди.
    // Названия таблиц и полей задаются только перечислением Dataset.
    void lockForImport(Dataset dataset) {
        jdbc.execute("LOCK TABLE " + dataset.table + " IN SHARE ROW EXCLUSIVE MODE");
    }

    Set<String> vehicleIds() {
        return values("SELECT vehicle_id FROM vehicles");
    }

    Set<String> driverIds() {
        return values("SELECT driver_id FROM drivers");
    }

    Set<String> plates() {
        return values("SELECT plate FROM vehicles");
    }

    Set<String> licenses() {
        return values("SELECT license_number FROM drivers");
    }

    private Set<String> values(String sql) {
        return new HashSet<>(jdbc.queryForList(sql, String.class));
    }

    int insert(Dataset dataset, List<Object[]> rows) {
        int accepted = 0;
        for (int count : jdbc.batchUpdate(dataset.insertSql, rows)) {
            if (count > 0) {
                accepted++;
            }
        }
        return accepted;
    }
}

package ru.x5.practice.fleet.reports;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class ReportTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired ReportService reports;
    @Autowired ReportCsv csv;

    @Test
    void csvQuotesNamesAndPreservesEmptyHeaders() {
        var driver = Map.of("driver_id", "D-001", "full_name", "Иванов, \"Иван\"",
                "trips", 3, "mileage_km", 100, "violations", 0);
        String header = "driver_id,full_name,trips,mileage_km,violations\r\n";
        assertEquals(header, csv.write("drivers", List.of()));
        assertEquals(header + "D-001,\"Иванов, \"\"Иван\"\"\",3,100,0\r\n",
                csv.write("drivers", List.of(driver)));
    }

    @Test
    void utilizationClipsAtMonthBoundariesAndCountsBusyDaysOnce() {
        insertVehicle();
        jdbc.update("""
                INSERT INTO drivers VALUES ('test-driver', 'Тест', 'test-license', 'B',
                    '2030-01-01', '2020-01-01', 'active')
                """);
        jdbc.update("""
                INSERT INTO waybills VALUES ('test-trip', 'test-vehicle', 'test-driver',
                    '2024-01-31 22:00', '2024-02-03 00:00', 0, 100, null)
                """);
        jdbc.update("""
                INSERT INTO maintenance VALUES ('test-repair', 'test-vehicle', 'repair',
                    '2024-02-02 12:00', '2024-02-03 10:00', 100, 0, null)
                """);
        var row = vehicle(reports.utilization(YearMonth.of(2024, 2)));
        assertEquals(29, row.get("days_in_month"));
        assertEquals(2L, row.get("days_on_line"));
        assertEquals(2L, row.get("days_in_maintenance"));
        assertEquals(26L, row.get("days_idle"));
        assertEquals(new BigDecimal("0.069"), row.get("utilization"));
    }

    @Test
    void maintenanceUsesLatestCompletedScheduledServiceAsOfDate() {
        insertVehicle();
        jdbc.update("""
                INSERT INTO maintenance VALUES
                ('test-scheduled', 'test-vehicle', 'scheduled', '2024-02-02 08:00', '2024-02-02 16:00', 900, 0, null),
                ('test-open', 'test-vehicle', 'scheduled', '2024-02-03 08:00', null, 901, 0, null)
                """);
        var before = vehicle(reports.maintenanceDue(LocalDate.of(2024, 2, 1)));
        assertEquals("due_soon", before.get("status"));
        assertNull(before.get("last_service_at"));
        var after = vehicle(reports.maintenanceDue(LocalDate.of(2024, 2, 3)));
        assertEquals("ok", after.get("status"));
        assertEquals(900, after.get("service_odometer_km"));
        assertEquals(1000, after.get("km_remaining"));
    }

    private void insertVehicle() {
        jdbc.update("""
                INSERT INTO vehicles VALUES ('test-vehicle', 'test-plate', 'Тест', 'Тест', 'car', 2020,
                    'petrol', 10, 900, 0, 1000, 'B', 'active')
                """);
    }

    private Map<String, Object> vehicle(List<Map<String, Object>> rows) {
        return rows.stream().filter(row -> "test-vehicle".equals(row.get("vehicle_id")))
                .findFirst().orElseThrow();
    }
}

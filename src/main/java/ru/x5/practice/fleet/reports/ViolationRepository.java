package ru.x5.practice.fleet.reports;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class ViolationRepository {
    record Trip(String id, String vehicleId, String driverId, LocalDateTime departure,
                LocalDateTime returned, int startKm, int endKm, String requiredCategory,
                List<String> categories, LocalDate validUntil, boolean decommissioned,
                int initialServiceKm, int serviceInterval) {}

    record Maintenance(String id, String vehicleId, String type, LocalDateTime start,
                       LocalDateTime end, int odometer) {}

    record FuelMonth(String vehicleId, LocalDateTime month, long mileage, BigDecimal norm, BigDecimal actual) {}

    private final JdbcTemplate jdbc;

    ViolationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    List<Trip> trips() {
        return jdbc.query("""
                SELECT w.waybill_id, w.vehicle_id, w.driver_id, w.departure_at, w.return_at,
                       w.odometer_start, w.odometer_end, v.license_category, d.license_categories,
                       d.license_valid_until, v.status, v.service_interval_km,
                       coalesce(v.last_service_odometer_km, v.odometer_km) AS initial_service_km
                FROM waybills w
                JOIN vehicles v USING (vehicle_id)
                JOIN drivers d USING (driver_id)
                ORDER BY w.departure_at, w.waybill_id
                """, (rs, i) -> new Trip(rs.getString("waybill_id"), rs.getString("vehicle_id"),
                rs.getString("driver_id"), rs.getObject("departure_at", LocalDateTime.class),
                rs.getObject("return_at", LocalDateTime.class), rs.getInt("odometer_start"),
                rs.getInt("odometer_end"), rs.getString("license_category"),
                List.of(rs.getString("license_categories").split(";")),
                rs.getObject("license_valid_until", LocalDate.class),
                rs.getString("status").equals("decommissioned"), rs.getInt("initial_service_km"),
                rs.getInt("service_interval_km")));
    }

    Map<String, List<Maintenance>> maintenanceByVehicle() {
        var rows = jdbc.query("""
                SELECT maintenance_id, vehicle_id, type, started_at, finished_at, odometer_km
                FROM maintenance ORDER BY started_at, maintenance_id
                """, (rs, i) -> new Maintenance(rs.getString("maintenance_id"), rs.getString("vehicle_id"),
                rs.getString("type"), rs.getObject("started_at", LocalDateTime.class),
                rs.getObject("finished_at", LocalDateTime.class), rs.getInt("odometer_km")));
        return rows.stream().collect(Collectors.groupingBy(Maintenance::vehicleId));
    }

    List<FuelMonth> fuelMonths() {
        // Сначала суммируем отдельно, чтобы число заправок не умножало пробег.
        // FULL JOIN сохраняет месяцы без рейсов и месяцы без заправок.
        return jdbc.query("""
                WITH trips AS (
                    SELECT vehicle_id, date_trunc('month', departure_at) AS period,
                           sum(odometer_end - odometer_start) AS mileage
                    FROM waybills GROUP BY vehicle_id, period
                ), fills AS (
                    SELECT vehicle_id, date_trunc('month', filled_at) AS period, sum(liters) AS actual
                    FROM fuel_records GROUP BY vehicle_id, period
                )
                SELECT vehicle_id, period, coalesce(mileage, 0) AS mileage, coalesce(actual, 0) AS actual,
                       CASE WHEN mileage IS NULL THEN 0
                            ELSE mileage * v.base_consumption_l_100km * n.coefficient / 100 END AS norm
                FROM trips FULL JOIN fills USING (vehicle_id, period)
                JOIN vehicles v USING (vehicle_id)
                LEFT JOIN fuel_norms n ON n.fuel_type = v.fuel_type
                    AND n.season = CASE WHEN extract(month FROM period) BETWEEN 4 AND 10
                                        THEN 'summer' ELSE 'winter' END
                """, (rs, i) -> new FuelMonth(rs.getString("vehicle_id"),
                rs.getObject("period", LocalDateTime.class), rs.getLong("mileage"),
                rs.getBigDecimal("norm"), rs.getBigDecimal("actual")));
    }
}

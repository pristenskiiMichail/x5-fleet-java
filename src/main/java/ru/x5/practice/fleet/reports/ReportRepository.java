package ru.x5.practice.fleet.reports;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class ReportRepository {
    record Trip(String id, String vehicleId, String driverId, LocalDateTime departure,
                LocalDateTime returned, int startKm, int endKm, String requiredCategory,
                List<String> categories, LocalDate validUntil, boolean decommissioned,
                int initialServiceKm, int serviceInterval) {}

    record Maintenance(String id, String vehicleId, String type, LocalDateTime start,
                       LocalDateTime end, int odometer) {}

    private final JdbcTemplate jdbc;

    ReportRepository(JdbcTemplate jdbc) {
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

    List<Map<String, Object>> driverTrips(YearMonth period) {
        return jdbc.queryForList("""
                SELECT driver_id, d.full_name, count(*) AS trips,
                       sum(w.odometer_end - w.odometer_start) AS mileage_km
                FROM waybills w JOIN drivers d USING (driver_id)
                WHERE w.departure_at >= ? AND w.departure_at < ?
                GROUP BY driver_id, d.full_name
                ORDER BY driver_id
                """, period.atDay(1), period.plusMonths(1).atDay(1));
    }

    List<Map<String, Object>> maintenanceDue(LocalDate asOf) {
        LocalDate until = asOf.plusDays(1);
        return jdbc.queryForList("""
                WITH mileage AS (
                    SELECT vehicle_id, max(odometer_end) AS odometer
                    FROM waybills WHERE return_at < ? GROUP BY vehicle_id
                ), service AS (
                    SELECT DISTINCT ON (vehicle_id) vehicle_id, odometer_km, started_at
                    FROM maintenance
                    WHERE type = 'scheduled' AND finished_at < ?
                    ORDER BY vehicle_id, finished_at DESC, maintenance_id DESC
                ), readings AS (
                    SELECT vehicle_id, v.plate,
                           greatest(v.odometer_km, m.odometer, s.odometer_km) AS current_odometer_km,
                           coalesce(s.odometer_km, v.last_service_odometer_km, v.odometer_km) AS service_odometer_km,
                           to_char(s.started_at, 'YYYY-MM-DD"T"HH24:MI:SS') AS last_service_at,
                           v.service_interval_km
                    FROM vehicles v
                    LEFT JOIN mileage m USING (vehicle_id)
                    LEFT JOIN service s USING (vehicle_id)
                    WHERE v.status = 'active'
                ), distances AS (
                    SELECT *, current_odometer_km - service_odometer_km AS km_since_service,
                           service_interval_km - (current_odometer_km - service_odometer_km) AS km_remaining
                    FROM readings
                )
                SELECT *, CASE WHEN km_remaining < 0 THEN 'overdue'
                               WHEN km_remaining <= service_interval_km * 0.1 THEN 'due_soon'
                               ELSE 'ok' END AS status
                FROM distances ORDER BY km_remaining, vehicle_id
                """, until, until);
    }

    List<Map<String, Object>> utilization(YearMonth period) {
        // Ограничиваем каждый интервал месяцем и разворачиваем его в календарные дни.
        // Один день может попасть в обе категории, в общее число занятых дней — один раз.
        return jdbc.queryForList("""
                WITH bounds AS (
                    SELECT ?::timestamp AS lo, ?::timestamp AS hi, ?::int AS days_in_month
                ), events AS (
                    SELECT vehicle_id, departure_at AS started, return_at AS finished, true AS trip
                    FROM waybills, bounds WHERE departure_at < hi AND return_at > lo
                    UNION ALL
                    SELECT vehicle_id, started_at, coalesce(finished_at, hi), false
                    FROM maintenance, bounds
                    WHERE started_at < hi AND (finished_at IS NULL OR finished_at > lo)
                ), usage AS (
                    SELECT vehicle_id, count(DISTINCT day) FILTER (WHERE trip) AS on_line,
                           count(DISTINCT day) FILTER (WHERE NOT trip) AS in_service,
                           count(DISTINCT day) AS busy
                    FROM events CROSS JOIN bounds
                    CROSS JOIN LATERAL generate_series(
                        date_trunc('day', greatest(started, lo)),
                        least(finished, hi) - interval '1 microsecond', interval '1 day'
                    ) AS calendar(day)
                    GROUP BY vehicle_id
                )
                SELECT vehicle_id, v.plate, v.type, days_in_month, coalesce(on_line, 0) AS days_on_line,
                       coalesce(in_service, 0) AS days_in_maintenance,
                       days_in_month - coalesce(busy, 0) AS days_idle,
                       round(coalesce(on_line, 0)::numeric / days_in_month, 3) AS utilization
                FROM vehicles v CROSS JOIN bounds LEFT JOIN usage USING (vehicle_id)
                WHERE v.status = 'active' ORDER BY vehicle_id
                """, period.atDay(1), period.plusMonths(1).atDay(1), period.lengthOfMonth());
    }

    List<FuelMonth> fuelMonths() {
        return fuelMonths(null);
    }

    List<FuelMonth> fuelMonths(YearMonth month) {
        LocalDate periodStart = month == null ? null : month.atDay(1);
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
                SELECT vehicle_id, v.plate, v.fuel_type, period,
                       coalesce(mileage, 0) AS mileage, coalesce(actual, 0) AS actual,
                       CASE WHEN mileage IS NULL THEN 0
                            ELSE mileage * v.base_consumption_l_100km * n.coefficient / 100 END AS norm
                FROM trips FULL JOIN fills USING (vehicle_id, period)
                JOIN vehicles v USING (vehicle_id)
                LEFT JOIN fuel_norms n ON n.fuel_type = v.fuel_type
                    AND n.season = CASE WHEN extract(month FROM period) BETWEEN 4 AND 10
                                        THEN 'summer' ELSE 'winter' END
                WHERE (?::date IS NULL OR period = ?)
                ORDER BY period, vehicle_id
                """, (rs, i) -> new FuelMonth(rs.getString("vehicle_id"), rs.getString("plate"), rs.getString("fuel_type"),
                rs.getObject("period", LocalDateTime.class), rs.getLong("mileage"),
                rs.getBigDecimal("norm"), rs.getBigDecimal("actual")), periodStart, periodStart);
    }
}

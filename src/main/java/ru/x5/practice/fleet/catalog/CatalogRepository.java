package ru.x5.practice.fleet.catalog;

import java.sql.Timestamp;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import ru.x5.practice.fleet.api.ApiException;
import ru.x5.practice.fleet.api.DateRange;

@Repository
class CatalogRepository {
    enum Catalog {
        VEHICLES("vehicles", "vehicle_id", "status", "type", "fuel_type"),
        DRIVERS("drivers", "driver_id", "status"),
        WAYBILLS("waybills", "waybill_id", "vehicle_id", "driver_id");

        final String table;
        final String key;
        final List<String> filters;

        Catalog(String table, String key, String... filters) {
            this.table = table;
            this.key = key;
            this.filters = List.of(filters);
        }

        String select() {
            return this == WAYBILLS
                    ? "SELECT *, odometer_end - odometer_start AS mileage_km FROM waybills"
                    : "SELECT * FROM " + table;
        }
    }

    record Page(List<Map<String, Object>> items, long total, int limit, int offset) {}

    private final JdbcTemplate jdbc;

    CatalogRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // Оба запроса должны видеть одну версию данных даже во время импорта.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page page(Catalog catalog, Map<String, String> params, DateRange range, int limit, int offset) {
        StringJoiner where = new StringJoiner(" AND ", " WHERE ", "").setEmptyValue("");
        List<Object> args = new ArrayList<>();
        for (String column : catalog.filters) {
            if (params.containsKey(column)) {
                where.add(column + " = ?");
                args.add(params.get(column));
            }
        }
        if (range.from() != null) {
            where.add("departure_at >= ?");
            args.add(range.from());
        }
        if (range.to() != null) {
            where.add("departure_at < ?");
            args.add(range.to().plusDays(1));
        }
        long total = jdbc.queryForObject("SELECT count(*) FROM " + catalog.table + where, Long.class, args.toArray());
        String order = catalog == Catalog.WAYBILLS ? "departure_at, waybill_id" : catalog.key;
        args.add(limit);
        args.add(offset);
        var rows = jdbc.queryForList(catalog.select() + where + " ORDER BY " + order
                + " LIMIT ? OFFSET ?", args.toArray());
        rows.forEach(this::format);
        return new Page(rows, total, limit, offset);
    }

    Map<String, Object> card(Catalog catalog, String id) {
        var rows = jdbc.queryForList(catalog.select() + " WHERE " + catalog.key + " = ?", id);
        if (rows.isEmpty()) {
            throw new ApiException(404, "NOT_FOUND", "Запись не найдена");
        }
        var result = rows.getFirst();
        format(result);
        return result;
    }

    private void format(Map<String, Object> row) {
        row.replaceAll((field, value) -> switch (value) {
            case Timestamp time -> time.toLocalDateTime().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            case java.sql.Date date -> date.toLocalDate().toString();
            case String text when field.equals("license_categories") -> List.of(text.split(";"));
            case null, default -> value;
        });
    }
}

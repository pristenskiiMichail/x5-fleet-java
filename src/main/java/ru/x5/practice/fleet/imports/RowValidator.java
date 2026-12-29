package ru.x5.practice.fleet.imports;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Один экземпляр на файл. Справочники загружаются один раз до чтения строк. */
final class RowValidator {
    private static final Pattern INTEGER = Pattern.compile("[0-9]+");
    private static final Pattern DECIMAL = Pattern.compile("[0-9]+(?:[.][0-9]+)?");
    private static final Pattern PLATE = Pattern.compile("[АВЕКМНОРСТУХ][0-9]{3}[АВЕКМНОРСТУХ]{2}[0-9]{2,3}");
    private static final Pattern LICENSE = Pattern.compile("[0-9]{2} [0-9]{2} [0-9]{6}");
    private static final Pattern CATEGORIES = Pattern.compile("[BCD](;[BCD])*");
    private static final Pattern MOMENT = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}");
    private static final Map<String, Pattern> IDS = Map.of(
            "vehicle_id", Pattern.compile("V-[0-9]{3}"),
            "driver_id", Pattern.compile("D-[0-9]{3}"),
            "waybill_id", Pattern.compile("WB-[0-9]{6}"),
            "record_id", Pattern.compile("F-[0-9]{6}"),
            "maintenance_id", Pattern.compile("M-[0-9]{5}"));

    private final Dataset dataset;
    private final Set<String> vehicles;
    private final Set<String> drivers;
    private final Set<String> uniqueValues;

    RowValidator(Dataset dataset, Set<String> vehicles, Set<String> drivers, Set<String> uniqueValues) {
        this.dataset = dataset;
        this.vehicles = vehicles;
        this.drivers = drivers;
        this.uniqueValues = uniqueValues;
    }

    /** Возвращает null для уже известного идентификатора машины или водителя. */
    Object[] validate(List<String> cells, int[] positions) {
        Map<String, Object> row = new LinkedHashMap<>();
        for (int i = 0; i < positions.length; i++) {
            String field = dataset.columns.get(i);
            String value = cells.get(positions[i]);
            if (value.isEmpty() && !dataset.optional.contains(field)) {
                throw new InvalidRow(field, "REQUIRED_FIELD_MISSING", "Заполните обязательное поле");
            }
            row.put(field, value.isEmpty() ? null : convert(field, value));
        }
        checkRelations(row);
        if (dataset == Dataset.VEHICLES && !register(row, vehicles, "vehicle_id", "plate")) {
            return null;
        }
        if (dataset == Dataset.DRIVERS && !register(row, drivers, "driver_id", "license_number")) {
            return null;
        }
        return row.values().toArray();
    }

    private boolean register(Map<String, Object> row, Set<String> known, String idField, String uniqueField) {
        String id = (String) row.get(idField);
        if (known.contains(id)) {
            return false;
        }
        if (!uniqueValues.add((String) row.get(uniqueField))) {
            throw new InvalidRow(uniqueField, "UNIQUE_VIOLATION", "Значение уже занято другой записью");
        }
        known.add(id);
        return true;
    }

    private Object convert(String field, String value) {
        if (IDS.containsKey(field)) {
            requireFormat(field, value, IDS.get(field));
            return value;
        }
        try {
            return switch (field) {
                case "plate" -> requireFormat(field, value, PLATE);
                case "license_number" -> requireFormat(field, value, LICENSE);
                case "license_categories" -> checked(field, value, CATEGORIES.matcher(value).matches());
                case "license_category" -> checked(field, value, Set.of("B", "C", "D").contains(value));
                case "fuel_type" -> checked(field, value, Set.of("diesel", "petrol", "gas").contains(value));
                case "season" -> checked(field, value, Set.of("summer", "winter").contains(value));
                case "type" -> checked(field, value, dataset == Dataset.VEHICLES
                        ? Set.of("truck", "car", "bus").contains(value)
                        : Set.of("scheduled", "repair").contains(value));
                case "status" -> checked(field, value, dataset == Dataset.VEHICLES
                        ? Set.of("active", "decommissioned", "maintenance").contains(value)
                        : Set.of("active", "dismissed").contains(value));
                case "license_valid_until", "hired_at" -> LocalDate.parse(value);
                case "departure_at", "return_at", "filled_at", "started_at", "finished_at" ->
                        LocalDateTime.parse(requireFormat(field, value, MOMENT));
                case "year", "odometer_km", "last_service_odometer_km", "odometer_start",
                     "odometer_end", "service_interval_km" -> integer(field, value);
                case "coefficient", "base_consumption_l_100km", "price_per_liter", "liters", "cost" ->
                        decimal(field, value);
                default -> value;
            };
        } catch (DateTimeParseException e) {
            throw new InvalidRow(field, "INVALID_FORMAT", "Некорректная дата или время");
        }
    }

    private int integer(String field, String value) {
        requireFormat(field, value, INTEGER);
        int number;
        try {
            number = Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new InvalidRow(field, "INVALID_VALUE", "Слишком большое число");
        }
        return checked(field, number, switch (field) {
            case "year" -> number >= 1990 && number <= 2026;
            case "service_interval_km" -> number > 0;
            default -> number <= 2_000_000;
        });
    }

    private BigDecimal decimal(String field, String value) {
        requireFormat(field, value, DECIMAL);
        if (value.length() > 64) {
            throw new InvalidRow(field, "INVALID_VALUE", "Слишком длинная запись числа");
        }
        BigDecimal number = new BigDecimal(value);
        return checked(field, number, switch (field) {
            case "coefficient" -> number.compareTo(new BigDecimal("0.5")) >= 0
                    && number.compareTo(BigDecimal.TWO) <= 0;
            case "cost" -> number.signum() >= 0;
            default -> number.signum() > 0;
        });
    }

    private void checkRelations(Map<String, Object> row) {
        if (dataset != Dataset.VEHICLES) {
            reference(row, "vehicle_id", vehicles);
        }
        if (dataset != Dataset.DRIVERS) {
            reference(row, "driver_id", drivers);
        }
        switch (dataset) {
            case VEHICLES -> {
                if (row.get("last_service_odometer_km") instanceof Integer lastService
                        && lastService > (int) row.get("odometer_km")) {
                    throw conflict("last_service_odometer_km", "Пробег на ТО выше текущего пробега");
                }
            }
            case WAYBILLS -> {
                checkPeriod(row, "departure_at", "return_at");
                if ((int) row.get("odometer_end") < (int) row.get("odometer_start")) {
                    throw conflict("odometer_end", "Пробег при возвращении меньше начального");
                }
            }
            case MAINTENANCE -> checkPeriod(row, "started_at", "finished_at");
            default -> { }
        }
    }

    private void reference(Map<String, Object> row, String field, Set<String> known) {
        if (row.get(field) instanceof String id && !known.contains(id)) {
            throw new InvalidRow(field, "REFERENCE_NOT_FOUND", "Идентификатор отсутствует в справочнике");
        }
    }

    private void checkPeriod(Map<String, Object> row, String start, String end) {
        if (row.get(end) instanceof LocalDateTime finish && !finish.isAfter((LocalDateTime) row.get(start))) {
            throw conflict(end, "Окончание должно быть позже начала");
        }
    }

    private InvalidRow conflict(String field, String message) {
        return new InvalidRow(field, "CROSS_FIELD_VIOLATION", message);
    }

    private String requireFormat(String field, String value, Pattern pattern) {
        if (!pattern.matcher(value).matches()) {
            throw new InvalidRow(field, "INVALID_FORMAT", "Неверный формат значения");
        }
        return value;
    }

    private <T> T checked(String field, T value, boolean valid) {
        if (!valid) {
            throw new InvalidRow(field, "INVALID_VALUE", "Значение вне допустимого диапазона или списка");
        }
        return value;
    }

    static final class InvalidRow extends RuntimeException {
        final String field;
        final String code;

        InvalidRow(String field, String code, String message) {
            super(message);
            this.field = field;
            this.code = code;
        }
    }
}

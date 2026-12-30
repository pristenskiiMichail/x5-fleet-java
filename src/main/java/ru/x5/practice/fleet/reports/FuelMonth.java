package ru.x5.practice.fleet.reports;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import ru.x5.practice.fleet.api.ApiException;

/** Одни и те же неокруглённые суммы используются в расходе топлива и в нарушениях. */
record FuelMonth(String vehicleId, String plate, String fuelType, LocalDateTime month,
                 long mileage, BigDecimal norm, BigDecimal actual) {
    private static final BigDecimal OVERRUN_FACTOR = new BigDecimal("1.10");

    boolean overrun() {
        if (norm == null) {
            throw new ApiException(422, "FUEL_NORM_MISSING", "Отсутствует сезонный коэффициент расхода топлива");
        }
        return actual.compareTo(norm.multiply(OVERRUN_FACTOR)) > 0;
    }

    private BigDecimal deviationPercent() {
        if (norm.signum() == 0) {
            return null;
        }
        return actual.subtract(norm).movePointRight(2).divide(norm, 1, RoundingMode.HALF_UP);
    }

    Map<String, Object> reportRow() {
        boolean exceeded = overrun();
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("vehicle_id", vehicleId);
        row.put("plate", plate);
        row.put("fuel_type", fuelType);
        addAmounts(row);
        row.put("deviation_liters", actual.subtract(norm).setScale(2, RoundingMode.HALF_UP));
        row.put("deviation_pct", deviationPercent());
        row.put("overrun", exceeded);
        return row;
    }

    Map<String, Object> violationDetails() {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("year", month.getYear());
        details.put("month", month.getMonthValue());
        addAmounts(details);
        details.put("deviation_pct", deviationPercent());
        return details;
    }

    private void addAmounts(Map<String, Object> row) {
        row.put("mileage_km", mileage);
        row.put("norm_liters", norm.setScale(2, RoundingMode.HALF_UP));
        row.put("actual_liters", actual.setScale(2, RoundingMode.HALF_UP));
    }
}

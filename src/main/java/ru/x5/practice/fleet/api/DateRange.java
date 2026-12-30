package ru.x5.practice.fleet.api;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Map;

public record DateRange(LocalDate from, LocalDate to) {
    public static DateRange parse(Map<String, String> params) {
        LocalDate from = params.containsKey("from") ? requiredDate(params, "from") : null;
        LocalDate to = params.containsKey("to") ? requiredDate(params, "to") : null;
        if (from != null && to != null && from.isAfter(to)) {
            throw ApiException.invalid("from/to");
        }
        return new DateRange(from, to);
    }

    public static LocalDate requiredDate(Map<String, String> params, String key) {
        if (!params.containsKey(key)) {
            throw ApiException.invalid(key);
        }
        try {
            LocalDate value = LocalDate.parse(params.get(key));
            if (value.getYear() < 1 || value.getYear() > 9999) {
                throw ApiException.invalid(key);
            }
            return value;
        } catch (DateTimeParseException e) {
            throw ApiException.invalid(key);
        }
    }

    public boolean contains(LocalDate date) {
        return (from == null || !date.isBefore(from)) && (to == null || !date.isAfter(to));
    }
}

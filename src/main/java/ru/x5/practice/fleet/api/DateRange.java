package ru.x5.practice.fleet.api;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Map;

public record DateRange(LocalDate from, LocalDate to) {
    public static DateRange parse(Map<String, String> params) {
        LocalDate from = date(params, "from");
        LocalDate to = date(params, "to");
        if (from != null && to != null && from.isAfter(to)) {
            throw ApiException.invalid("from/to");
        }
        return new DateRange(from, to);
    }

    private static LocalDate date(Map<String, String> params, String key) {
        if (!params.containsKey(key)) {
            return null;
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

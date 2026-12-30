package ru.x5.practice.fleet.reports;

import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.x5.practice.fleet.api.ApiException;
import ru.x5.practice.fleet.api.DateRange;

@RestController
class ReportController {
    private final ReportService reports;
    private final ViolationService violations;
    private final ReportCsv csv;

    ReportController(ReportService reports, ViolationService violations, ReportCsv csv) {
        this.reports = reports;
        this.violations = violations;
        this.csv = csv;
    }

    record Report(String report, Map<String, ?> params, List<?> rows) {}

    @GetMapping("/reports/{name:fuel|drivers|utilization|maintenance-due|violations}")
    ResponseEntity<?> report(@PathVariable("name") String name, @RequestParam MultiValueMap<String, String> query) {
        Map<String, String> params = validate(name, query);
        Report report = switch (name) {
            case "violations" -> violations(params);
            case "maintenance-due" -> new Report(name, params,
                    reports.maintenanceDue(DateRange.requiredDate(params, "as_of")));
            default -> monthly(name, params);
        };
        if ("csv".equals(query.getFirst("format"))) {
            return ResponseEntity.ok().contentType(ReportCsv.CONTENT_TYPE).body(csv.write(name, report.rows()));
        }
        return ResponseEntity.ok(report);
    }

    private Map<String, String> validate(String name, MultiValueMap<String, String> query) {
        Set<String> allowed = switch (name) {
            case "violations" -> Set.of("type", "from", "to", "format");
            case "maintenance-due" -> Set.of("as_of", "format");
            default -> Set.of("year", "month", "format");
        };
        for (var entry : query.entrySet()) {
            if (!allowed.contains(entry.getKey()) || entry.getValue().size() != 1) {
                throw ApiException.invalid(entry.getKey());
            }
        }
        Map<String, String> params = new LinkedHashMap<>(query.toSingleValueMap());
        String format = params.remove("format");
        if (format != null && !format.equals("csv") && !format.equals("json")) {
            throw ApiException.invalid("format");
        }
        return params;
    }

    private Report violations(Map<String, String> params) {
        Violation.Type type = null;
        if (params.containsKey("type")) {
            try {
                type = Violation.Type.valueOf(params.get("type"));
            } catch (IllegalArgumentException e) {
                throw ApiException.invalid("type");
            }
        }
        return new Report("violations", params, violations.find(type, DateRange.parse(params)));
    }

    private Report monthly(String name, Map<String, String> params) {
        int year = number(params, "year", 2000, 2100);
        int month = number(params, "month", 1, 12);
        YearMonth period = YearMonth.of(year, month);
        List<?> rows = switch (name) {
            case "fuel" -> reports.fuel(period);
            case "drivers" -> reports.drivers(period);
            case "utilization" -> reports.utilization(period);
            default -> throw ApiException.invalid("report");
        };
        return new Report(name, Map.of("year", year, "month", month), rows);
    }

    private int number(Map<String, String> params, String key, int min, int max) {
        try {
            int value = Integer.parseInt(params.get(key));
            if (value < min || value > max) {
                throw ApiException.invalid(key);
            }
            return value;
        } catch (NumberFormatException e) {
            throw ApiException.invalid(key);
        }
    }
}

package ru.x5.practice.fleet.reports;

import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.x5.practice.fleet.api.ApiException;
import ru.x5.practice.fleet.api.DateRange;

@RestController
class ViolationController {
    private final ViolationService service;

    ViolationController(ViolationService service) {
        this.service = service;
    }

    record Report(String report, Map<String, String> params, List<Violation> rows) {}

    @GetMapping("/reports/violations")
    Report report(@RequestParam Map<String, String> params) {
        Violation.Type type = null;
        if (params.containsKey("type")) {
            try {
                type = Violation.Type.valueOf(params.get("type"));
            } catch (IllegalArgumentException e) {
                throw ApiException.invalid("type");
            }
        }
        return new Report("violations", params, service.find(type, DateRange.parse(params)));
    }
}

package ru.x5.practice.fleet.reports;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import ru.x5.practice.fleet.api.DateRange;

@Service
class ReportService {
    private final ReportRepository repository;
    private final ViolationService violations;

    ReportService(ReportRepository repository, ViolationService violations) {
        this.repository = repository;
        this.violations = violations;
    }

    List<Map<String, Object>> fuel(YearMonth period) {
        return repository.fuelMonths(period).stream()
                .map(FuelMonth::reportRow)
                .toList();
    }

    List<Map<String, Object>> utilization(YearMonth period) {
        return repository.utilization(period);
    }

    List<Map<String, Object>> maintenanceDue(LocalDate asOf) {
        return repository.maintenanceDue(asOf);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<Map<String, Object>> drivers(YearMonth period) {
        var rows = repository.driverTrips(period);
        if (!rows.isEmpty()) {
            DateRange range = new DateRange(period.atDay(1), period.atEndOfMonth());
            var counts = violations.driverViolationCounts(range);
            for (var row : rows) {
                row.put("violations", counts.getOrDefault(row.get("driver_id"), 0));
            }
        }
        return rows;
    }
}

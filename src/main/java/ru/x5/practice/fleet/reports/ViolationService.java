package ru.x5.practice.fleet.reports;

import static ru.x5.practice.fleet.reports.Violation.Type.*;
import static ru.x5.practice.fleet.reports.Violation.forTrip;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import ru.x5.practice.fleet.api.ApiException;
import ru.x5.practice.fleet.api.DateRange;
import ru.x5.practice.fleet.reports.Violation.Type;
import ru.x5.practice.fleet.reports.ViolationRepository.FuelMonth;
import ru.x5.practice.fleet.reports.ViolationRepository.Maintenance;
import ru.x5.practice.fleet.reports.ViolationRepository.Trip;

@Service
class ViolationService {
    private static final BigDecimal OVERRUN_FACTOR = new BigDecimal("1.10");
    private final ViolationRepository repository;

    ViolationService(ViolationRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<Violation> find(Type filter, DateRange range) {
        List<Violation> result = new ArrayList<>();
        if (filter == null || filter == FUEL_OVERRUN) {
            for (FuelMonth month : repository.fuelMonths()) {
                checkFuel(month, result);
            }
        }
        if (filter != FUEL_OVERRUN) {
            checkTrips(filter == null ? EnumSet.allOf(Type.class) : EnumSet.of(filter), result);
        }
        // Границы отчёта не должны обрывать предшествующий рейс или период между ТО.
        return result.stream()
                .filter(row -> filter == null || row.type() == filter)
                .filter(row -> range.contains(row.occurredAt().toLocalDate()))
                .sorted(Violation.ORDER)
                .toList();
    }

    private void checkTrips(EnumSet<Type> types, List<Violation> result) {
        boolean needsService = types.contains(MAINTENANCE_OVERDUE) || types.contains(VEHICLE_IN_MAINTENANCE);
        Map<String, List<Maintenance>> maintenance = needsService ? repository.maintenanceByVehicle() : Map.of();
        Map<String, List<Trip>> activeVehicles = new HashMap<>();
        Map<String, List<Trip>> activeDrivers = new HashMap<>();
        Map<String, Trip> previous = new HashMap<>();
        Map<String, ServiceHistory> history = new HashMap<>();
        for (Trip trip : repository.trips()) {
            if (types.contains(VEHICLE_OVERLAP)) {
                checkOverlaps(trip, activeVehicles.computeIfAbsent(trip.vehicleId(), key -> new ArrayList<>()),
                        VEHICLE_OVERLAP, result);
            }
            if (types.contains(DRIVER_OVERLAP)) {
                checkOverlaps(trip, activeDrivers.computeIfAbsent(trip.driverId(), key -> new ArrayList<>()),
                        DRIVER_OVERLAP, result);
            }
            if (types.contains(ODOMETER_GAP)) {
                checkOdometer(trip, previous.put(trip.vehicleId(), trip), result);
            }
            checkEligibility(trip, result);
            if (needsService) {
                history.computeIfAbsent(trip.vehicleId(), id ->
                        new ServiceHistory(maintenance.getOrDefault(id, List.of()), trip.initialServiceKm()))
                        .check(trip, result);
            }
        }
    }

    private void checkOverlaps(Trip trip, List<Trip> active, Type type, List<Violation> result) {
        // Выезды отсортированы. Учитываем все ещё идущие рейсы, в том числе вложенные.
        active.removeIf(other -> !other.returned().isAfter(trip.departure()));
        for (Trip other : active) {
            result.add(forTrip(type, trip, other.id(), Map.of(
                    "related_departure_at", other.departure(), "related_return_at", other.returned())));
        }
        active.add(trip);
    }

    private void checkOdometer(Trip trip, Trip previous, List<Violation> result) {
        if (previous == null) {
            return;
        }
        int delta = trip.startKm() - previous.endKm();
        if (delta < 0 || delta > 5) {
            result.add(forTrip(ODOMETER_GAP, trip, previous.id(), Map.of(
                    "expected", previous.endKm(), "actual", trip.startKm(), "delta", delta)));
        }
    }

    private void checkEligibility(Trip trip, List<Violation> result) {
        if (!trip.categories().contains(trip.requiredCategory())) {
            result.add(forTrip(LICENSE_CATEGORY_MISMATCH, trip, null, Map.of(
                    "required", trip.requiredCategory(), "driver_categories", trip.categories())));
        }
        if (trip.validUntil().isBefore(trip.departure().toLocalDate())) {
            result.add(forTrip(LICENSE_EXPIRED, trip, null, Map.of("license_valid_until", trip.validUntil())));
        }
        if (trip.decommissioned()) {
            result.add(forTrip(VEHICLE_DECOMMISSIONED, trip, null, Map.of()));
        }
    }

    private void checkFuel(FuelMonth month, List<Violation> result) {
        if (month.norm() == null) {
            throw new ApiException(422, "FUEL_NORM_MISSING", "Отсутствует сезонный коэффициент расхода топлива");
        }
        if (month.actual().compareTo(month.norm().multiply(OVERRUN_FACTOR)) <= 0) {
            return;
        }
        BigDecimal percent = month.norm().signum() == 0 ? null
                : month.actual().subtract(month.norm()).movePointRight(2)
                .divide(month.norm(), 1, RoundingMode.HALF_UP);
        Map<String, Object> details = new HashMap<>();
        details.put("year", month.month().getYear());
        details.put("month", month.month().getMonthValue());
        details.put("mileage_km", month.mileage());
        details.put("norm_liters", month.norm().setScale(2, RoundingMode.HALF_UP));
        details.put("actual_liters", month.actual().setScale(2, RoundingMode.HALF_UP));
        details.put("deviation_pct", percent);
        result.add(new Violation(FUEL_OVERRUN, month.month(), month.vehicleId(), null,
                "vehicle_month", month.vehicleId(), null, details));
    }
}

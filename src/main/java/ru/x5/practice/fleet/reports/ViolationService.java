package ru.x5.practice.fleet.reports;

import static ru.x5.practice.fleet.reports.Violation.Type.*;
import static ru.x5.practice.fleet.reports.Violation.forTrip;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import ru.x5.practice.fleet.api.DateRange;
import ru.x5.practice.fleet.reports.Violation.Type;
import ru.x5.practice.fleet.reports.ReportRepository.Maintenance;
import ru.x5.practice.fleet.reports.ReportRepository.Trip;

@Service
class ViolationService {
    private final ReportRepository repository;

    ViolationService(ReportRepository repository) {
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

    Map<String, Integer> driverViolationCounts(DateRange range) {
        List<Violation> rows = new ArrayList<>();
        checkTrips(EnumSet.of(DRIVER_OVERLAP, LICENSE_CATEGORY_MISMATCH, LICENSE_EXPIRED), rows);
        Map<String, Integer> totals = new HashMap<>();
        for (Violation row : rows) {
            if (range.contains(row.occurredAt().toLocalDate())) {
                totals.merge(row.driverId(), 1, Integer::sum);
            }
        }
        return totals;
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
            checkEligibility(trip, types, result);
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

    private void checkEligibility(Trip trip, EnumSet<Type> types, List<Violation> result) {
        if (types.contains(LICENSE_CATEGORY_MISMATCH) && !trip.categories().contains(trip.requiredCategory())) {
            result.add(forTrip(LICENSE_CATEGORY_MISMATCH, trip, null, Map.of(
                    "required", trip.requiredCategory(), "driver_categories", trip.categories())));
        }
        if (types.contains(LICENSE_EXPIRED) && trip.validUntil().isBefore(trip.departure().toLocalDate())) {
            result.add(forTrip(LICENSE_EXPIRED, trip, null, Map.of("license_valid_until", trip.validUntil())));
        }
        if (types.contains(VEHICLE_DECOMMISSIONED) && trip.decommissioned()) {
            result.add(forTrip(VEHICLE_DECOMMISSIONED, trip, null, Map.of()));
        }
    }

    private void checkFuel(FuelMonth month, List<Violation> result) {
        if (month.overrun()) {
            result.add(new Violation(FUEL_OVERRUN, month.month(), month.vehicleId(), null,
                    "vehicle_month", month.vehicleId(), null, month.violationDetails()));
        }
    }
}

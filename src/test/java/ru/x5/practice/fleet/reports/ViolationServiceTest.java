package ru.x5.practice.fleet.reports;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static ru.x5.practice.fleet.reports.Violation.Type.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import ru.x5.practice.fleet.api.ApiException;
import ru.x5.practice.fleet.api.DateRange;
import ru.x5.practice.fleet.reports.ReportRepository.Maintenance;
import ru.x5.practice.fleet.reports.ReportRepository.Trip;

class ViolationServiceTest {
    private static final LocalDateTime START = LocalDateTime.of(2025, 1, 1, 0, 0);
    private static final DateRange ALL = new DateRange(null, null);
    private final ReportRepository repository = mock(ReportRepository.class);
    private final ViolationService service = new ViolationService(repository);

    private Trip trip(String id, int fromHour, int toHour, int startKm, int endKm) {
        return new Trip(id, "V-001", "D-001", START.plusHours(fromHour), START.plusHours(toHour),
                startKm, endKm, "C", List.of("B", "C"), START.toLocalDate(), false, 0, 100);
    }

    @Test
    void touchingTripsAndFiveKmAreAllowedButOneKmBackIsNot() {
        when(repository.trips()).thenReturn(List.of(
                trip("first", 8, 10, 0, 10), trip("second", 10, 11, 15, 20),
                trip("third", 11, 12, 19, 30), trip("fourth", 12, 13, 36, 40)));

        var rows = service.find(null, ALL);
        assertEquals(List.of(ODOMETER_GAP, ODOMETER_GAP), rows.stream().map(Violation::type).toList());
        assertEquals(-1, rows.getFirst().details().get("delta"));
        assertEquals(6, rows.getLast().details().get("delta"));
    }

    @Test
    void nestedTripsAndPeriodFilterKeepEarlierRelatedTrip() {
        when(repository.trips()).thenReturn(List.of(
                trip("long", 20, 30, 0, 10), trip("short", 21, 22, 10, 20),
                trip("next-day", 24, 26, 20, 30)));
        LocalDate day = START.toLocalDate().plusDays(1);
        var rows = service.find(null, new DateRange(day, day));

        assertEquals(List.of(DRIVER_OVERLAP, LICENSE_EXPIRED, VEHICLE_OVERLAP),
                rows.stream().map(Violation::type).toList());
        assertEquals("long", rows.getLast().relatedId());
        assertEquals("next-day", rows.getLast().subjectId());
    }

    @Test
    void onlyCompletedScheduledServiceResetsOverdueEpisode() {
        when(repository.trips()).thenReturn(List.of(
                trip("limit", 1, 2, 0, 100), trip("overdue", 2, 3, 100, 101),
                trip("still-overdue", 4, 5, 101, 125), trip("after-service", 6, 8, 125, 226)));
        when(repository.maintenanceByVehicle()).thenReturn(Map.of("V-001", List.of(
                new Maintenance("repair", "V-001", "repair", START.plusHours(3), START.plusHours(4), 101),
                new Maintenance("service", "V-001", "scheduled", START.plusHours(5), START.plusHours(6), 125),
                new Maintenance("open", "V-001", "repair", START.plusHours(7), null, 130))));

        var overdue = service.find(MAINTENANCE_OVERDUE, ALL);
        assertEquals(List.of("overdue", "after-service"), overdue.stream().map(Violation::subjectId).toList());
        var overlaps = service.find(VEHICLE_IN_MAINTENANCE, ALL);
        assertEquals(1, overlaps.size());
        assertEquals("open", overlaps.getFirst().relatedId());
        assertNull(overlaps.getFirst().details().get("finished_at"));
    }

    @Test
    void fuelThresholdIsStrictAndZeroMileageHasNoPercentage() {
        when(repository.fuelMonths()).thenReturn(List.of(
                new FuelMonth("V-001", "А001ВС77", "diesel", START, 500, BigDecimal.TEN, new BigDecimal("11.00")),
                new FuelMonth("V-002", "А002ВС77", "diesel", START, 500, BigDecimal.TEN, new BigDecimal("11.01")),
                new FuelMonth("V-003", "А003ВС77", "diesel", START, 0, BigDecimal.ZERO, BigDecimal.ONE)));
        var rows = service.find(FUEL_OVERRUN, ALL);
        assertEquals(List.of("V-002", "V-003"), rows.stream().map(Violation::vehicleId).toList());
        assertNull(rows.getLast().details().get("deviation_pct"));
    }

    @Test
    void missingCoefficientOnlyBlocksFuelChecks() {
        when(repository.fuelMonths()).thenReturn(List.of(
                new FuelMonth("V-001", "А001ВС77", "diesel", START, 0, null, BigDecimal.ZERO)));
        assertThrows(ApiException.class, () -> service.find(null, ALL));
        assertThrows(ApiException.class, () -> service.find(FUEL_OVERRUN, ALL));
        assertTrue(service.find(ODOMETER_GAP, ALL).isEmpty());
    }
}

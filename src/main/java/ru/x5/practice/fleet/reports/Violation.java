package ru.x5.practice.fleet.reports;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.Map;
import ru.x5.practice.fleet.reports.ViolationRepository.Trip;

record Violation(Type type,
                 @JsonProperty("occurred_at") LocalDateTime occurredAt,
                 @JsonProperty("vehicle_id") String vehicleId,
                 @JsonProperty("driver_id") String driverId,
                 @JsonProperty("subject_type") String subjectType,
                 @JsonProperty("subject_id") String subjectId,
                 @JsonProperty("related_id") String relatedId,
                 Map<String, Object> details) {

    enum Type {
        VEHICLE_OVERLAP, DRIVER_OVERLAP, LICENSE_CATEGORY_MISMATCH, LICENSE_EXPIRED,
        ODOMETER_GAP, VEHICLE_DECOMMISSIONED, VEHICLE_IN_MAINTENANCE,
        MAINTENANCE_OVERDUE, FUEL_OVERRUN
    }

    static final Comparator<Violation> ORDER = Comparator.comparing(Violation::occurredAt)
            .thenComparing(v -> v.type().name())
            .thenComparing(Violation::subjectId)
            .thenComparing(Violation::relatedId, Comparator.nullsFirst(Comparator.naturalOrder()));

    static Violation forTrip(Type type, Trip trip, String relatedId, Map<String, Object> details) {
        return new Violation(type, trip.departure(), trip.vehicleId(), trip.driverId(),
                "waybill", trip.id(), relatedId, details);
    }
}

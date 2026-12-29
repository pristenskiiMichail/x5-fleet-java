package ru.x5.practice.fleet.reports;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import ru.x5.practice.fleet.reports.Violation.Type;
import ru.x5.practice.fleet.reports.ViolationRepository.Maintenance;
import ru.x5.practice.fleet.reports.ViolationRepository.Trip;

/** Состояние одной машины при обходе рейсов по времени выезда. */
final class ServiceHistory {
    private static final Comparator<Maintenance> BY_END = Comparator
            .comparing(Maintenance::end, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Maintenance::id);

    private final List<Maintenance> byStart;
    private final PriorityQueue<Maintenance> active = new PriorityQueue<>(BY_END);
    private int next;
    private int serviceKm;
    private boolean overdueReported;

    ServiceHistory(List<Maintenance> byStart, int initialServiceKm) {
        this.byStart = byStart;
        this.serviceKm = initialServiceKm;
    }

    void check(Trip trip, List<Violation> result) {
        while (next < byStart.size() && !byStart.get(next).start().isAfter(trip.departure())) {
            active.add(byStart.get(next++));
        }
        while (!active.isEmpty() && active.peek().end() != null
                && !active.peek().end().isAfter(trip.departure())) {
            Maintenance completed = active.remove();
            if (completed.type().equals("scheduled")) {
                serviceKm = completed.odometer();
                overdueReported = false;
            }
        }

        for (Maintenance item : active) {
            addOverlap(trip, item, result);
        }
        // Работы, начавшиеся во время рейса, тоже пересекают его. Следующий
        // рейс может быть вложенным, поэтому курсор сдвигаем только по выездам.
        for (int i = next; i < byStart.size() && byStart.get(i).start().isBefore(trip.returned()); i++) {
            addOverlap(trip, byStart.get(i), result);
        }

        int distance = trip.endKm() - serviceKm;
        if (!overdueReported && distance > trip.serviceInterval()) {
            result.add(Violation.forTrip(Type.MAINTENANCE_OVERDUE, trip, null, Map.of(
                    "service_odometer", serviceKm, "odometer_end", trip.endKm(),
                    "km_since_service", distance, "service_interval_km", trip.serviceInterval())));
            overdueReported = true;
        }
    }

    private void addOverlap(Trip trip, Maintenance item, List<Violation> result) {
        Map<String, Object> details = new HashMap<>();
        details.put("maintenance_type", item.type());
        details.put("started_at", item.start());
        details.put("finished_at", item.end());
        result.add(Violation.forTrip(Type.VEHICLE_IN_MAINTENANCE, trip, item.id(), details));
    }
}

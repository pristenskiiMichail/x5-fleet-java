package ru.x5.practice.fleet;

import java.util.Set;
import java.util.regex.Pattern;

public final class FleetFields {
    private FleetFields() {}

    public static final Set<String> VEHICLE_TYPES = Set.of("truck", "car", "bus");
    public static final Set<String> FUEL_TYPES = Set.of("diesel", "petrol", "gas");
    public static final Set<String> VEHICLE_STATUSES = Set.of("active", "decommissioned", "maintenance");
    public static final Set<String> DRIVER_STATUSES = Set.of("active", "dismissed");
    public static final Pattern VEHICLE_ID = Pattern.compile("V-[0-9]{3}");
    public static final Pattern DRIVER_ID = Pattern.compile("D-[0-9]{3}");
}

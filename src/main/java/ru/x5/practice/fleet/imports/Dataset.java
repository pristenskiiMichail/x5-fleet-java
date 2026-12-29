package ru.x5.practice.fleet.imports;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

enum Dataset {
    VEHICLES("vehicle_id,plate,brand,model,type,year,fuel_type,base_consumption_l_100km,"
            + "odometer_km,last_service_odometer_km,service_interval_km,license_category,status",
            "last_service_odometer_km"),
    DRIVERS("driver_id,full_name,license_number,license_categories,license_valid_until,hired_at,status"),
    FUEL_NORMS("fuel_type,season,coefficient"),
    WAYBILLS("waybill_id,vehicle_id,driver_id,departure_at,return_at,odometer_start,odometer_end,"
            + "route_description", "route_description"),
    FUEL_RECORDS("record_id,vehicle_id,driver_id,filled_at,liters,price_per_liter,station",
            "driver_id", "station"),
    MAINTENANCE("maintenance_id,vehicle_id,type,started_at,finished_at,odometer_km,cost,description",
            "finished_at", "description");

    final String table;
    final List<String> columns;
    final Set<String> optional;
    final String insertSql;

    Dataset(String names, String... optional) {
        this.table = name().toLowerCase(Locale.ROOT);
        this.columns = List.of(names.split(","));
        this.optional = Set.of(optional);
        String parameters = String.join(",", Collections.nCopies(columns.size(), "?"));
        String key = table.equals("fuel_norms") ? "fuel_type,season" : columns.getFirst();
        this.insertSql = "INSERT INTO " + table + " (" + names + ") VALUES (" + parameters
                + ") ON CONFLICT (" + key + ") DO NOTHING";
    }

    static Dataset named(String name) {
        return Arrays.stream(values())
                .filter(dataset -> dataset.table.equals(name))
                .findFirst()
                .orElseThrow(() -> new FileProblem("UNKNOWN_DATASET", "Неизвестный набор данных"));
    }
}

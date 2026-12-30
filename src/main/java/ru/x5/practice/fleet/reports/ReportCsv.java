package ru.x5.practice.fleet.reports;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
class ReportCsv {
    static final MediaType CONTENT_TYPE = new MediaType("text", "csv", StandardCharsets.UTF_8);

    // Колонки фиксированы даже для отчёта без строк.
    private static final Map<String, String> HEADERS = Map.of(
            "fuel", "vehicle_id,plate,fuel_type,mileage_km,norm_liters,actual_liters,"
                    + "deviation_liters,deviation_pct,overrun",
            "maintenance-due", "vehicle_id,plate,current_odometer_km,service_odometer_km,last_service_at,"
                    + "service_interval_km,km_since_service,km_remaining,status",
            "violations", "type,occurred_at,vehicle_id,driver_id,subject_type,subject_id,related_id,details",
            "utilization", "vehicle_id,plate,type,days_in_month,days_on_line,days_in_maintenance,days_idle,utilization",
            "drivers", "driver_id,full_name,trips,mileage_km,violations");

    private final ObjectMapper mapper;

    ReportCsv(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    String write(String report, List<?> rows) {
        String header = HEADERS.get(report);
        String[] columns = header.split(",");
        StringBuilder csv = new StringBuilder(header).append("\r\n");
        for (Object row : rows) {
            Map<?, ?> fields = row instanceof Map<?, ?> map ? map : mapper.convertValue(row, Map.class);
            for (int i = 0; i < columns.length; i++) {
                if (i > 0) {
                    csv.append(',');
                }
                Object value = fields.get(columns[i]);
                if (value != null) {
                    String cell = columns[i].equals("details") ? mapper.writeValueAsString(value) : value.toString();
                    appendCell(csv, cell);
                }
            }
            csv.append("\r\n");
        }
        return csv.toString();
    }

    private void appendCell(StringBuilder csv, String value) {
        if (value.contains(",") || value.contains("\"") || value.contains("\r") || value.contains("\n")) {
            csv.append('"').append(value.replace("\"", "\"\"")).append('"');
        } else {
            csv.append(value);
        }
    }
}

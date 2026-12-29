package ru.x5.practice.fleet.imports;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ImportService {
    private static final int BATCH_SIZE = 500;
    private final ImportRepository repository;

    ImportService(ImportRepository repository) {
        this.repository = repository;
    }

    public record RowError(int row, String field, String code, String message) {}
    public record Result(int total, int accepted, int rejected, int skipped, List<RowError> errors) {}

    @Transactional
    public Result load(Dataset dataset, String text) {
        CsvReader reader = new CsvReader(text);
        CsvReader.Row header = reader.next();
        List<String> names = header.cells();
        if (header.malformed() || !names.containsAll(dataset.columns)
                || new HashSet<>(names).size() != names.size()) {
            throw new FileProblem("MISSING_COLUMNS", "Проверьте названия и наличие всех колонок");
        }
        int[] positions = dataset.columns.stream().mapToInt(names::indexOf).toArray();
        repository.lockForImport(dataset);
        RowValidator validator = validatorFor(dataset);
        List<RowError> errors = new ArrayList<>();
        List<Object[]> batch = new ArrayList<>(BATCH_SIZE);
        int total = 0;
        int accepted = 0;
        CsvReader.Row row;
        while ((row = reader.next()) != null) {
            total++;
            if (row.malformed() || row.cells().size() != names.size()) {
                errors.add(new RowError(row.number(), null, "PARSE_ERROR", "Проверьте кавычки и число полей"));
                continue;
            }
            try {
                Object[] values = validator.validate(row.cells(), positions);
                if (values != null) {
                    batch.add(values);
                }
            } catch (RowValidator.InvalidRow e) {
                errors.add(new RowError(row.number(), e.field, e.code, e.getMessage()));
            }
            if (batch.size() == BATCH_SIZE) {
                accepted += repository.insert(dataset, batch);
                batch.clear();
            }
        }
        if (!batch.isEmpty()) {
            accepted += repository.insert(dataset, batch);
        }
        return new Result(total, accepted, errors.size(), total - accepted - errors.size(), errors);
    }

    private RowValidator validatorFor(Dataset dataset) {
        Set<String> vehicles = dataset == Dataset.FUEL_NORMS || dataset == Dataset.DRIVERS
                ? Set.of() : repository.vehicleIds();
        Set<String> drivers = dataset == Dataset.DRIVERS || dataset == Dataset.WAYBILLS
                || dataset == Dataset.FUEL_RECORDS ? repository.driverIds() : Set.of();
        Set<String> uniqueValues = switch (dataset) {
            case VEHICLES -> repository.plates();
            case DRIVERS -> repository.licenses();
            default -> Set.of();
        };
        return new RowValidator(dataset, vehicles, drivers, uniqueValues);
    }
}

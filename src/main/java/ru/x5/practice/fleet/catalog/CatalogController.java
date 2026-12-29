package ru.x5.practice.fleet.catalog;

import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.x5.practice.fleet.FleetFields;
import ru.x5.practice.fleet.api.ApiException;
import ru.x5.practice.fleet.api.DateRange;
import ru.x5.practice.fleet.catalog.CatalogRepository.Catalog;
import ru.x5.practice.fleet.catalog.CatalogRepository.Page;

@RestController
public class CatalogController {
    private final CatalogRepository repository;

    CatalogController(CatalogRepository repository) {
        this.repository = repository;
    }

    @GetMapping("/vehicles")
    Page vehicles(@RequestParam Map<String, String> params) {
        validate(params, "type", FleetFields.VEHICLE_TYPES);
        validate(params, "fuel_type", FleetFields.FUEL_TYPES);
        validate(params, "status", FleetFields.VEHICLE_STATUSES);
        return page(Catalog.VEHICLES, params);
    }

    @GetMapping("/drivers")
    Page drivers(@RequestParam Map<String, String> params) {
        validate(params, "status", FleetFields.DRIVER_STATUSES);
        return page(Catalog.DRIVERS, params);
    }

    @GetMapping("/waybills")
    Page waybills(@RequestParam Map<String, String> params) {
        validateId(params, "vehicle_id", FleetFields.VEHICLE_ID);
        validateId(params, "driver_id", FleetFields.DRIVER_ID);
        return page(Catalog.WAYBILLS, params);
    }

    @GetMapping("/{catalog:vehicles|drivers|waybills}/{id}")
    Map<String, Object> card(@PathVariable("catalog") String catalog, @PathVariable("id") String id) {
        return repository.card(Catalog.valueOf(catalog.toUpperCase(java.util.Locale.ROOT)), id);
    }

    private Page page(Catalog catalog, Map<String, String> params) {
        int limit = number(params, "limit", 100, 1, 1000);
        int offset = number(params, "offset", 0, 0, Integer.MAX_VALUE);
        DateRange range = catalog == Catalog.WAYBILLS ? DateRange.parse(params) : new DateRange(null, null);
        return repository.page(catalog, params, range, limit, offset);
    }

    private int number(Map<String, String> params, String key, int fallback, int min, int max) {
        if (!params.containsKey(key)) {
            return fallback;
        }
        try {
            int value = Integer.parseInt(params.get(key));
            if (value < min || value > max) {
                throw ApiException.invalid(key);
            }
            return value;
        } catch (NumberFormatException e) {
            throw ApiException.invalid(key);
        }
    }

    private void validate(Map<String, String> params, String key, Set<String> choices) {
        if (params.containsKey(key) && !choices.contains(params.get(key))) {
            throw ApiException.invalid(key);
        }
    }

    private void validateId(Map<String, String> params, String key, Pattern format) {
        if (params.containsKey(key) && !format.matcher(params.get(key)).matches()) {
            throw ApiException.invalid(key);
        }
    }
}

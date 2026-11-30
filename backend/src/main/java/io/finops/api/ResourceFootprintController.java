package io.finops.api;

import io.finops.service.ResourceDetailService;
import io.finops.service.ResourceFootprintService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;

/**
 * Exposes provisioned and stored capacity for Compute Engine, Cloud Storage,
 * Cloud SQL and Cloud Logging, grouped by service and project.
 */
@RestController
@RequestMapping("/api/resources/footprint")
public class ResourceFootprintController {

    private final ResourceFootprintService footprintService;
    private final ResourceDetailService detailService;

    public ResourceFootprintController(ResourceFootprintService footprintService,
                                       ResourceDetailService detailService) {
        this.footprintService = footprintService;
        this.detailService = detailService;
    }

    @GetMapping
    public ResourceFootprintService.Result footprint(
            @RequestParam(name = "project", required = false) List<String> projects,
            @RequestParam(name = "env", required = false) List<String> environments,
            @RequestParam(name = "service", required = false) List<String> services) {
        return footprintService.footprint(
                projects == null ? Set.of() : Set.copyOf(projects),
                environments == null ? Set.of() : Set.copyOf(environments),
                services == null ? Set.of() : Set.copyOf(services)
        );
    }

    @GetMapping("/details")
    public ResourceDetailService.Result details(
            @RequestParam(name = "project", required = false) List<String> projects,
            @RequestParam(name = "env", required = false) List<String> environments,
            @RequestParam(name = "service", required = false) String service,
            @RequestParam(name = "name", required = false) String name,
            @RequestParam(name = "label", required = false) List<String> labels,
            @RequestParam(name = "minCost", required = false) Double minCost,
            @RequestParam(name = "maxCost", required = false) Double maxCost,
            @RequestParam(name = "sort", required = false, defaultValue = "size") String sort,
            @RequestParam(name = "direction", required = false, defaultValue = "desc") String direction) {
        return detailService.details(
                projects == null ? Set.of() : Set.copyOf(projects),
                environments == null ? Set.of() : Set.copyOf(environments),
                service,
                name,
                labels == null ? Set.of() : labels,
                minCost,
                maxCost,
                sort,
                direction
        );
    }
}

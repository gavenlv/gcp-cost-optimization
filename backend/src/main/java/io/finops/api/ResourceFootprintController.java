package io.finops.api;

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

    public ResourceFootprintController(ResourceFootprintService footprintService) {
        this.footprintService = footprintService;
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
}

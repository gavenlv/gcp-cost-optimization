package io.finops.api;

import io.finops.gke.GkeUsageService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;

/**
 * GKE pod and node telemetry collected from the Cloud Monitoring API on the
 * hourly scan. The overview groups by a dimension so the UI can start broad
 * (use case, environment) and drill down to individual pods and nodes.
 */
@RestController
@RequestMapping("/api/gke")
public class GkeController {

    private final GkeUsageService service;

    public GkeController(GkeUsageService service) {
        this.service = service;
    }

    @GetMapping("/overview")
    public GkeUsageService.Overview overview(
            @RequestParam(name = "dimension", required = false, defaultValue = "usecase") String dimension,
            @RequestParam(name = "project", required = false) List<String> projects,
            @RequestParam(name = "env", required = false) List<String> environments,
            @RequestParam(name = "usecase", required = false) List<String> usecases,
            @RequestParam(name = "cluster", required = false) List<String> clusters,
            @RequestParam(name = "namespace", required = false) List<String> namespaces,
            @RequestParam(name = "sort", required = false, defaultValue = "waste") String sort,
            @RequestParam(name = "direction", required = false, defaultValue = "desc") String direction,
            @RequestParam(name = "q", required = false) String q) {
        return service.overview(query(projects, environments, usecases, clusters, namespaces,
                dimension, sort, direction, q));
    }

    @GetMapping("/pods")
    public GkeUsageService.PodsResult pods(
            @RequestParam(name = "project", required = false) List<String> projects,
            @RequestParam(name = "env", required = false) List<String> environments,
            @RequestParam(name = "usecase", required = false) List<String> usecases,
            @RequestParam(name = "cluster", required = false) List<String> clusters,
            @RequestParam(name = "namespace", required = false) List<String> namespaces,
            @RequestParam(name = "sort", required = false, defaultValue = "waste") String sort,
            @RequestParam(name = "direction", required = false, defaultValue = "desc") String direction,
            @RequestParam(name = "q", required = false) String q) {
        return service.pods(query(projects, environments, usecases, clusters, namespaces,
                "usecase", sort, direction, q));
    }

    @GetMapping("/nodes")
    public GkeUsageService.NodesResult nodes(
            @RequestParam(name = "project", required = false) List<String> projects,
            @RequestParam(name = "env", required = false) List<String> environments,
            @RequestParam(name = "usecase", required = false) List<String> usecases,
            @RequestParam(name = "cluster", required = false) List<String> clusters,
            @RequestParam(name = "namespace", required = false) List<String> namespaces,
            @RequestParam(name = "sort", required = false, defaultValue = "waste") String sort,
            @RequestParam(name = "direction", required = false, defaultValue = "desc") String direction,
            @RequestParam(name = "q", required = false) String q) {
        return service.nodes(query(projects, environments, usecases, clusters, namespaces,
                "usecase", sort, direction, q));
    }

    @GetMapping("/status")
    public GkeUsageService.Status status() {
        return service.status();
    }

    @PostMapping("/refresh")
    public GkeUsageService.Status refresh() {
        return service.refresh();
    }

    private static GkeUsageService.GkeQuery query(List<String> projects,
                                                  List<String> environments,
                                                  List<String> usecases,
                                                  List<String> clusters,
                                                  List<String> namespaces,
                                                  String dimension,
                                                  String sort,
                                                  String direction,
                                                  String q) {
        return new GkeUsageService.GkeQuery(
                projects == null ? Set.of() : Set.copyOf(projects),
                environments == null ? Set.of() : Set.copyOf(environments),
                usecases == null ? Set.of() : Set.copyOf(usecases),
                clusters == null ? Set.of() : Set.copyOf(clusters),
                namespaces == null ? Set.of() : Set.copyOf(namespaces),
                dimension,
                sort,
                direction,
                q
        );
    }
}

package io.finops.api;

import io.finops.billing.BillingRefreshService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes the freshness of the billing snapshot and a manual pull for operators.
 */
@RestController
@RequestMapping("/api/data-source")
public class DataSourceController {

    private final BillingRefreshService refreshService;

    public DataSourceController(BillingRefreshService refreshService) {
        this.refreshService = refreshService;
    }

    @GetMapping
    public BillingRefreshService.Status status() {
        return refreshService.status();
    }

    @PostMapping("/refresh")
    public BillingRefreshService.Status refresh() {
        return refreshService.refresh();
    }
}

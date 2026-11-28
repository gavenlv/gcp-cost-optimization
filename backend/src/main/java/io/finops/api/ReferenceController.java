package io.finops.api;

import io.finops.domain.PricingCatalog;
import io.finops.service.PricingService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class ReferenceController {

    private final PricingService pricingService;

    public ReferenceController(PricingService pricingService) {
        this.pricingService = pricingService;
    }

    @GetMapping("/pricing")
    public PricingCatalog pricing() {
        return pricingService.catalog();
    }
}

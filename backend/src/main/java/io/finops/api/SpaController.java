package io.finops.api;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Serves the single-page application for its client-side routes.
 */
@Controller
public class SpaController {

    @GetMapping({"/", "/overview", "/explorer", "/trends", "/recommendations", "/resources",
            "/inventory", "/governance", "/pricing"})
    public String index() {
        return "forward:/index.html";
    }
}

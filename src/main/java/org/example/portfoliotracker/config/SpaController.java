package org.example.portfoliotracker.config;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Serves the React single-page app for its client-side routes, so that deep links and
 * page refreshes (and the links in emails) work. The built app lives in classpath:/static.
 */
@Controller
public class SpaController {

    @GetMapping({"/login", "/register", "/forgot-password", "/reset-password", "/verify", "/setup", "/home", "/securities"})
    public String index() {
        return "forward:/index.html";
    }
}

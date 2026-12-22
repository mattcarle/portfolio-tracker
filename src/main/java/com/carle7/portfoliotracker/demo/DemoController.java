package com.carle7.portfoliotracker.demo;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The Demo account's template, restore and schedule; administrators only (see SecurityConfig). */
@RestController
@RequestMapping("/api/demo")
@Tag(name = "Demo", description = "The Demo account's template data, restore and schedule (administrators only)")
public class DemoController {

    private final DemoService demo;

    public DemoController(DemoService demo) {
        this.demo = demo;
    }

    @GetMapping
    @Operation(summary = "The state of the Demo account: template, last restore and schedule")
    public DemoStatus status() {
        return demo.status();
    }

    @PostMapping("/template")
    @Operation(summary = "Use my data as the template",
            description = "Overwrites the Demo Template with the logged-in administrator's portfolios, holdings, transactions and cash.")
    public DemoStatus useCurrentDataAsTemplate(Authentication auth) {
        return demo.useCurrentDataAsTemplate(auth.getName());
    }

    @PostMapping("/restore")
    @Operation(summary = "Restore the Demo data now",
            description = "Removes what the Demo user added that nobody else uses, then overwrites the Demo user's data with the template's.")
    public DemoStatus restoreNow() {
        return demo.restoreNow();
    }

    @PutMapping("/schedule")
    @Operation(summary = "Set when the Demo data is restored", description = "Days of the week and a time of day (London time).")
    public DemoStatus setSchedule(@Valid @RequestBody DemoScheduleRequest request) {
        return demo.setSchedule(request);
    }
}

package com.carle7.portfoliotracker.demo;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Checks every minute whether the Demo data is due to be restored. */
@Component
class DemoScheduler {

    private final DemoService demo;

    DemoScheduler(DemoService demo) {
        this.demo = demo;
    }

    @Scheduled(cron = "0 * * * * *", zone = "Europe/London")
    void tick() {
        demo.restoreIfDue();
    }
}

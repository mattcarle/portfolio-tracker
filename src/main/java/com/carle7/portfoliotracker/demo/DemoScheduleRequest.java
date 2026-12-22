package com.carle7.portfoliotracker.demo;

import jakarta.validation.constraints.NotNull;

import java.time.DayOfWeek;
import java.util.List;

/** The days of the week and the time of day (London time, "HH:mm") the Demo data is restored; no days = never. */
public record DemoScheduleRequest(@NotNull List<DayOfWeek> days, @NotNull String time) {
}

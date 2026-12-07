package com.interviewprep.track.controller;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

record UpdateTrackBudgetRequest(
    @NotNull @Min(1) @Max(365) Integer durationDays,
    @NotNull @Min(1) @Max(80) Integer hoursPerWeek) {}

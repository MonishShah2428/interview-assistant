package com.interviewprep.track.controller;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * No {@code sourceJd} — that's the level-inference JD path being built later. A 5,000-character
 * "goal" on this path is either a pasted JD on the wrong endpoint or an attack, hence the length
 * cap. {@code durationDays} and {@code hoursPerWeek} are optional; when omitted, {@code
 * TrackService} applies defaults for new tracks.
 */
record CreateTrackRequest(
    @NotBlank @Size(max = 500) String goal,
    @NotBlank @Size(max = 50) String level,
    @Min(1) @Max(365) Integer durationDays,
    @Min(1) @Max(80) Integer hoursPerWeek) {}

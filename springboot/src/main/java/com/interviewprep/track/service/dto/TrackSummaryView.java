package com.interviewprep.track.service.dto;

import java.time.OffsetDateTime;

/**
 * A track without its tree, for listing. Study-budget fields are {@code null} for legacy tracks
 * created before timelines were added.
 */
public record TrackSummaryView(
    Long id,
    String goal,
    String level,
    Integer durationDays,
    Integer hoursPerWeek,
    Integer targetMinutes,
    OffsetDateTime createdAt) {}

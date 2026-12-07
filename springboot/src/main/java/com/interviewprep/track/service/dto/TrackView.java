package com.interviewprep.track.service.dto;

import com.interviewprep.node.entity.TrackType;
import java.util.List;

/**
 * A track plus its topic nodes and computed study plan. Study-budget fields are {@code null} for
 * legacy tracks created before timelines were added.
 */
public record TrackView(
    Long id,
    String goal,
    String level,
    TrackType type,
    Integer durationDays,
    Integer hoursPerWeek,
    Integer targetMinutes,
    Integer plannedMinutes,
    List<TopicNodeView> roots,
    boolean enrichmentQueued) {}

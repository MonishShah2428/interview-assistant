package com.interviewprep.plan;

/**
 * Computed study-time allocation for a single canonical {@code Topic} within a {@code Track}'s
 * budget. All numerical fields are {@code null} when the track has no study timeline configured
 * (e.g., pre-existing tracks created before timelines were added).
 *
 * <p>{@code startDay} and {@code endDay} are 1-indexed within {@code [1, track.durationDays]}, or
 * {@code null} when {@code allocatedMinutes == 0} (deferred) or the track has no study plan.
 */
public record TopicAllocation(
    Long topicId,
    Integer allocatedMinutes,
    Integer originalAllocatedMinutes,
    Integer startDay,
    Integer endDay,
    Long budgetOwnerTopicId,
    String budgetOwnerLabel) {}

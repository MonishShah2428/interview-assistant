package com.interviewprep.plan;

import java.util.Map;

/**
 * Computed study plan for an entire track. For legacy tracks with {@code durationDays == null} or
 * {@code hoursPerWeek == null}, {@link #hasStudyPlan()} is {@code false} and scalar plan fields are
 * {@code null}, while {@code allocationsByTopicId} still carries DAG {@code budgetOwnerTopicId} and
 * {@code budgetOwnerLabel}.
 */
public record TrackPlan(
    Integer durationDays,
    Integer hoursPerWeek,
    Integer targetMinutes,
    Integer plannedMinutes,
    Map<Long, TopicAllocation> allocationsByTopicId) {

  public boolean hasStudyPlan() {
    return durationDays != null && hoursPerWeek != null && targetMinutes != null;
  }

  public TopicAllocation forTopic(Long topicId) {
    return allocationsByTopicId.getOrDefault(
        topicId, new TopicAllocation(topicId, null, null, null, null, null, null));
  }
}

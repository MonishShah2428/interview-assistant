package com.interviewprep.track.service.dto;

import com.interviewprep.node.entity.EnrichmentStatus;
import com.interviewprep.node.entity.ExpansionStatus;
import java.util.List;

/**
 * One topic node in the track's materialized DAG, carrying its computed study-time budget and day
 * window (null when the track has no timeline, or 0 when deferred/shared).
 */
public record TopicNodeView(
    Long id,
    String label,
    boolean isCore,
    ExpansionStatus expansionStatus,
    EnrichmentStatus enrichmentStatus,
    Integer allocatedMinutes,
    Integer originalAllocatedMinutes,
    Integer startDay,
    Integer endDay,
    boolean sharedReference,
    String budgetOwnerLabel,
    List<TopicNodeView> children) {}

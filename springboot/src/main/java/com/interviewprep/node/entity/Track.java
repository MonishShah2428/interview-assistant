package com.interviewprep.node.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.Getter;

/**
 * The prep goal. Owns {@code level}, which every LLM call downstream reads. Created once per goal,
 * never touched again by this pipeline. Its real job is scoping: every query downstream filters on
 * track_id, because the cache is per-user and topics from one track must never match against
 * another's.
 */
@Getter
@Entity
@Table(name = "track")
public class Track {

  public static final int DEFAULT_DURATION_DAYS = 28;
  public static final int DEFAULT_HOURS_PER_WEEK = 10;

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "user_id", nullable = false, updatable = false)
  private Long userId;

  @Column(nullable = false, updatable = false)
  private String goal;

  @Column(nullable = false, updatable = false)
  private String level;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, updatable = false)
  private TrackType type;

  @Column(name = "source_jd", updatable = false)
  private String sourceJd;

  /**
   * Study timeline in days; nullable so pre-existing tracks created before timelines remain intact
   * without fabricated budgets.
   */
  @Column(name = "duration_days")
  private Integer durationDays;

  /** Target study hours per week; nullable for legacy tracks. */
  @Column(name = "hours_per_week")
  private Integer hoursPerWeek;

  @Column(name = "created_at", nullable = false, updatable = false)
  private OffsetDateTime createdAt;

  Track() {}

  public Track(Long userId, String goal, String level, String sourceJd) {
    this(userId, goal, level, sourceJd, DEFAULT_DURATION_DAYS, DEFAULT_HOURS_PER_WEEK);
  }

  public Track(
      Long userId,
      String goal,
      String level,
      String sourceJd,
      Integer durationDays,
      Integer hoursPerWeek) {
    this(userId, goal, level, TrackType.interview, sourceJd, durationDays, hoursPerWeek);
  }

  public Track(
      Long userId,
      String goal,
      String level,
      TrackType type,
      String sourceJd,
      Integer durationDays,
      Integer hoursPerWeek) {
    this.userId = userId;
    this.goal = goal;
    this.level = level;
    this.type = type != null ? type : TrackType.interview;
    this.sourceJd = sourceJd;
    this.durationDays = durationDays;
    this.hoursPerWeek = hoursPerWeek;
    this.createdAt = OffsetDateTime.now();
  }

  public boolean hasStudyPlan() {
    return durationDays != null && hoursPerWeek != null;
  }
}

package com.interviewprep.plan;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewprep.node.entity.Topic;
import com.interviewprep.node.entity.Track;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class StudyPlanAllocatorTest {

  private final StudyPlanAllocator allocator = new StudyPlanAllocator();

  @Test
  void legacyTrackWithNullTimelineReturnsNullAllocationsWhilePreservingDagOwner() {
    Track legacy = new Track(1L, "backend SDE II", "mid", null, null, null);
    Topic root = topic(1L, legacy, "Databases", true, true, 0, 6, null);
    Topic child = topic(2L, legacy, "Sharding", true, false, 0, 5, 1L);

    TrackPlan plan = allocator.allocate(legacy, List.of(root, child));

    assertThat(plan.hasStudyPlan()).isFalse();
    assertThat(plan.durationDays()).isNull();
    assertThat(plan.hoursPerWeek()).isNull();
    assertThat(plan.targetMinutes()).isNull();
    assertThat(plan.plannedMinutes()).isNull();

    TopicAllocation rootAlloc = plan.forTopic(1L);
    assertThat(rootAlloc.allocatedMinutes()).isNull();
    assertThat(rootAlloc.startDay()).isNull();

    TopicAllocation childAlloc = plan.forTopic(2L);
    assertThat(childAlloc.allocatedMinutes()).isNull();
    assertThat(childAlloc.budgetOwnerTopicId()).isEqualTo(1L);
    assertThat(childAlloc.budgetOwnerLabel()).isEqualTo("Databases");
  }

  @Test
  void rootBudgetsSumExactlyToTargetMinutesAndScaleByWeight() {
    Track track = new Track(1L, "SDE II", "mid", null, 28, 10); // 40h = 2400m
    Topic dsa = topic(1L, track, "Data Structures", true, true, 0, 10, null);
    Topic sys = topic(2L, track, "System Design", true, true, 1, 6, null);
    Topic behavioral = topic(3L, track, "Behavioral", true, true, 2, 4, null);

    TrackPlan plan = allocator.allocate(track, List.of(dsa, sys, behavioral));

    assertThat(plan.hasStudyPlan()).isTrue();
    assertThat(plan.targetMinutes()).isEqualTo(2400);
    assertThat(plan.plannedMinutes()).isEqualTo(2400);

    int dsaMin = plan.forTopic(1L).allocatedMinutes();
    int sysMin = plan.forTopic(2L).allocatedMinutes();
    int behMin = plan.forTopic(3L).allocatedMinutes();
    assertThat(dsaMin + sysMin + behMin).isEqualTo(2400);
    assertThat(dsaMin).isGreaterThan(sysMin);
    assertThat(sysMin).isGreaterThan(behMin);

    // Contiguous 1-indexed day windows covering [1, 28].
    assertThat(plan.forTopic(1L).startDay()).isEqualTo(1);
    assertThat(plan.forTopic(3L).endDay()).isEqualTo(28);
    assertThat(plan.forTopic(2L).startDay()).isGreaterThanOrEqualTo(plan.forTopic(1L).endDay());
  }

  @Test
  void parentBudgetSplitsIntoCorePreferredAndOptionalWithPlusMinusTenPercentTolerance() {
    Track track = new Track(1L, "SDE II", "mid", null, 7, 5); // 5h = 300m
    Topic root = topic(1L, track, "System Design", true, true, 0, 10, null);
    // 3 high-weight core children (sum=20 -> weighted 60) + 1 optional child (w=2 -> weighted 2)
    // Natural corePool = 300m, optionalPool = 0, but +10% tolerance (maxAllowed=330) accommodates
    // the optional child at 30m so parent effective time adjusts to 330m (+10%).
    Topic c1 = topic(2L, track, "Caching", true, false, 0, 8, 1L);
    Topic c2 = topic(3L, track, "Sharding", true, false, 1, 7, 1L);
    Topic c3 = topic(4L, track, "Replication", true, false, 2, 5, 1L);
    Topic opt = topic(5L, track, "Consistent Hashing Proofs", false, false, 3, 2, 1L);

    TrackPlan plan = allocator.allocate(track, List.of(root, c1, c2, c3, opt));

    TopicAllocation rootAlloc = plan.forTopic(1L);
    int c1Min = plan.forTopic(2L).allocatedMinutes();
    int c2Min = plan.forTopic(3L).allocatedMinutes();
    int c3Min = plan.forTopic(4L).allocatedMinutes();
    int optMin = plan.forTopic(5L).allocatedMinutes();

    // Composite conservation: parent effective time == sum of owned children.
    assertThat(rootAlloc.originalAllocatedMinutes()).isEqualTo(300);
    assertThat(rootAlloc.allocatedMinutes()).isEqualTo(c1Min + c2Min + c3Min + optMin);
    assertThat(rootAlloc.allocatedMinutes()).isBetween(270, 330);
    // Core gets the dominant preference share (>= 70%).
    assertThat(c1Min + c2Min + c3Min).isGreaterThanOrEqualTo(300);
    assertThat(optMin).isEqualTo(30);
  }

  @Test
  void tightBudgetDefersOptionalChildrenToZeroAndLeavesDayWindowNull() {
    Track track = new Track(1L, "crunch", "senior", null, 7, 2); // 2h = 120m
    Topic root = topic(1L, track, "Databases", true, true, 0, 8, null);
    Topic c1 = topic(2L, track, "Indexing", true, false, 0, 5, 1L);
    Topic c2 = topic(3L, track, "Transactions", true, false, 1, 5, 1L);
    Topic opt = topic(4L, track, "Columnar Storage", false, false, 2, 5, 1L);

    TrackPlan plan = allocator.allocate(track, List.of(root, c1, c2, opt));

    // maxAllowed = 132 < 2*60 + 1*30 = 150 -> optional deferred to 0m.
    assertThat(plan.forTopic(4L).allocatedMinutes()).isZero();
    assertThat(plan.forTopic(4L).startDay()).isNull();
    assertThat(plan.forTopic(4L).endDay()).isNull();
    assertThat(plan.forTopic(2L).allocatedMinutes()).isEqualTo(60);
    assertThat(plan.forTopic(3L).allocatedMinutes()).isEqualTo(60);
    assertThat(plan.forTopic(1L).allocatedMinutes()).isEqualTo(120);
  }

  @Test
  void dagSharedTopicIsOnlyBudgetedUnderItsOwner() {
    Track track = new Track(1L, "SDE II", "mid", null, 14, 10); // 20h = 1200m
    Topic databases = topic(1L, track, "Databases", true, true, 0, 5, null);
    Topic systemDesign = topic(2L, track, "System Design", true, true, 1, 5, null);

    // Sharding is owned by Databases (id 1), not System Design (id 2), even though in the DAG
    // System Design will also have an edge pointing to Sharding.
    Topic indexing = topic(3L, track, "Indexing", true, false, 0, 5, 1L);
    Topic sharding = topic(4L, track, "Sharding", true, false, 1, 5, 1L);
    Topic caching = topic(5L, track, "Caching", true, false, 0, 5, 2L);

    TrackPlan plan =
        allocator.allocate(track, List.of(databases, systemDesign, indexing, sharding, caching));

    assertThat(plan.plannedMinutes()).isEqualTo(1200);
    assertThat(plan.forTopic(1L).allocatedMinutes())
        .isEqualTo(plan.forTopic(3L).allocatedMinutes() + plan.forTopic(4L).allocatedMinutes());
    assertThat(plan.forTopic(2L).allocatedMinutes())
        .isEqualTo(plan.forTopic(5L).allocatedMinutes());
    assertThat(plan.forTopic(4L).budgetOwnerTopicId()).isEqualTo(1L);
    assertThat(plan.forTopic(4L).budgetOwnerLabel()).isEqualTo("Databases");
  }

  @Test
  void cycleInBudgetOwnershipDoesNotInfiniteLoop() {
    Track track = new Track(1L, "cycle", "mid", null, 7, 4); // 4h = 240m
    Topic root = topic(1L, track, "Root", true, true, 0, 5, null);
    Topic a = topic(2L, track, "A", true, false, 0, 5, 1L);
    Topic b = topic(3L, track, "B", true, false, 0, 5, 2L);
    // Corrupt back-reference where A claims B as owner while B claims A.
    ReflectionTestUtils.setField(a, "budgetOwnerTopicId", 3L);

    TrackPlan plan = allocator.allocate(track, List.of(root, a, b));

    assertThat(plan.plannedMinutes()).isEqualTo(240);
    assertThat(plan.forTopic(1L).allocatedMinutes()).isEqualTo(240);
  }

  private static Topic topic(
      Long id,
      Track track,
      String label,
      boolean isCore,
      boolean isRoot,
      int position,
      int weight,
      Long ownerId) {
    Topic topic =
        new Topic(track, label, label.toLowerCase(), isCore, isRoot, position, weight, ownerId);
    ReflectionTestUtils.setField(topic, "id", id);
    return topic;
  }
}

package com.interviewprep.plan;

import com.interviewprep.node.entity.Topic;
import com.interviewprep.node.entity.Track;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Pure, stateless Composite top-down study-time allocator.
 *
 * <p>Given a {@link Track} and its {@link Topic} nodes, splits the track's total budget across root
 * topics by relative weight, then recursively splits each parent's budget across the children it
 * owns ({@code child.budgetOwnerTopicId == parent.id}). Secondary DAG references reuse a topic
 * without owning its budget, so study hours are never double-counted.
 *
 * <p>When a parent has both core and optional children, Stage 1 divides the parent's budget between
 * core and optional buckets with preference given to core, and Stage 2 distributes each bucket
 * across its children in clean time blocks while allowing the parent's effective sum to adjust
 * within {@code ±10%} of its original allocation.
 */
@Component
public class StudyPlanAllocator {

  private static final int MIN_WEIGHT = 1;
  private static final int MAX_WEIGHT = 10;
  private static final int DEFAULT_WEIGHT = 5;
  private static final int MIN_TRACK_MINUTES = 60;
  private static final int MIN_CORE_MINUTES_FOR_SPLIT = 60;
  private static final int MIN_OPTIONAL_MINUTES = 30;
  private static final double CORE_WEIGHT_MULTIPLIER = 3.0;
  private static final double MIN_CORE_SHARE = 0.70;
  private static final double PARENT_TOLERANCE = 0.10;

  private static final Comparator<Topic> TOPIC_ORDER =
      Comparator.comparingInt(Topic::getPosition).thenComparing(Topic::getId);

  public static int clampWeight(int raw) {
    if (raw <= 0) {
      return DEFAULT_WEIGHT;
    }
    return Math.min(MAX_WEIGHT, Math.max(MIN_WEIGHT, raw));
  }

  public static Integer targetMinutes(Integer durationDays, Integer hoursPerWeek) {
    if (durationDays == null || hoursPerWeek == null) {
      return null;
    }
    long raw = Math.round((durationDays / 7.0) * hoursPerWeek * 60.0);
    return Math.max(MIN_TRACK_MINUTES, (int) (Math.round(raw / 30.0) * 30));
  }

  public TrackPlan allocate(Track track, List<Topic> allTopics) {
    Map<Long, Topic> topicsById = new HashMap<>(allTopics.size());
    for (Topic topic : allTopics) {
      topicsById.put(topic.getId(), topic);
    }

    if (!track.hasStudyPlan()) {
      Map<Long, TopicAllocation> legacyAllocations = new LinkedHashMap<>(allTopics.size());
      for (Topic topic : allTopics) {
        Long ownerId = topic.getBudgetOwnerTopicId();
        Topic owner = ownerId != null ? topicsById.get(ownerId) : null;
        legacyAllocations.put(
            topic.getId(),
            new TopicAllocation(
                topic.getId(),
                null,
                null,
                null,
                null,
                ownerId,
                owner != null ? owner.getLabel() : null));
      }
      return new TrackPlan(null, null, null, null, legacyAllocations);
    }

    int durationDays = track.getDurationDays();
    int hoursPerWeek = track.getHoursPerWeek();
    int targetMinutes = targetMinutes(durationDays, hoursPerWeek);

    List<Topic> roots = new ArrayList<>();
    Map<Long, List<Topic>> ownedChildrenByParent = new HashMap<>();
    for (Topic topic : allTopics) {
      if (topic.isRoot()) {
        roots.add(topic);
      } else if (topic.getBudgetOwnerTopicId() != null) {
        ownedChildrenByParent
            .computeIfAbsent(topic.getBudgetOwnerTopicId(), ignored -> new ArrayList<>())
            .add(topic);
      }
    }
    roots.sort(TOPIC_ORDER);
    for (List<Topic> children : ownedChildrenByParent.values()) {
      children.sort(TOPIC_ORDER);
    }

    Map<Long, MutableAllocation> computed = new LinkedHashMap<>(allTopics.size());
    if (!roots.isEmpty()) {
      int rootUnit = chooseRootUnit(targetMinutes, roots.size());
      int[] rootSeeds = distributeExact(targetMinutes, roots, rootUnit);
      Set<Long> pathVisited = new HashSet<>();
      for (int i = 0; i < roots.size(); i++) {
        allocateSubtree(roots.get(i), rootSeeds[i], ownedChildrenByParent, computed, pathVisited);
      }
    }

    // Any orphaned non-root topics whose owner isn't in the root tree get 0 min cleanly.
    for (Topic topic : allTopics) {
      computed.computeIfAbsent(topic.getId(), ignored -> new MutableAllocation(0, 0));
    }

    int plannedMinutes = 0;
    for (Topic root : roots) {
      plannedMinutes += computed.get(root.getId()).effectiveMinutes;
    }

    // Pass 2: assign contiguous 1-indexed [startDay, endDay] windows across roots and owned trees.
    Map<Long, DayWindow> windows = new HashMap<>(allTopics.size());
    double cursor = 0.0;
    Set<Long> windowVisited = new HashSet<>();
    for (Topic root : roots) {
      int mins = computed.get(root.getId()).effectiveMinutes;
      assignWindows(
          root,
          cursor,
          mins,
          plannedMinutes,
          durationDays,
          ownedChildrenByParent,
          computed,
          windows,
          windowVisited);
      cursor += mins;
    }

    Map<Long, TopicAllocation> allocationsByTopicId = new LinkedHashMap<>(allTopics.size());
    for (Topic topic : allTopics) {
      MutableAllocation alloc = computed.get(topic.getId());
      DayWindow window = windows.get(topic.getId());
      Long ownerId = topic.getBudgetOwnerTopicId();
      Topic owner = ownerId != null ? topicsById.get(ownerId) : null;
      allocationsByTopicId.put(
          topic.getId(),
          new TopicAllocation(
              topic.getId(),
              alloc.effectiveMinutes,
              alloc.originalMinutes,
              window != null ? window.startDay : null,
              window != null ? window.endDay : null,
              ownerId,
              owner != null ? owner.getLabel() : null));
    }

    return new TrackPlan(
        durationDays, hoursPerWeek, targetMinutes, plannedMinutes, allocationsByTopicId);
  }

  private int allocateSubtree(
      Topic node,
      int originalMinutes,
      Map<Long, List<Topic>> ownedChildrenByParent,
      Map<Long, MutableAllocation> computed,
      Set<Long> pathVisited) {
    int safeOriginal = Math.max(0, originalMinutes);
    if (!pathVisited.add(node.getId())) {
      return computed.getOrDefault(node.getId(), new MutableAllocation(0, 0)).effectiveMinutes;
    }
    try {
      List<Topic> rawChildren = ownedChildrenByParent.getOrDefault(node.getId(), List.of());
      List<Topic> ownedChildren = new ArrayList<>(rawChildren.size());
      for (Topic child : rawChildren) {
        if (!pathVisited.contains(child.getId())) {
          ownedChildren.add(child);
        }
      }

      if (ownedChildren.isEmpty()) {
        computed.put(node.getId(), new MutableAllocation(safeOriginal, safeOriginal));
        return safeOriginal;
      }

      if (safeOriginal == 0) {
        for (Topic child : ownedChildren) {
          allocateSubtree(child, 0, ownedChildrenByParent, computed, pathVisited);
        }
        computed.put(node.getId(), new MutableAllocation(0, 0));
        return 0;
      }

      int[] childSeeds = splitParentWithCoreOptionalAndTolerance(safeOriginal, ownedChildren);
      int effectiveSum = 0;
      for (int i = 0; i < ownedChildren.size(); i++) {
        effectiveSum +=
            allocateSubtree(
                ownedChildren.get(i), childSeeds[i], ownedChildrenByParent, computed, pathVisited);
      }

      computed.put(node.getId(), new MutableAllocation(safeOriginal, effectiveSum));
      return effectiveSum;
    } finally {
      pathVisited.remove(node.getId());
    }
  }

  private int[] splitParentWithCoreOptionalAndTolerance(
      int originalMinutes, List<Topic> ownedChildren) {
    List<Integer> coreIndices = new ArrayList<>();
    List<Integer> optionalIndices = new ArrayList<>();
    for (int i = 0; i < ownedChildren.size(); i++) {
      if (ownedChildren.get(i).isCore()) {
        coreIndices.add(i);
      } else {
        optionalIndices.add(i);
      }
    }

    int unit = chooseChildUnit(originalMinutes, Math.max(1, coreIndices.size()));
    int minAllowed = (int) Math.floor(originalMinutes * (1.0 - PARENT_TOLERANCE));
    int maxAllowed = (int) Math.ceil(originalMinutes * (1.0 + PARENT_TOLERANCE));

    // Stage 1: Split parent's original budget into corePool & optionalPool, preferring core.
    int corePool;
    int optionalPool;
    if (optionalIndices.isEmpty()) {
      corePool = originalMinutes;
      optionalPool = 0;
    } else if (coreIndices.isEmpty()) {
      corePool = 0;
      optionalPool = originalMinutes;
    } else {
      int minFeasible =
          coreIndices.size() * MIN_CORE_MINUTES_FOR_SPLIT
              + optionalIndices.size() * MIN_OPTIONAL_MINUTES;
      if (maxAllowed < minFeasible) {
        corePool = originalMinutes;
        optionalPool = 0;
      } else {
        double coreWeighted = CORE_WEIGHT_MULTIPLIER * sumWeights(ownedChildren, coreIndices);
        double optWeighted = sumWeights(ownedChildren, optionalIndices);
        double coreShare = Math.max(MIN_CORE_SHARE, coreWeighted / (coreWeighted + optWeighted));
        corePool = (int) (Math.round((originalMinutes * coreShare) / unit) * unit);
        corePool = Math.max(coreIndices.size() * unit, corePool);
        optionalPool = Math.max(0, originalMinutes - corePool);

        int minOptionalTotal = optionalIndices.size() * MIN_OPTIONAL_MINUTES;
        if (optionalPool < minOptionalTotal) {
          if (corePool + minOptionalTotal <= maxAllowed) {
            optionalPool = minOptionalTotal;
          } else {
            corePool = originalMinutes;
            optionalPool = 0;
          }
        }
      }
    }

    // Stage 2: Distribute each pool across its children in clean blocks.
    int[] allocations = new int[ownedChildren.size()];
    if (!coreIndices.isEmpty() && corePool > 0) {
      distributeBucket(corePool, ownedChildren, coreIndices, unit, unit, allocations);
    }
    if (!optionalIndices.isEmpty() && optionalPool > 0) {
      int optFloor = optionalPool >= optionalIndices.size() * MIN_OPTIONAL_MINUTES ? 30 : unit;
      distributeBucket(optionalPool, ownedChildren, optionalIndices, unit, optFloor, allocations);
    }

    // Enforce the parent's ±10% tolerance bounds cleanly.
    clampToParentTolerance(
        allocations, ownedChildren, coreIndices, optionalIndices, unit, minAllowed, maxAllowed);
    return allocations;
  }

  private void distributeBucket(
      int poolMinutes,
      List<Topic> ownedChildren,
      List<Integer> bucketIndices,
      int unit,
      int minFloor,
      int[] allocations) {
    List<Topic> subset = new ArrayList<>(bucketIndices.size());
    for (int idx : bucketIndices) {
      subset.add(ownedChildren.get(idx));
    }

    // If pool can support the floor for every item, guarantee floor first and split remainder.
    int count = subset.size();
    if (minFloor > 0 && poolMinutes >= count * minFloor) {
      int remaining = poolMinutes - count * minFloor;
      int[] extras = distributeExact(remaining, subset, unit);
      for (int i = 0; i < count; i++) {
        allocations[bucketIndices.get(i)] = minFloor + extras[i];
      }
      return;
    }

    int[] parts = distributeExact(poolMinutes, subset, unit);
    for (int i = 0; i < count; i++) {
      allocations[bucketIndices.get(i)] = parts[i];
    }
  }

  private void clampToParentTolerance(
      int[] allocations,
      List<Topic> ownedChildren,
      List<Integer> coreIndices,
      List<Integer> optionalIndices,
      int unit,
      int minAllowed,
      int maxAllowed) {
    int sum = sumArray(allocations);

    while (sum > maxAllowed) {
      int excess = sum - maxAllowed;
      int preferredStep = (sum - unit >= minAllowed) ? unit : excess;
      int targetIdx =
          pickDecrementIndex(allocations, ownedChildren, coreIndices, optionalIndices, unit);
      if (targetIdx < 0) {
        break;
      }
      int maxReducible =
          maxReducibleAmount(
              allocations[targetIdx],
              ownedChildren.get(targetIdx).isCore(),
              optionalIndices,
              unit,
              allocations);
      int delta = Math.min(preferredStep, maxReducible);
      if (delta <= 0) {
        delta = Math.min(excess, allocations[targetIdx]);
      }
      allocations[targetIdx] -= delta;
      sum -= delta;
    }

    while (sum < minAllowed) {
      int deficit = minAllowed - sum;
      int step = (sum + unit <= maxAllowed) ? unit : deficit;
      int targetIdx =
          pickHighestWeightIndex(
              ownedChildren, coreIndices.isEmpty() ? optionalIndices : coreIndices);
      if (targetIdx < 0) {
        break;
      }
      allocations[targetIdx] += step;
      sum += step;
    }
  }

  private int pickDecrementIndex(
      int[] allocations,
      List<Topic> ownedChildren,
      List<Integer> coreIndices,
      List<Integer> optionalIndices,
      int unit) {
    // 1. Optional above 30m (largest first, lowest weight ties)
    int bestOptAbove30 = -1;
    for (int idx : optionalIndices) {
      if (allocations[idx] > MIN_OPTIONAL_MINUTES
          && (bestOptAbove30 < 0 || allocations[idx] > allocations[bestOptAbove30])) {
        bestOptAbove30 = idx;
      }
    }
    if (bestOptAbove30 >= 0) {
      return bestOptAbove30;
    }

    // 2. Any optional > 0 (deferring optional to preserve core + tolerance)
    int bestOpt = -1;
    for (int idx : optionalIndices) {
      if (allocations[idx] > 0 && (bestOpt < 0 || allocations[idx] > allocations[bestOpt])) {
        bestOpt = idx;
      }
    }
    if (bestOpt >= 0) {
      return bestOpt;
    }

    // 3. Core above unit (largest first)
    int bestCoreAboveUnit = -1;
    for (int idx : coreIndices) {
      if (allocations[idx] > unit
          && (bestCoreAboveUnit < 0 || allocations[idx] > allocations[bestCoreAboveUnit])) {
        bestCoreAboveUnit = idx;
      }
    }
    if (bestCoreAboveUnit >= 0) {
      return bestCoreAboveUnit;
    }

    // 4. Fallback: largest positive allocation
    int largest = -1;
    for (int i = 0; i < allocations.length; i++) {
      if (allocations[i] > 0 && (largest < 0 || allocations[i] > allocations[largest])) {
        largest = i;
      }
    }
    return largest;
  }

  private int maxReducibleAmount(
      int currentVal, boolean isCore, List<Integer> optionalIndices, int unit, int[] allocations) {
    if (!isCore) {
      return currentVal > MIN_OPTIONAL_MINUTES ? currentVal - MIN_OPTIONAL_MINUTES : currentVal;
    }
    boolean anyOptionalPositive = false;
    for (int optIdx : optionalIndices) {
      if (allocations[optIdx] > 0) {
        anyOptionalPositive = true;
        break;
      }
    }
    if (!anyOptionalPositive && currentVal > unit) {
      return currentVal - unit;
    }
    return currentVal;
  }

  private int pickHighestWeightIndex(List<Topic> ownedChildren, List<Integer> indices) {
    int bestIdx = -1;
    int bestWeight = -1;
    for (int idx : indices) {
      int w = clampWeight(ownedChildren.get(idx).getWeight());
      if (w > bestWeight) {
        bestWeight = w;
        bestIdx = idx;
      }
    }
    return bestIdx;
  }

  /**
   * Distributes {@code totalMinutes} across {@code topics} proportionally to {@code clampWeight}
   * using the Largest Remainder Method in multiples of {@code unit}. Guarantees exact conservation:
   * {@code sum(result) == totalMinutes}.
   */
  private int[] distributeExact(int totalMinutes, List<Topic> topics, int unit) {
    int n = topics.size();
    int[] result = new int[n];
    if (n == 0 || totalMinutes <= 0) {
      return result;
    }

    int safeUnit = Math.max(1, unit);
    int totalUnits = totalMinutes / safeUnit;
    int remainderMinutes = totalMinutes % safeUnit;

    double weightSum = 0.0;
    int[] weights = new int[n];
    for (int i = 0; i < n; i++) {
      weights[i] = clampWeight(topics.get(i).getWeight());
      weightSum += weights[i];
    }

    double[] remainders = new double[n];
    int assignedUnits = 0;
    for (int i = 0; i < n; i++) {
      double quota = (totalUnits * (double) weights[i]) / weightSum;
      int baseUnits = (int) Math.floor(quota);
      result[i] = baseUnits * safeUnit;
      assignedUnits += baseUnits;
      remainders[i] = quota - baseUnits;
    }

    int leftoverUnits = totalUnits - assignedUnits;
    List<Integer> order = new ArrayList<>(n);
    for (int i = 0; i < n; i++) {
      order.add(i);
    }
    order.sort(
        (a, b) -> {
          int cmp = Double.compare(remainders[b], remainders[a]);
          if (cmp != 0) {
            return cmp;
          }
          int wCmp = Integer.compare(weights[b], weights[a]);
          if (wCmp != 0) {
            return wCmp;
          }
          return Integer.compare(a, b);
        });

    for (int i = 0; i < leftoverUnits; i++) {
      result[order.get(i % n)] += safeUnit;
    }

    if (remainderMinutes > 0) {
      int topWeightIdx = 0;
      for (int i = 1; i < n; i++) {
        if (weights[i] > weights[topWeightIdx]) {
          topWeightIdx = i;
        }
      }
      result[topWeightIdx] += remainderMinutes;
    }

    return result;
  }

  private void assignWindows(
      Topic node,
      double startCursor,
      int nodeMinutes,
      int plannedMinutes,
      int durationDays,
      Map<Long, List<Topic>> ownedChildrenByParent,
      Map<Long, MutableAllocation> computed,
      Map<Long, DayWindow> windows,
      Set<Long> visited) {
    if (!visited.add(node.getId())) {
      return;
    }
    try {
      if (nodeMinutes <= 0 || plannedMinutes <= 0) {
        windows.put(node.getId(), null);
      } else {
        int startDay = toStartDay(startCursor, plannedMinutes, durationDays);
        int endDay =
            Math.max(startDay, toEndDay(startCursor + nodeMinutes, plannedMinutes, durationDays));
        windows.put(node.getId(), new DayWindow(startDay, endDay));
      }

      List<Topic> children = ownedChildrenByParent.getOrDefault(node.getId(), List.of());
      double childCursor = startCursor;
      for (Topic child : children) {
        if (visited.contains(child.getId())) {
          continue;
        }
        int childMinutes = computed.get(child.getId()).effectiveMinutes;
        assignWindows(
            child,
            childCursor,
            childMinutes,
            plannedMinutes,
            durationDays,
            ownedChildrenByParent,
            computed,
            windows,
            visited);
        childCursor += childMinutes;
      }
    } finally {
      visited.remove(node.getId());
    }
  }

  private static int toStartDay(double startCursor, int plannedMinutes, int durationDays) {
    int day = (int) Math.floor((startCursor / plannedMinutes) * durationDays) + 1;
    return Math.min(durationDays, Math.max(1, day));
  }

  private static int toEndDay(double endCursor, int plannedMinutes, int durationDays) {
    int day = (int) Math.ceil((endCursor / plannedMinutes) * durationDays);
    return Math.min(durationDays, Math.max(1, day));
  }

  private static int chooseRootUnit(int totalMinutes, int count) {
    if (totalMinutes >= count * 60) {
      return 30;
    }
    if (totalMinutes >= count * 30) {
      return 15;
    }
    if (totalMinutes >= count * 5) {
      return 5;
    }
    return 1;
  }

  private static int chooseChildUnit(int parentMinutes, int coreCount) {
    if (parentMinutes >= coreCount * 60) {
      return 30;
    }
    if (parentMinutes >= coreCount * 30) {
      return 15;
    }
    if (parentMinutes >= coreCount * 5) {
      return 5;
    }
    return 1;
  }

  private static int sumWeights(List<Topic> topics, List<Integer> indices) {
    int sum = 0;
    for (int idx : indices) {
      sum += clampWeight(topics.get(idx).getWeight());
    }
    return sum;
  }

  private static int sumArray(int[] arr) {
    int sum = 0;
    for (int v : arr) {
      sum += v;
    }
    return sum;
  }

  private static final class MutableAllocation {
    final int originalMinutes;
    final int effectiveMinutes;

    MutableAllocation(int originalMinutes, int effectiveMinutes) {
      this.originalMinutes = originalMinutes;
      this.effectiveMinutes = effectiveMinutes;
    }
  }

  private record DayWindow(int startDay, int endDay) {}
}

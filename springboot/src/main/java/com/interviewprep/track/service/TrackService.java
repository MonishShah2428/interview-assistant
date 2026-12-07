package com.interviewprep.track.service;

import com.interviewprep.node.entity.EnrichmentJob;
import com.interviewprep.node.entity.Topic;
import com.interviewprep.node.entity.TopicEdge;
import com.interviewprep.node.entity.Track;
import com.interviewprep.node.entity.TrackType;
import com.interviewprep.node.repository.EnrichmentJobRepository;
import com.interviewprep.node.repository.TopicEdgeRepository;
import com.interviewprep.node.repository.TopicRepository;
import com.interviewprep.node.repository.TrackRepository;
import com.interviewprep.node.service.llm.LabelNormalizer;
import com.interviewprep.plan.StudyPlanAllocator;
import com.interviewprep.plan.TopicAllocation;
import com.interviewprep.plan.TrackPlan;
import com.interviewprep.track.service.dto.TopicNodeView;
import com.interviewprep.track.service.dto.TrackSummaryView;
import com.interviewprep.track.service.dto.TrackView;
import com.interviewprep.track.service.llm.DecomposedTopic;
import com.interviewprep.track.service.llm.LearningTrackDecomposer;
import com.interviewprep.track.service.llm.TrackDecomposer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Track creation. No {@code @Transactional} — same reasoning as {@code ExpansionService}: the
 * decomposer is an LLM call and must never run while holding a DB connection open, so every
 * boundary is explicit via {@link #requiredTemplate}.
 *
 * <p>Roots are containers you expand through, not topics you study from — this service deliberately
 * does no expansion and no enrichment enqueue for them. Easy to accidentally reintroduce since
 * {@link #createRoots} looks so close to {@code ExpansionService#resolveTopicWithResources}; don't.
 */
@Service
public class TrackService {

  // No auth yet — single-user until real auth exists.
  private static final Long PLACEHOLDER_USER_ID = 1L;
  private static final Comparator<Topic> CHILD_ORDER =
      Comparator.comparingInt(Topic::getPosition).thenComparing(Topic::getId);

  private final TrackRepository trackRepository;
  private final TopicRepository topicRepository;
  private final TopicEdgeRepository topicEdgeRepository;
  private final EnrichmentJobRepository enrichmentJobRepository;
  private final TrackDecomposer trackDecomposer;
  private final LearningTrackDecomposer learningTrackDecomposer;
  private final LabelNormalizer labelNormalizer;
  private final StudyPlanAllocator studyPlanAllocator;
  private final TransactionTemplate requiredTemplate;

  TrackService(
      TrackRepository trackRepository,
      TopicRepository topicRepository,
      TopicEdgeRepository topicEdgeRepository,
      EnrichmentJobRepository enrichmentJobRepository,
      TrackDecomposer trackDecomposer,
      LearningTrackDecomposer learningTrackDecomposer,
      LabelNormalizer labelNormalizer,
      StudyPlanAllocator studyPlanAllocator,
      PlatformTransactionManager transactionManager) {
    this.trackRepository = trackRepository;
    this.topicRepository = topicRepository;
    this.topicEdgeRepository = topicEdgeRepository;
    this.enrichmentJobRepository = enrichmentJobRepository;
    this.trackDecomposer = trackDecomposer;
    this.learningTrackDecomposer = learningTrackDecomposer;
    this.labelNormalizer = labelNormalizer;
    this.studyPlanAllocator = studyPlanAllocator;
    this.requiredTemplate = new TransactionTemplate(transactionManager);
  }

  public TrackView createTrack(String goal, String level) {
    return createTrack(goal, level, null, null, null);
  }

  public TrackView createTrack(
      String goal, String level, Integer durationDays, Integer hoursPerWeek) {
    return createTrack(goal, level, null, durationDays, hoursPerWeek);
  }

  public TrackView createTrack(
      String goal, String level, TrackType type, Integer durationDays, Integer hoursPerWeek) {
    TrackType resolvedType = type != null ? type : TrackType.interview;
    int resolvedDays = durationDays != null ? durationDays : Track.DEFAULT_DURATION_DAYS;
    int resolvedHours = hoursPerWeek != null ? hoursPerWeek : Track.DEFAULT_HOURS_PER_WEEK;

    Track track =
        requiredTemplate.execute(
            status ->
                trackRepository.saveAndFlush(
                    new Track(
                        PLACEHOLDER_USER_ID,
                        goal,
                        level,
                        resolvedType,
                        null,
                        resolvedDays,
                        resolvedHours)));

    int totalHours =
        Math.max(1, StudyPlanAllocator.targetMinutes(resolvedDays, resolvedHours) / 60);
    List<DecomposedTopic> proposals = // no transaction open
        switch (resolvedType) {
          case interview ->
              trackDecomposer.decompose(goal, level, resolvedDays, resolvedHours, totalHours);
          case learning ->
              learningTrackDecomposer.decompose(
                  goal, level, resolvedDays, resolvedHours, totalHours);
        };

    List<Topic> roots = requiredTemplate.execute(status -> createRoots(track, proposals));
    TrackPlan plan = studyPlanAllocator.allocate(track, roots);

    return toTrackView(track, roots, plan);
  }

  /** Rescales a track's study plan budget deterministically with no LLM call. */
  public TrackView updateBudget(Long trackId, int durationDays, int hoursPerWeek) {
    return requiredTemplate.execute(
        status -> {
          int updated = trackRepository.updateBudget(trackId, durationDays, hoursPerWeek);
          if (updated == 0) {
            throw new NoSuchElementException("track not found: " + trackId);
          }
          return buildTrackView(trackId);
        });
  }

  /** Every track the (placeholder) user owns, newest first. */
  public List<TrackSummaryView> listTracks() {
    return requiredTemplate.execute(
        status ->
            trackRepository.findByUserIdOrderByCreatedAtDesc(PLACEHOLDER_USER_ID).stream()
                .map(
                    t ->
                        new TrackSummaryView(
                            t.getId(),
                            t.getGoal(),
                            t.getLevel(),
                            t.getType(),
                            t.getDurationDays(),
                            t.getHoursPerWeek(),
                            StudyPlanAllocator.targetMinutes(
                                t.getDurationDays(), t.getHoursPerWeek()),
                            t.getCreatedAt()))
                .toList());
  }

  /**
   * Reads a track's full topic tree back, recursively — the DAG's own point is that a topic can
   * legitimately hang under several parents, so this materializes every path rather than a strict
   * single-parent tree.
   */
  public TrackView getTrack(Long trackId) {
    return requiredTemplate.execute(status -> buildTrackView(trackId));
  }

  private TrackView buildTrackView(Long trackId) {
    Track track =
        trackRepository
            .findById(trackId)
            .orElseThrow(() -> new NoSuchElementException("track not found: " + trackId));

    List<Topic> allTopics = topicRepository.findByTrackId(trackId);
    TrackPlan plan = studyPlanAllocator.allocate(track, allTopics);
    Map<Long, List<Topic>> childrenByParentId = groupChildrenByParent(allTopics);
    List<Topic> roots = topicRepository.findByTrackIdAndIsRootTrueOrderByPosition(trackId);

    List<TopicNodeView> rootViews =
        roots.stream()
            .map(root -> toTopicNodeView(root, null, childrenByParentId, plan, new HashSet<>()))
            .toList();
    boolean enrichmentQueued =
        enrichmentJobRepository.hasLiveJobForTrack(trackId, EnrichmentJob.MAX_ATTEMPTS);

    return new TrackView(
        track.getId(),
        track.getGoal(),
        track.getLevel(),
        track.getType(),
        plan.durationDays(),
        plan.hoursPerWeek(),
        plan.targetMinutes(),
        plan.plannedMinutes(),
        rootViews,
        enrichmentQueued);
  }

  private Map<Long, List<Topic>> groupChildrenByParent(List<Topic> allTopics) {
    Map<Long, Topic> topicsById = new HashMap<>();
    List<Long> topicIds = new ArrayList<>(allTopics.size());
    for (Topic topic : allTopics) {
      topicsById.put(topic.getId(), topic);
      topicIds.add(topic.getId());
    }

    Map<Long, List<Topic>> childrenByParentId = new HashMap<>();
    if (!topicIds.isEmpty()) {
      for (TopicEdge edge : topicEdgeRepository.findByIdParentTopicIdIn(topicIds)) {
        Topic child = topicsById.get(edge.getId().getChildTopicId());
        if (child != null) {
          childrenByParentId
              .computeIfAbsent(edge.getId().getParentTopicId(), key -> new ArrayList<>())
              .add(child);
        }
      }
      for (List<Topic> children : childrenByParentId.values()) {
        children.sort(CHILD_ORDER);
      }
    }
    return childrenByParentId;
  }

  // pathVisited tracks only the current path down from a root, not a global visited set — the same
  // topic reappearing under a different parent is the DAG working as intended, but a topic
  // reappearing on its own path (a genuine cycle: possible if an LLM proposes a "child" that
  // normalizes to an existing ancestor's label, which resolveTopicWithResources would reuse rather
  // than reject) must stop recursing instead of overflowing the stack.
  private TopicNodeView toTopicNodeView(
      Topic topic,
      Long parentId,
      Map<Long, List<Topic>> childrenByParentId,
      TrackPlan plan,
      Set<Long> pathVisited) {
    if (!pathVisited.add(topic.getId())) {
      return toTopicNodeView(topic, parentId, plan, List.of());
    }
    List<Topic> children = childrenByParentId.getOrDefault(topic.getId(), List.of());
    List<TopicNodeView> childViews =
        children.stream()
            .map(
                child ->
                    toTopicNodeView(
                        child, topic.getId(), childrenByParentId, plan, new HashSet<>(pathVisited)))
            .toList();
    return toTopicNodeView(topic, parentId, plan, childViews);
  }

  private List<Topic> createRoots(Track track, List<DecomposedTopic> proposals) {
    Map<String, DecomposedTopic> deduped = new LinkedHashMap<>();
    for (DecomposedTopic proposal : proposals) {
      deduped.putIfAbsent(labelNormalizer.normalize(proposal.label()), proposal);
    }
    List<Topic> roots = new ArrayList<>(deduped.size());
    int position = 0;
    for (Map.Entry<String, DecomposedTopic> entry : deduped.entrySet()) {
      roots.add(createRoot(track, entry.getValue(), entry.getKey(), position++));
    }
    return roots;
  }

  private Topic createRoot(
      Track track, DecomposedTopic proposal, String normalizedLabel, int position) {
    int weight = StudyPlanAllocator.clampWeight(proposal.weight());
    Topic created =
        new Topic(track, proposal.label(), normalizedLabel, true, true, position, weight, null);
    topicRepository.saveAndFlush(created); // force the constraint check now
    return created;
  }

  private TrackView toTrackView(Track track, List<Topic> roots, TrackPlan plan) {
    return new TrackView(
        track.getId(),
        track.getGoal(),
        track.getLevel(),
        track.getType(),
        plan.durationDays(),
        plan.hoursPerWeek(),
        plan.targetMinutes(),
        plan.plannedMinutes(),
        roots.stream().map(root -> toTopicNodeView(root, null, plan, List.of())).toList(),
        false);
  }

  private TopicNodeView toTopicNodeView(
      Topic topic, Long parentId, TrackPlan plan, List<TopicNodeView> children) {
    TopicAllocation alloc = plan.forTopic(topic.getId());
    boolean sharedReference =
        parentId != null && !Objects.equals(topic.getBudgetOwnerTopicId(), parentId);
    Integer allocatedMinutes =
        sharedReference ? (plan.hasStudyPlan() ? 0 : null) : alloc.allocatedMinutes();
    Integer originalAllocatedMinutes =
        sharedReference ? (plan.hasStudyPlan() ? 0 : null) : alloc.originalAllocatedMinutes();
    Integer startDay = sharedReference ? null : alloc.startDay();
    Integer endDay = sharedReference ? null : alloc.endDay();
    return new TopicNodeView(
        topic.getId(),
        topic.getLabel(),
        topic.isCore(),
        topic.getExpansionStatus(),
        topic.getEnrichmentStatus(),
        allocatedMinutes,
        originalAllocatedMinutes,
        startDay,
        endDay,
        sharedReference,
        alloc.budgetOwnerLabel(),
        children);
  }
}

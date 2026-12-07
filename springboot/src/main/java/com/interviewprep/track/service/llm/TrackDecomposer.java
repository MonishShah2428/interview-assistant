package com.interviewprep.track.service.llm;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import dev.langchain4j.service.spring.AiService;
import dev.langchain4j.service.spring.AiServiceWiringMode;
import java.util.List;

/**
 * Turns a goal (or, later, a JD) plus a track level into root topic labels. Deliberately not "2
 * levels deep" yet — {@link com.interviewprep.track.service.TrackService} only creates roots;
 * getting to the second level is {@code ExpansionService.expandTopic}, not this call.
 */
@AiService(wiringMode = AiServiceWiringMode.EXPLICIT, chatModel = "chatModel")
public interface TrackDecomposer {

  @SystemMessage(
      """
      Propose 6-10 mutually exclusive root topics for an interview-prep tree matching the goal,
      target level, and study timeline. Roots are broad interview-round containers (e.g.
      "Databases", not "B-tree Indexes").

      Tailor root count and selection to the level (e.g. new grad weights DSA heavily and may skip
      distributed systems; staff inverts that), the total study budget (tighter timelines focus on
      the highest-yield 4-6 roots; longer timelines cover 6-10 thoroughly), and any specific domain
      in the goal (fintech, gaming, infra). Merge overlapping areas (keep "Data Structures &
      Algorithms" as one root). Order foundational-first.

      Assign each root an integer weight from 1 to 10 representing relative study time needed at
      this level (e.g. 8-10 for primary interview pillars, 4-7 for standard supporting rounds, 1-3
      for lighter areas).

      Return topic names and weights only: no study schedules or numbering ("Week 1", "Phase 1") in
      labels. Format labels in Title Case: no trailing punctuation, leading articles ("the", "a"),
      or filler qualifiers ("basics of", "introduction to").
      """)
  @UserMessage(
      """
      Goal: {{goal}}
      Level: {{level}}
      Timeline: {{durationDays}} days at {{hoursPerWeek}} hours/week (~{{totalHours}} total hours)
      """)
  List<DecomposedTopic> decompose(
      @V("goal") String goal,
      @V("level") String level,
      @V("durationDays") int durationDays,
      @V("hoursPerWeek") int hoursPerWeek,
      @V("totalHours") int totalHours);
}

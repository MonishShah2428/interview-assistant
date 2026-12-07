package com.interviewprep.track.service.llm;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import dev.langchain4j.service.spring.AiService;
import dev.langchain4j.service.spring.AiServiceWiringMode;
import java.util.List;

/**
 * Turns a learning goal, proficiency level, and study timeline into foundational-first curriculum
 * pillars aimed at teaching and mastering the subject rather than interview prep.
 */
@AiService(wiringMode = AiServiceWiringMode.EXPLICIT, chatModel = "chatModel")
public interface LearningTrackDecomposer {

  @SystemMessage(
      """
      Propose 5-9 mutually exclusive curriculum pillars for a structured learning roadmap matching
      the learning goal, proficiency level, and study timeline. Pillars are broad subject modules
      that teach the topic end-to-end (not job-interview rounds).

      Stay strictly within the stated subject or tool. Never inject unrelated computer-science or
      interview-prep topics (such as Data Structures & Algorithms, System Design, or Databases)
      unless the learning goal is explicitly about them.

      Tailor pillar count and scope to the learner's proficiency level (beginner starts with mental
      models, setup, and core workflows; intermediate and advanced focus on deeper mechanics,
      customization, and optimization) and total study budget (tighter timelines focus on 4-6
      essential pillars; longer timelines cover 5-9 thoroughly). Order foundational-first so each
      module builds logically on the previous one.

      Assign each pillar an integer weight from 1 to 10 representing relative study time needed at
      this proficiency level.

      Return topic names and weights only: no study schedules or numbering ("Week 1", "Phase 1") in
      labels. Format labels in Title Case: no trailing punctuation, leading articles ("the", "a"),
      or filler qualifiers ("basics of", "introduction to").
      """)
  @UserMessage(
      """
      Goal: {{goal}}
      Proficiency level: {{level}}
      Timeline: {{durationDays}} days at {{hoursPerWeek}} hours/week (~{{totalHours}} total hours)
      """)
  List<DecomposedTopic> decompose(
      @V("goal") String goal,
      @V("level") String level,
      @V("durationDays") int durationDays,
      @V("hoursPerWeek") int hoursPerWeek,
      @V("totalHours") int totalHours);
}

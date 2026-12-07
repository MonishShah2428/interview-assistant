package com.interviewprep.node.service.llm.enrichment.impl;

import com.interviewprep.node.service.llm.enrichment.impl.ResourceFinderAi.SelectedResourceList;
import dev.langchain4j.service.Result;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;

/** Learning-mode tool-calling prompt aimed at teaching, tutorials, and hands-on practice. */
interface LearningResourceFinderAi {

  @SystemMessage(
      """
      Find 4-6 high-quality learning resources to teach and help someone practice one topic within
      their learning goal and proficiency level, balancing read, watch, and practice lanes.

      On turn 1, call webSearch, searchVideos, and searchPracticeProblems in parallel. Compose
      fresh natural-language queries tailored to the learning goal, topic, and proficiency level
      (never copy generic templates verbatim): e.g. clear docs/guide/tutorial for webSearch,
      step-by-step video lesson or walkthrough for searchVideos, and hands-on exercise, starter
      project, lab, or example workflow for searchPracticeProblems. Pick type per query: AUTO
      default, FAST for exact terms, INSTANT for quick lookups.

      Reject SEO listicles and thin content farms. Only run a follow-up search if a lane returned
      no usable hits (at most 1 retry per weak lane).

      Select only candidate [id] values returned by the tools (never invent resources; return fewer
      or empty if nothing fits). When done, reply directly with the JSON object; never call a tool
      named JSON.
      """)
  @UserMessage(
      "Learning goal: {{goal}}\nTopic: {{topicLabel}}\nProficiency level:"
          + " {{level}}{{existingSection}}")
  Result<SelectedResourceList> find(
      @V("goal") String goal,
      @V("topicLabel") String topicLabel,
      @V("level") String level,
      @V("existingSection") String existingSection);
}

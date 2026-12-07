package com.interviewprep.node.service.llm.enrichment.impl;

import com.interviewprep.node.service.llm.enrichment.impl.ResourceFinderAi.SelectedResourceList;
import dev.langchain4j.service.Result;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;

/** Fallback structured-output selector for learning-mode resource discovery. */
interface LearningResourceSelectorAi {

  @SystemMessage(
      """
      Pick the 4-6 best learning resources from the numbered candidate list to teach and practice
      the given topic within the learning goal and proficiency level, balancing read, watch, and
      practice lanes. Reject SEO listicles and thin content farms. Only pick [id] values present in
      the list (return fewer or empty if none fit).
      """)
  @UserMessage(
      """
      Learning goal: {{goal}}
      Topic: {{topicLabel}}
      Proficiency level: {{level}}{{existingSection}}

      Candidates:
      {{candidates}}
      """)
  Result<SelectedResourceList> select(
      @V("goal") String goal,
      @V("topicLabel") String topicLabel,
      @V("level") String level,
      @V("existingSection") String existingSection,
      @V("candidates") String candidates);
}

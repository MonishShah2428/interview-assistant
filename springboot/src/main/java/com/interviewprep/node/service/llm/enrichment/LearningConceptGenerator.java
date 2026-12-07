package com.interviewprep.node.service.llm.enrichment;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import dev.langchain4j.service.spring.AiService;
import dev.langchain4j.service.spring.AiServiceWiringMode;
import java.util.List;

/** Learning-mode counterpart to {@link ConceptGenerator}, scoped to teaching and mastery. */
@AiService(wiringMode = AiServiceWiringMode.EXPLICIT, chatModel = "chatModel")
public interface LearningConceptGenerator {

  @SystemMessage(
      """
      Generate 10-20 key concepts, mental models, and practical mechanics a learner should understand
      and be able to apply for this topic at the given proficiency level. This is a fixed
      classification vocabulary: each concept should map to one clear, teachable idea (not too broad
      like the topic title itself, not overly narrow trivia).

      Keep concepts mutually exclusive (never emit overlapping entries). Use the learning goal and
      parent chain to frame the topic accurately.
      """)
  @UserMessage(
      """
      Learning goal: {{goal}}
      Proficiency level: {{level}}
      Parent chain: {{parentChainText}}
      Topic: {{topicLabel}}
      """)
  List<ProposedConcept> generateConcepts(
      @V("goal") String goal,
      @V("level") String level,
      @V("topicLabel") String topicLabel,
      @V("parentChainText") String parentChainText);
}

package com.interviewprep.node.service.llm.expansion;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import dev.langchain4j.service.spring.AiService;
import dev.langchain4j.service.spring.AiServiceWiringMode;
import java.util.List;

@AiService(wiringMode = AiServiceWiringMode.EXPLICIT, chatModel = "chatModel")
public interface LearningTopicExpander {

  @SystemMessage(
      """
      Propose direct child subtopics (one level deep, no grandchildren) to teach and practice the
      given topic within the learning goal and proficiency level. Order foundational-first so
      concepts and hands-on skills build logically.

      Stay strictly relevant to the learning goal and parent chain. Set isCore=true if a learner at
      this proficiency level needs it to build real competence, false if it is an optional tangent
      or advanced enrichment. Assign each child an integer weight from 1 to 10 representing relative
      study effort compared to its siblings. Never duplicate (even reworded) any existing sibling or
      ancestor in the parent chain.

      Format labels in Title Case: no trailing punctuation, no leading articles ("the", "a"),
      singular nouns where natural, no filler qualifiers ("basics of", "introduction to").
      """)
  @UserMessage(
      """
      Learning goal: {{goal}}
      Proficiency level: {{level}}
      Parent chain: {{parentChainText}}
      Topic: {{topicLabel}}
      Existing children: {{siblingLabelsText}}
      """)
  List<ProposedChild> expand(
      @V("goal") String goal,
      @V("level") String level,
      @V("topicLabel") String topicLabel,
      @V("parentChainText") String parentChainText,
      @V("siblingLabelsText") String siblingLabelsText);
}

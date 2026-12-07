package com.interviewprep.track.service.llm;

/**
 * One proposed root topic with a relative study-effort weight (1-10). Roots are always core —
 * they're containers, not a relevance call.
 */
public record DecomposedTopic(String label, int weight) {

  public DecomposedTopic(String label) {
    this(label, 5);
  }
}

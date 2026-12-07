package com.interviewprep.node.service.llm.expansion;

public record ProposedChild(String label, boolean isCore, int weight) {

  public ProposedChild(String label, boolean isCore) {
    this(label, isCore, 5);
  }
}

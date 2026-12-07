// Mirrors the Spring DTOs in springboot/src/main/java/com/interviewprep/**/dto and node/entity enums.

export type ExpansionStatus = "not_expanded" | "expanding" | "expanded" | "failed";
export type EnrichmentStatus = "pending" | "enriching" | "ready" | "failed";
export type ResourceType = "video" | "blog" | "docs" | "book" | "problem" | "other";
export type ResourceLane = "read" | "watch" | "practice";
export type ConceptOrigin = "upfront" | "extracted";
export type EnrichmentJobKind = "initial" | "resource_refresh";
export type TrackType = "interview" | "learning";

export interface TrackSummary {
  id: number;
  goal: string;
  level: string;
  type: TrackType;
  durationDays: number | null;
  hoursPerWeek: number | null;
  targetMinutes: number | null;
  createdAt: string;
}

export interface TopicNode {
  id: number;
  label: string;
  isCore: boolean;
  expansionStatus: ExpansionStatus;
  enrichmentStatus: EnrichmentStatus;
  allocatedMinutes: number | null;
  originalAllocatedMinutes: number | null;
  startDay: number | null;
  endDay: number | null;
  sharedReference: boolean;
  budgetOwnerLabel: string | null;
  children: TopicNode[];
}

export interface Track {
  id: number;
  goal: string;
  level: string;
  type: TrackType;
  durationDays: number | null;
  hoursPerWeek: number | null;
  targetMinutes: number | null;
  plannedMinutes: number | null;
  roots: TopicNode[];
  enrichmentQueued: boolean;
}

export interface ResourceDetail {
  id: number;
  title: string;
  url: string | null;
  citation: string | null;
  type: ResourceType;
  lane: ResourceLane;
  sourceQuery: string | null;
  position: number;
}

export interface Concept {
  id: number;
  label: string;
  origin: ConceptOrigin;
}

export interface TopicDetail {
  id: number;
  label: string;
  isCore: boolean;
  isRoot: boolean;
  expansionStatus: ExpansionStatus;
  enrichmentStatus: EnrichmentStatus;
  searchedAt: string | null;
  /** A search for this topic is queued or running, e.g. an automatic retry after a failure. */
  searchQueued: boolean;
  trackType: TrackType;
  allocatedMinutes: number | null;
  originalAllocatedMinutes: number | null;
  startDay: number | null;
  endDay: number | null;
  budgetOwnerLabel: string | null;
  trackDurationDays: number | null;
  trackHoursPerWeek: number | null;
  trackTargetMinutes: number | null;
  trackPlannedMinutes: number | null;
  resources: ResourceDetail[];
  concepts: Concept[];
}

export interface ExpandTopicResponse {
  status: ExpansionStatus;
  children: { topicId: number; label: string; isCore: boolean }[];
}

export interface EnrichmentEvent {
  topicId: number;
  kind: EnrichmentJobKind;
  status: EnrichmentStatus;
  newResourceCount: number | null;
}

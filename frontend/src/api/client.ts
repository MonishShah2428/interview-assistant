import type { ExpandTopicResponse, TopicDetail, Track, TrackSummary, TrackType } from "./types";

export class ApiError extends Error {
  readonly status: number;

  constructor(status: number, message: string) {
    super(message);
    this.status = status;
  }
}

const API_BASE = (import.meta.env.VITE_API_BASE_URL ?? "").replace(/\/+$/, "");

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  let res: Response;
  try {
    res = await fetch(`${API_BASE}${path}`, {
      ...init,
      headers: { Accept: "application/json", ...(init?.body ? { "Content-Type": "application/json" } : {}) },
    });
  } catch {
    throw new ApiError(0, "Can't reach the server. Check your connection and try again.");
  }
  if (!res.ok) {
    throw new ApiError(res.status, `Request failed with status ${res.status}`);
  }
  if (res.status === 202 || res.status === 204) {
    return undefined as T;
  }
  return (await res.json()) as T;
}

export const api = {
  listTracks: () => request<TrackSummary[]>("/tracks"),
  getTrack: (trackId: number) => request<Track>(`/tracks/${trackId}`),
  createTrack: (input: {
    goal: string;
    level: string;
    type?: TrackType;
    durationDays?: number;
    hoursPerWeek?: number;
  }) => request<Track>("/tracks", { method: "POST", body: JSON.stringify(input) }),
  updateTrackBudget: (trackId: number, input: { durationDays: number; hoursPerWeek: number }) =>
    request<Track>(`/tracks/${trackId}/budget`, { method: "PATCH", body: JSON.stringify(input) }),
  getTopic: (trackId: number, topicId: number) =>
    request<TopicDetail>(`/tracks/${trackId}/topics/${topicId}`),
  expandTopic: (trackId: number, topicId: number) =>
    request<ExpandTopicResponse>(`/tracks/${trackId}/topics/${topicId}/expand`, { method: "POST" }),
  refreshResources: (trackId: number, topicId: number) =>
    request<void>(`/tracks/${trackId}/topics/${topicId}/resources/refresh`, { method: "POST" }),
  eventsUrl: (trackId: number) => `${API_BASE}/tracks/${trackId}/events`,
};

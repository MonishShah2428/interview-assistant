/** Pure formatting helpers for study-plan durations, timelines, and day windows. */

export function formatDuration(minutes: number): string {
  const rounded = Math.max(0, Math.round(minutes));
  const hours = Math.floor(rounded / 60);
  const mins = rounded % 60;
  if (hours === 0) return `${mins}m`;
  if (mins === 0) return `${hours}h`;
  return `${hours}h ${mins}m`;
}

export function formatTimeline(durationDays: number): string {
  if (durationDays % 7 === 0) {
    const weeks = durationDays / 7;
    return `${weeks} week${weeks === 1 ? "" : "s"}`;
  }
  return `${durationDays} day${durationDays === 1 ? "" : "s"}`;
}

export function formatDayWindow(startDay: number | null, endDay: number | null): string | null {
  if (startDay == null || endDay == null) return null;
  if (startDay === endDay) return `Day ${startDay}`;
  return `Days ${startDay}–${endDay}`;
}

export function estimateTargetMinutes(durationDays: number, hoursPerWeek: number): number {
  const raw = Math.round((durationDays / 7) * hoursPerWeek * 60);
  return Math.max(60, Math.round(raw / 30) * 30);
}

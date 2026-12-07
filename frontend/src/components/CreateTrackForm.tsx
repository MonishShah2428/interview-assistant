import { useId, useState, type FormEvent } from "react";
import { useNavigate } from "react-router-dom";
import clsx from "clsx";
import { useCreateTrack } from "../api/queries";
import { ApiError } from "../api/client";
import type { TrackType } from "../api/types";
import { estimateTargetMinutes, formatDuration, formatTimeline } from "../lib/plan";
import { Button } from "./ui";

const GOAL_MAX = 500;
const LEVEL_MAX = 50;
const INTERVIEW_LEVELS = ["intern", "junior", "mid", "senior", "staff"];
const LEARNING_LEVELS = ["beginner", "intermediate", "advanced"];
const TRACK_TYPES: { value: TrackType; label: string; hint: string }[] = [
  { value: "interview", label: "Interview prep", hint: "Interview loops, roles, and CS fundamentals" },
  { value: "learning", label: "Learning", hint: "Tools, concepts, and hands-on skills" },
];
const DURATION_PRESETS = [14, 28, 56, 84];
const PACE_PRESETS = [5, 10, 15, 20];

function createErrorMessage(error: unknown): string {
  if (error instanceof ApiError) {
    if (error.status === 502) return "The model couldn't break this goal down. Try again, or rephrase the goal.";
    if (error.status === 400) return "Check the goal, level, and study timeline values.";
    return error.message;
  }
  return "Something went wrong creating the track. Try again.";
}

export function CreateTrackForm() {
  const navigate = useNavigate();
  const createTrack = useCreateTrack();
  const goalId = useId();
  const levelId = useId();
  const customDaysId = useId();
  const customPaceId = useId();
  const [trackType, setTrackType] = useState<TrackType>("interview");
  const [goal, setGoal] = useState("");
  const [level, setLevel] = useState("mid");
  const [customLevel, setCustomLevel] = useState("");
  const [durationPreset, setDurationPreset] = useState<number | "custom">(28);
  const [customDays, setCustomDays] = useState("21");
  const [pacePreset, setPacePreset] = useState<number | "custom">(10);
  const [customPace, setCustomPace] = useState("12");
  const [touched, setTouched] = useState(false);

  const isLearning = trackType === "learning";
  const levels = isLearning ? LEARNING_LEVELS : INTERVIEW_LEVELS;
  const effectiveLevel = (level === "other" ? customLevel : level).trim();
  const parsedDays = durationPreset === "custom" ? Number.parseInt(customDays, 10) : durationPreset;
  const parsedPace = pacePreset === "custom" ? Number.parseInt(customPace, 10) : pacePreset;
  const validDays = Number.isInteger(parsedDays) && parsedDays >= 1 && parsedDays <= 365;
  const validPace = Number.isInteger(parsedPace) && parsedPace >= 1 && parsedPace <= 80;

  const goalError =
    touched && !goal.trim()
      ? isLearning
        ? "Describe what you want to learn."
        : "Describe what you're preparing for."
      : null;
  const levelError =
    touched && !effectiveLevel
      ? isLearning
        ? "Name your current experience level."
        : "Name the level you're aiming for."
      : null;
  const timelineError =
    touched && (!validDays || !validPace)
      ? "Enter 1–365 days and 1–80 hours per week."
      : null;

  const estimatedTotal = validDays && validPace ? estimateTargetMinutes(parsedDays, parsedPace) : null;

  const onTypeChange = (nextType: TrackType) => {
    setTrackType(nextType);
    if (level !== "other") {
      setLevel(nextType === "learning" ? "beginner" : "mid");
    }
  };

  const onSubmit = (event: FormEvent) => {
    event.preventDefault();
    setTouched(true);
    if (!goal.trim() || !effectiveLevel || !validDays || !validPace) return;
    createTrack.mutate(
      {
        goal: goal.trim(),
        level: effectiveLevel,
        type: trackType,
        durationDays: parsedDays,
        hoursPerWeek: parsedPace,
      },
      { onSuccess: (track) => navigate(`/tracks/${track.id}`) },
    );
  };

  return (
    <form onSubmit={onSubmit} noValidate className="grid gap-6">
      <fieldset className="grid gap-2">
        <legend className="mb-1 text-sm font-medium text-muted">Track type</legend>
        <div className="flex flex-wrap gap-2">
          {TRACK_TYPES.map((option) => (
            <label
              key={option.value}
              className={clsx(
                "flex min-h-10 cursor-pointer items-center gap-2 rounded-md border px-3.5 text-sm transition-colors duration-150",
                "has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-offset-2 has-[:focus-visible]:outline-ring",
                trackType === option.value
                  ? "border-ring/40 bg-mark text-on-mark"
                  : "border-line bg-surface hover:bg-surface-2",
              )}
            >
              <input
                type="radio"
                name="trackType"
                value={option.value}
                checked={trackType === option.value}
                onChange={() => onTypeChange(option.value)}
                className="sr-only"
              />
              <span className="font-medium">{option.label}</span>
            </label>
          ))}
        </div>
        <p className="text-sm text-muted">
          {TRACK_TYPES.find((option) => option.value === trackType)?.hint}
        </p>
      </fieldset>

      <div className="grid gap-2">
        <label htmlFor={goalId} className="font-serif text-[28px] leading-tight font-semibold sm:text-[34px]">
          {isLearning ? "What do you want to learn?" : "What are you preparing for?"}
        </label>
        <p id={`${goalId}-help`} className="text-muted">
          {isLearning
            ? "A tool, framework, or technical subject like Rust async or Kubernetes. You'll get a structured roadmap to learn it from the ground up."
            : "A role, an interview loop, or one area like system design. You'll get a map of topics to work through."}
        </p>
        <textarea
          id={goalId}
          value={goal}
          onChange={(e) => setGoal(e.target.value.slice(0, GOAL_MAX))}
          onBlur={() => goal && setTouched(true)}
          rows={3}
          required
          aria-invalid={goalError ? true : undefined}
          aria-describedby={`${goalId}-help ${goalId}-count${goalError ? ` ${goalId}-error` : ""}`}
          placeholder={isLearning ? "Machine learning fundamentals with PyTorch" : "Backend SDE II interviews at a product company"}
          className={clsx(
            "mt-2 w-full resize-y rounded-md border bg-surface px-4 py-3 text-base leading-relaxed placeholder:text-muted/70",
            goalError ? "border-failed" : "border-line focus:border-ring",
          )}
        />
        <div className="flex justify-between gap-4 text-sm">
          <span id={`${goalId}-error`} className="text-failed" role={goalError ? "alert" : undefined}>
            {goalError}
          </span>
          <span id={`${goalId}-count`} className="text-muted">
            {goal.length}/{GOAL_MAX}
          </span>
        </div>
      </div>

      <fieldset className="grid gap-3">
        <legend className="mb-2 font-medium">{isLearning ? "Current level" : "Target level"}</legend>
        <div className="flex flex-wrap gap-2">
          {[...levels, "other"].map((l) => (
            <label
              key={l}
              className={clsx(
                "flex min-h-10 cursor-pointer items-center rounded-md border px-3.5 text-sm capitalize transition-colors duration-150",
                "has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-offset-2 has-[:focus-visible]:outline-ring",
                level === l ? "border-ring/40 bg-mark text-on-mark" : "border-line bg-surface hover:bg-surface-2",
              )}
            >
              <input
                type="radio"
                name="level"
                value={l}
                checked={level === l}
                onChange={() => setLevel(l)}
                className="sr-only"
              />
              {l === "other" ? "Other" : l}
            </label>
          ))}
        </div>
        {level === "other" && (
          <div className="grid gap-1.5">
            <label htmlFor={levelId} className="text-sm text-muted">
              Describe the level
            </label>
            <input
              id={levelId}
              value={customLevel}
              onChange={(e) => setCustomLevel(e.target.value.slice(0, LEVEL_MAX))}
              placeholder={isLearning ? "Hobbyist, artist, ML engineer…" : "New grad, principal, career switcher…"}
              aria-invalid={levelError ? true : undefined}
              className={clsx(
                "min-h-10 w-full max-w-sm rounded-md border bg-surface px-3 text-base placeholder:text-muted/70",
                levelError ? "border-failed" : "border-line focus:border-ring",
              )}
            />
          </div>
        )}
        {levelError && (
          <p role="alert" className="text-sm text-failed">
            {levelError}
          </p>
        )}
        <p className="text-sm text-muted">
          {isLearning
            ? "Shapes depth and pacing — from foundational concepts to hands-on mastery."
            : "The level shapes everything: which topics count as core, how deep they go, and what gets searched."}
        </p>
      </fieldset>

      <fieldset className="grid gap-3">
        <legend className="mb-2 font-medium">Study timeline</legend>
        <div className="grid gap-3 sm:grid-cols-2">
          <div className="grid gap-2">
            <span className="text-sm text-muted">Duration</span>
            <div className="flex flex-wrap gap-2">
              {DURATION_PRESETS.map((days) => (
                <label
                  key={days}
                  className={clsx(
                    "flex min-h-9 cursor-pointer items-center rounded-md border px-3 text-sm transition-colors duration-150",
                    "has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-offset-2 has-[:focus-visible]:outline-ring",
                    durationPreset === days
                      ? "border-ring/40 bg-mark text-on-mark"
                      : "border-line bg-surface hover:bg-surface-2",
                  )}
                >
                  <input
                    type="radio"
                    name="durationDays"
                    value={days}
                    checked={durationPreset === days}
                    onChange={() => setDurationPreset(days)}
                    className="sr-only"
                  />
                  {formatTimeline(days)}
                </label>
              ))}
              <label
                className={clsx(
                  "flex min-h-9 cursor-pointer items-center rounded-md border px-3 text-sm transition-colors duration-150",
                  "has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-offset-2 has-[:focus-visible]:outline-ring",
                  durationPreset === "custom"
                    ? "border-ring/40 bg-mark text-on-mark"
                    : "border-line bg-surface hover:bg-surface-2",
                )}
              >
                <input
                  type="radio"
                  name="durationDays"
                  value="custom"
                  checked={durationPreset === "custom"}
                  onChange={() => setDurationPreset("custom")}
                  className="sr-only"
                />
                Custom
              </label>
            </div>
            {durationPreset === "custom" && (
              <div className="flex items-center gap-2">
                <label htmlFor={customDaysId} className="text-sm text-muted">
                  Days
                </label>
                <input
                  id={customDaysId}
                  type="number"
                  min={1}
                  max={365}
                  value={customDays}
                  onChange={(e) => setCustomDays(e.target.value)}
                  className="min-h-9 w-24 rounded-md border border-line bg-surface px-3 text-sm tabular-nums focus:border-ring"
                />
              </div>
            )}
          </div>

          <div className="grid gap-2">
            <span className="text-sm text-muted">Weekly pace</span>
            <div className="flex flex-wrap gap-2">
              {PACE_PRESETS.map((hrs) => (
                <label
                  key={hrs}
                  className={clsx(
                    "flex min-h-9 cursor-pointer items-center rounded-md border px-3 text-sm tabular-nums transition-colors duration-150",
                    "has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-offset-2 has-[:focus-visible]:outline-ring",
                    pacePreset === hrs
                      ? "border-ring/40 bg-mark text-on-mark"
                      : "border-line bg-surface hover:bg-surface-2",
                  )}
                >
                  <input
                    type="radio"
                    name="hoursPerWeek"
                    value={hrs}
                    checked={pacePreset === hrs}
                    onChange={() => setPacePreset(hrs)}
                    className="sr-only"
                  />
                  {hrs}h/wk
                </label>
              ))}
              <label
                className={clsx(
                  "flex min-h-9 cursor-pointer items-center rounded-md border px-3 text-sm transition-colors duration-150",
                  "has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-offset-2 has-[:focus-visible]:outline-ring",
                  pacePreset === "custom"
                    ? "border-ring/40 bg-mark text-on-mark"
                    : "border-line bg-surface hover:bg-surface-2",
                )}
              >
                <input
                  type="radio"
                  name="hoursPerWeek"
                  value="custom"
                  checked={pacePreset === "custom"}
                  onChange={() => setPacePreset("custom")}
                  className="sr-only"
                />
                Custom
              </label>
            </div>
            {pacePreset === "custom" && (
              <div className="flex items-center gap-2">
                <label htmlFor={customPaceId} className="text-sm text-muted">
                  Hours/week
                </label>
                <input
                  id={customPaceId}
                  type="number"
                  min={1}
                  max={80}
                  value={customPace}
                  onChange={(e) => setCustomPace(e.target.value)}
                  className="min-h-9 w-24 rounded-md border border-line bg-surface px-3 text-sm tabular-nums focus:border-ring"
                />
              </div>
            )}
          </div>
        </div>

        {timelineError && (
          <p role="alert" className="text-sm text-failed">
            {timelineError}
          </p>
        )}
        <p className="text-sm text-muted tabular-nums">
          {estimatedTotal != null
            ? `${formatDuration(estimatedTotal)} total across ${formatTimeline(parsedDays)} · splits automatically as you break topics down.`
            : "Set days and weekly hours to compute your study budget."}
        </p>
      </fieldset>

      <div className="flex flex-wrap items-center gap-4">
        <Button type="submit" variant="primary" busy={createTrack.isPending} className="min-h-11 px-5">
          {createTrack.isPending ? "Building your map" : "Build my map"}
        </Button>
        {createTrack.isPending && (
          <span className="text-sm text-muted" aria-live="polite">
            Breaking your goal into topics. This usually takes a few seconds.
          </span>
        )}
      </div>
      {createTrack.isError && (
        <p role="alert" className="text-sm text-failed">
          {createErrorMessage(createTrack.error)}
        </p>
      )}
    </form>
  );
}

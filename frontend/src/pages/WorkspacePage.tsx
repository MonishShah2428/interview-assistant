import { useCallback, useEffect, useId, useMemo, useRef, useState, type FormEvent, type KeyboardEvent as ReactKeyboardEvent } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import clsx from "clsx";
import { ArrowLeft, CalendarClock, Menu, X } from "lucide-react";
import { useExpandTopic, useRefreshResources, useTrack, useUpdateTrackBudget } from "../api/queries";
import { ApiError } from "../api/client";
import type { EnrichmentEvent, TopicNode, Track } from "../api/types";
import { TrackRail } from "../components/TrackRail";
import { TopicPanel } from "../components/TopicPanel";
import { ThemeToggle } from "../components/ThemeToggle";
import { Button, Skeleton, StatusDot, topicDisplayStatus } from "../components/ui";
import { useSlowLoading } from "../hooks/useSlowLoading";
import { useTrackEvents, type ConnectionState } from "../hooks/useTrackEvents";
import { estimateTargetMinutes, formatDayWindow, formatDuration, formatTimeline } from "../lib/plan";
import { indexTree } from "../lib/tree";
import { useToast } from "../lib/toast";

function withId(set: Set<number>, id: number, present: boolean): Set<number> {
  if (set.has(id) === present) return set;
  const next = new Set(set);
  if (present) next.add(id);
  else next.delete(id);
  return next;
}

function hasPendingEnrichment(nodes: TopicNode[], depth = 0): boolean {
  return nodes.some(
    (n) =>
      (depth > 0 && (n.enrichmentStatus === "pending" || n.enrichmentStatus === "enriching")) ||
      hasPendingEnrichment(n.children, depth + 1),
  );
}

export function WorkspacePage() {
  const params = useParams();
  const trackId = Number(params.trackId);
  const topicId = params.topicId ? Number(params.topicId) : null;
  const navigate = useNavigate();
  const toast = useToast();

  const { data: track, error, isPending } = useTrack(trackId);
  const index = useMemo(() => indexTree(track?.roots ?? []), [track]);
  const indexRef = useRef(index);
  useEffect(() => {
    indexRef.current = index;
  }, [index]);

  const [pendingExpandIds, setPendingExpandIds] = useState<Set<number>>(() => new Set());
  const [refreshingIds, setRefreshingIds] = useState<Set<number>>(() => new Set());
  const refreshingRef = useRef(refreshingIds);
  useEffect(() => {
    refreshingRef.current = refreshingIds;
  }, [refreshingIds]);
  const [drawerOpen, setDrawerOpen] = useState(false);

  const expandTopic = useExpandTopic(trackId);
  const refreshResources = useRefreshResources(trackId);

  const labelOf = (id: number) => indexRef.current.get(id)?.node.label ?? "this topic";

  const onEvent = useCallback(
    (event: EnrichmentEvent) => {
      const label = indexRef.current.get(event.topicId)?.node.label ?? "A topic";
      if (event.kind === "initial") {
        // "Search again" on a failed topic re-runs the initial enrichment, so its result
        // arrives as an initial event; that's when the button stops searching.
        const retriedByUser = refreshingRef.current.has(event.topicId);
        setRefreshingIds((s) => withId(s, event.topicId, false));
        if (event.status === "ready") {
          if (retriedByUser) toast.show(`Found resources for ${label}.`, "success");
          else toast.announce(`${label}: resources ready.`);
        } else {
          toast.show(`The search for ${label} failed. It retries automatically.`, "error");
        }
        return;
      }
      setRefreshingIds((s) => withId(s, event.topicId, false));
      if (event.status === "failed") {
        toast.show(`Finding more resources for ${label} failed. It retries automatically.`, "error");
      } else if (event.newResourceCount) {
        const n = event.newResourceCount;
        toast.show(`Found ${n} new resource${n === 1 ? "" : "s"} for ${label}.`, "success");
      } else {
        toast.show(`No new resources found for ${label}.`, "info");
      }
    },
    [toast],
  );

  const hasActiveWork =
    Boolean(track && (track.enrichmentQueued || hasPendingEnrichment(track.roots))) || refreshingIds.size > 0;
  const handleIdle = useCallback(() => setRefreshingIds(new Set()), []);
  const connection = useTrackEvents(trackId, hasActiveWork, onEvent, handleIdle);
  const slowLoading = useSlowLoading(isPending || !track);

  const select = (id: number) => {
    setDrawerOpen(false);
    navigate(`/tracks/${trackId}/topics/${id}`);
  };

  const expand = (id: number) => {
    setPendingExpandIds((s) => withId(s, id, true));
    expandTopic.mutate(id, {
      onSuccess: (res) => {
        if (res.status === "expanded") {
          const n = res.children.length;
          toast.announce(`${labelOf(id)} broken into ${n} subtopic${n === 1 ? "" : "s"}.`);
        }
      },
      onError: () => toast.show(`Couldn't break ${labelOf(id)} into subtopics. Try again.`, "error"),
      onSettled: () => setPendingExpandIds((s) => withId(s, id, false)),
    });
  };

  const refresh = (id: number) => {
    setRefreshingIds((s) => withId(s, id, true));
    refreshResources.mutate(id, {
      onSuccess: () => toast.announce(`Searching for more resources for ${labelOf(id)}.`),
      onError: () => {
        setRefreshingIds((s) => withId(s, id, false));
        toast.show(`Couldn't start a new search for ${labelOf(id)}. Try again.`, "error");
      },
    });
  };

  useEffect(() => {
    if (!drawerOpen) return;
    const onKey = (e: KeyboardEvent) => e.key === "Escape" && setDrawerOpen(false);
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [drawerOpen]);

  if (!Number.isFinite(trackId) || (error instanceof ApiError && error.status === 404)) {
    return <FullPageMessage title="Track not found" body="It may have been created on another database. Pick one from your tracks." />;
  }
  if (error) return <FullPageMessage title="Couldn't load this track" body={error.message} />;

  const rail = track ? (
    <TrackRail
      track={track}
      selectedId={topicId}
      pendingExpandIds={pendingExpandIds}
      onSelect={select}
      onExpand={expand}
    />
  ) : (
    <RailSkeleton />
  );

  return (
    <div className="flex h-dvh flex-col">
      <a href="#main" className="sr-only z-50 rounded bg-mark px-3 py-2 text-on-mark focus:not-sr-only focus:fixed focus:top-2 focus:left-2">
        Skip to topic
      </a>
      <header className="flex h-14 shrink-0 items-center gap-2 border-b border-line bg-surface px-3 sm:px-4">
        <button
          type="button"
          onClick={() => setDrawerOpen(true)}
          aria-label="Open topic map"
          aria-expanded={drawerOpen}
          aria-controls="map-drawer"
          className="flex size-9 cursor-pointer items-center justify-center rounded-md text-muted hover:bg-surface-2 hover:text-fg lg:hidden"
        >
          <Menu aria-hidden strokeWidth={1.75} className="size-5" />
        </button>
        <Link
          to="/"
          aria-label="All tracks"
          title="All tracks"
          className="flex size-9 shrink-0 items-center justify-center rounded-md text-muted hover:bg-surface-2 hover:text-fg"
        >
          <ArrowLeft aria-hidden strokeWidth={1.75} className="size-4" />
        </Link>
        <div className="min-w-0 flex-1">
          {track ? (
            <Link to={`/tracks/${trackId}`} className="block truncate font-serif font-semibold hover:text-mark">
              {track.goal}
            </Link>
          ) : (
            <Skeleton className="h-4 w-56" />
          )}
        </div>
        {track && (
          <span className="hidden shrink-0 text-sm text-muted sm:inline">
            {track.type === "learning" ? "Learning · " : "Interview · "}
            <span className="capitalize">{track.level}</span>
          </span>
        )}
        <ConnectionIndicator state={connection} />
        <ThemeToggle />
      </header>

      <div className="flex min-h-0 flex-1">
        <aside aria-label="Topic map" className="hidden w-[300px] shrink-0 overflow-y-auto border-r border-line bg-surface lg:block">
          {rail}
        </aside>

        {drawerOpen && (
          <div className="fixed inset-0 z-40 lg:hidden">
            <div className="absolute inset-0 bg-black/55" onClick={() => setDrawerOpen(false)} aria-hidden />
            <aside
              id="map-drawer"
              aria-label="Topic map"
              className="absolute inset-y-0 left-0 flex w-[min(320px,88vw)] flex-col border-r border-line bg-surface"
            >
              <div className="flex h-14 shrink-0 items-center justify-between border-b border-line px-4">
                <span className="font-medium">Topic map</span>
                <button
                  type="button"
                  onClick={() => setDrawerOpen(false)}
                  aria-label="Close topic map"
                  className="flex size-9 cursor-pointer items-center justify-center rounded-md text-muted hover:bg-surface-2 hover:text-fg"
                >
                  <X aria-hidden strokeWidth={1.75} className="size-5" />
                </button>
              </div>
              <div className="overflow-y-auto">{rail}</div>
            </aside>
          </div>
        )}

        <main id="main" tabIndex={-1} className="min-w-0 flex-1 overflow-y-auto focus:outline-none">
          <div className="mx-auto max-w-[760px] px-5 pt-8 sm:px-10 sm:pt-12">
            {topicId != null ? (
              <TopicPanel
                key={topicId}
                trackId={trackId}
                topicId={topicId}
                info={index.get(topicId)}
                expandPending={pendingExpandIds.has(topicId)}
                refreshing={refreshingIds.has(topicId)}
                onExpand={() => expand(topicId)}
                onRefresh={() => refresh(topicId)}
                onSelect={select}
              />
            ) : isPending || !track ? (
              <div className="grid gap-4">
                {slowLoading && (
                  <p className="text-sm text-muted">
                    Waking up the server (cold start usually takes ~10 seconds)…
                  </p>
                )}
                <RailSkeleton />
              </div>
            ) : (
              <TrackOverview track={track} pendingExpandIds={pendingExpandIds} onSelect={select} onExpand={expand} />
            )}
          </div>
        </main>
      </div>
    </div>
  );
}

function TrackOverview({
  track,
  pendingExpandIds,
  onSelect,
  onExpand,
}: {
  track: Track;
  pendingExpandIds: Set<number>;
  onSelect: (id: number) => void;
  onExpand: (id: number) => void;
}) {
  const toast = useToast();
  const updateBudget = useUpdateTrackBudget(track.id);
  const [editingBudget, setEditingBudget] = useState(false);
  const [daysInput, setDaysInput] = useState(String(track.durationDays ?? 28));
  const [paceInput, setPaceInput] = useState(String(track.hoursPerWeek ?? 10));
  const daysFieldId = useId();
  const paceFieldId = useId();

  const hasStudyPlan = track.targetMinutes != null && track.durationDays != null && track.hoursPerWeek != null;
  const maxRootMinutes = Math.max(1, ...track.roots.map((r) => r.allocatedMinutes ?? 0));

  const parsedDays = Number.parseInt(daysInput, 10);
  const parsedPace = Number.parseInt(paceInput, 10);
  const validBudget =
    Number.isInteger(parsedDays) &&
    parsedDays >= 1 &&
    parsedDays <= 365 &&
    Number.isInteger(parsedPace) &&
    parsedPace >= 1 &&
    parsedPace <= 80;

  const openBudgetEditor = () => {
    setDaysInput(String(track.durationDays ?? 28));
    setPaceInput(String(track.hoursPerWeek ?? 10));
    setEditingBudget(true);
  };

  const onBudgetSubmit = (event: FormEvent) => {
    event.preventDefault();
    if (!validBudget) return;
    updateBudget.mutate(
      { durationDays: parsedDays, hoursPerWeek: parsedPace },
      {
        onSuccess: () => {
          setEditingBudget(false);
          toast.show("Study timeline updated.", "success");
        },
        onError: () => toast.show("Couldn't update the study timeline. Try again.", "error"),
      },
    );
  };

  const onEditorKeyDown = (event: ReactKeyboardEvent<HTMLFormElement>) => {
    if (event.key === "Escape") {
      setEditingBudget(false);
    }
  };

  return (
    <article aria-labelledby="track-title" className="pb-24">
      <p className="text-sm text-muted">
        {track.type === "learning" ? "Learning" : "Interview prep"} ·{" "}
        <span className="capitalize">{track.level}</span> level
      </p>
      <h1 id="track-title" className="mt-1 font-serif text-[28px] leading-tight font-semibold text-balance">
        {track.goal}
      </h1>

      {hasStudyPlan ? (
        <div className="mt-4 flex flex-wrap items-center gap-x-4 gap-y-2 border-y border-line py-3 text-sm tabular-nums">
          <span className="font-medium text-fg">
            {formatDuration(track.plannedMinutes ?? track.targetMinutes!)} planned
            {track.plannedMinutes != null && track.plannedMinutes !== track.targetMinutes && (
              <span className="font-normal text-muted">
                {" "}
                (target {formatDuration(track.targetMinutes!)})
              </span>
            )}
          </span>
          <span className="text-muted">
            {formatTimeline(track.durationDays!)} · {track.hoursPerWeek}h/wk
          </span>
          {!editingBudget && (
            <Button
              variant="ghost"
              icon={<CalendarClock aria-hidden strokeWidth={1.75} className="size-4" />}
              onClick={openBudgetEditor}
              className="sm:ml-auto"
            >
              Adjust pace
            </Button>
          )}
        </div>
      ) : (
        <div className="mt-5 rounded-md border border-line bg-surface p-4">
          <p className="text-sm font-medium text-fg">Study plan budgets are new</p>
          <p className="mt-1 max-w-[62ch] text-sm text-muted">
            This track was created before timelines were introduced. Existing topics and resources are unchanged. Set a
            study timeline anytime to turn this map into a time-budgeted roadmap.
          </p>
          {!editingBudget && (
            <div className="mt-3">
              <Button
                variant="secondary"
                icon={<CalendarClock aria-hidden strokeWidth={1.75} className="size-4" />}
                onClick={openBudgetEditor}
              >
                Set study timeline
              </Button>
            </div>
          )}
        </div>
      )}

      {editingBudget && (
        <form
          onSubmit={onBudgetSubmit}
          onKeyDown={onEditorKeyDown}
          className="mt-4 grid gap-4 rounded-md border border-line bg-surface p-4"
        >
          <div className="flex flex-wrap items-end gap-4">
            <div className="grid gap-1.5">
              <label htmlFor={daysFieldId} className="text-xs font-medium text-muted">
                Duration (days, 1–365)
              </label>
              <input
                id={daysFieldId}
                type="number"
                min={1}
                max={365}
                value={daysInput}
                onChange={(e) => setDaysInput(e.target.value)}
                className="min-h-9 w-28 rounded-md border border-line bg-surface-2 px-3 text-sm tabular-nums focus:border-ring"
              />
            </div>
            <div className="grid gap-1.5">
              <label htmlFor={paceFieldId} className="text-xs font-medium text-muted">
                Hours per week (1–80)
              </label>
              <input
                id={paceFieldId}
                type="number"
                min={1}
                max={80}
                value={paceInput}
                onChange={(e) => setPaceInput(e.target.value)}
                className="min-h-9 w-28 rounded-md border border-line bg-surface-2 px-3 text-sm tabular-nums focus:border-ring"
              />
            </div>
            <p className="text-sm text-muted tabular-nums">
              {validBudget
                ? `${formatDuration(estimateTargetMinutes(parsedDays, parsedPace))} total across ${formatTimeline(parsedDays)}`
                : "Enter 1–365 days and 1–80 hours/week."}
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            {[14, 28, 56, 84].map((preset) => (
              <button
                key={preset}
                type="button"
                onClick={() => setDaysInput(String(preset))}
                className={clsx(
                  "min-h-8 cursor-pointer rounded border px-2.5 text-xs transition-colors duration-150",
                  parsedDays === preset
                    ? "border-ring/40 bg-mark text-on-mark"
                    : "border-line bg-surface-2 text-muted hover:text-fg",
                )}
              >
                {formatTimeline(preset)}
              </button>
            ))}
            <span className="ml-auto flex items-center gap-2">
              <Button variant="ghost" onClick={() => setEditingBudget(false)}>
                Cancel
              </Button>
              <Button type="submit" variant="primary" disabled={!validBudget} busy={updateBudget.isPending}>
                Save timeline
              </Button>
            </span>
          </div>
        </form>
      )}

      <p className="mt-4 max-w-[62ch] text-muted">
        {hasStudyPlan
          ? `Your goal is split into ${track.roots.length} ordered phases. Break a topic down to split its hours across subtopics, then open one to see what to read, watch and practice.`
          : `Your goal is split into ${track.roots.length} topic groups. Break a group into subtopics, then open a subtopic to see what to read, watch and practice.`}
      </p>

      <ol className="mt-6 divide-y divide-line border-y border-line">
        {track.roots.map((root) => {
          const expanding = pendingExpandIds.has(root.id) || root.expansionStatus === "expanding";
          const status = topicDisplayStatus(true, expanding ? "expanding" : root.expansionStatus, root.enrichmentStatus);
          const rootWindow = formatDayWindow(root.startDay, root.endDay);
          const rootMinutes = root.allocatedMinutes;
          const barWidth =
            hasStudyPlan && rootMinutes != null && rootMinutes > 0
              ? `${Math.max(4, Math.round((rootMinutes / maxRootMinutes) * 100))}%`
              : "0%";

          return (
            <li key={root.id} className="py-4">
              <div className="flex flex-wrap items-center gap-x-4 gap-y-2">
                <button
                  type="button"
                  onClick={() => onSelect(root.id)}
                  className="flex min-w-0 flex-1 cursor-pointer items-center gap-3 text-left"
                >
                  {status && <StatusDot status={status} label={status} />}
                  <span className="min-w-0">
                    <span className="block font-serif text-lg font-semibold hover:text-mark">{root.label}</span>
                    {hasStudyPlan && rootMinutes != null && (
                      <span className="mt-0.5 flex flex-wrap items-center gap-x-2 text-xs text-muted tabular-nums">
                        <span>{rootWindow ?? "Unscheduled"}</span>
                        <span>·</span>
                        <span className="text-fg">{formatDuration(rootMinutes)}</span>
                        {root.originalAllocatedMinutes != null && rootMinutes !== root.originalAllocatedMinutes && (
                          <span>(base {formatDuration(root.originalAllocatedMinutes)})</span>
                        )}
                      </span>
                    )}
                  </span>
                </button>
                {root.expansionStatus === "expanded" ? (
                  <span className="text-sm text-muted tabular-nums">
                    {root.children.length} subtopic{root.children.length === 1 ? "" : "s"}
                  </span>
                ) : (
                  <Button busy={expanding} onClick={() => onExpand(root.id)}>
                    {expanding ? "Breaking down" : root.expansionStatus === "failed" ? "Try again" : "Break into subtopics"}
                  </Button>
                )}
              </div>

              {hasStudyPlan && rootMinutes != null && (
                <div aria-hidden className="mt-2.5 h-1 w-full overflow-hidden rounded-full bg-line/60">
                  <div className="h-full rounded-full bg-fg/35" style={{ width: barWidth }} />
                </div>
              )}

              {hasStudyPlan && root.children.length > 0 && (
                <ul className="mt-3 grid gap-1 border-l border-line pl-4">
                  {root.children.map((child) => {
                    const childWindow = formatDayWindow(child.startDay, child.endDay);
                    const childBudget = child.sharedReference
                      ? child.budgetOwnerLabel
                        ? `shared · under ${child.budgetOwnerLabel}`
                        : "shared"
                      : child.allocatedMinutes === 0
                        ? "deferred"
                        : child.allocatedMinutes != null
                          ? `${formatDuration(child.allocatedMinutes)}${childWindow ? ` · ${childWindow}` : ""}`
                          : null;
                    return (
                      <li key={child.id}>
                        <button
                          type="button"
                          onClick={() => onSelect(child.id)}
                          className="flex w-full cursor-pointer items-baseline justify-between gap-3 py-0.5 text-left text-sm hover:text-mark"
                        >
                          <span className={clsx("min-w-0 truncate", !child.isCore && "text-muted")}>
                            {child.label}
                            {!child.isCore && <span className="ml-1.5 text-xs text-muted">optional</span>}
                          </span>
                          {childBudget && (
                            <span className="shrink-0 text-xs text-muted tabular-nums">{childBudget}</span>
                          )}
                        </button>
                      </li>
                    );
                  })}
                </ul>
              )}
            </li>
          );
        })}
      </ol>
    </article>
  );
}

function ConnectionIndicator({ state }: { state: ConnectionState }) {
  if (state === "idle") return null;
  const live = state === "live";
  const paused = state === "paused";
  const title = paused
    ? "Enrichment paused while tab is hidden"
    : live
      ? "Updates arrive as they happen"
      : "Reconnecting to live updates";
  const label = paused ? "Paused" : live ? "Live" : state === "connecting" ? "Connecting" : "Reconnecting";
  return (
    <span
      className={clsx("hidden shrink-0 items-center gap-1.5 text-xs sm:flex", live || paused ? "text-muted" : "text-working")}
      title={title}
    >
      <span
        className={clsx(
          "size-1.5 rounded-full",
          live ? "bg-ready" : paused ? "bg-muted" : "bg-working pulse-dot",
        )}
        aria-hidden
      />
      {label}
    </span>
  );
}

function RailSkeleton() {
  return (
    <div aria-busy="true" aria-label="Loading" className="grid gap-3 p-4">
      {[48, 36, 56, 40].map((w) => (
        <Skeleton key={w} className="h-4" />
      ))}
    </div>
  );
}

function FullPageMessage({ title, body }: { title: string; body: string }) {
  return (
    <main id="main" className="mx-auto max-w-xl px-5 py-24">
      <h1 className="font-serif text-2xl font-semibold">{title}</h1>
      <p className="mt-2 text-muted">{body}</p>
      <Link to="/" className="mt-6 inline-block font-medium text-mark hover:underline">
        See all tracks
      </Link>
    </main>
  );
}

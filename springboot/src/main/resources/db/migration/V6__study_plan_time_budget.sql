-- Add nullable study-plan budget fields to track (preserving legacy tracks with NULL) and
-- Composite weight / DAG budget-ownership fields to topic.
ALTER TABLE track
    ADD COLUMN duration_days  INT CHECK (duration_days IS NULL OR duration_days BETWEEN 1 AND 365),
    ADD COLUMN hours_per_week INT CHECK (hours_per_week IS NULL OR hours_per_week BETWEEN 1 AND 80);

ALTER TABLE topic
    ADD COLUMN weight                INT NOT NULL DEFAULT 5 CHECK (weight BETWEEN 1 AND 10),
    ADD COLUMN budget_owner_topic_id BIGINT REFERENCES topic (id) ON DELETE SET NULL;

-- Backfill budget ownership for any pre-existing non-root topics from their earliest parent edge.
UPDATE topic t
SET budget_owner_topic_id = first_edge.parent_topic_id
FROM (
    SELECT DISTINCT ON (child_topic_id) child_topic_id, parent_topic_id
    FROM topic_edge
    ORDER BY child_topic_id, created_at ASC, parent_topic_id ASC
) first_edge
WHERE t.id = first_edge.child_topic_id
  AND t.is_root = false
  AND t.budget_owner_topic_id IS NULL;

CREATE INDEX topic_budget_owner_idx ON topic (budget_owner_topic_id) WHERE budget_owner_topic_id IS NOT NULL;

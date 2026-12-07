-- Align the partial claim index with FIFO (run_after ASC, id ASC) queue job claiming.
DROP INDEX IF EXISTS enrichment_job_claim_idx;
CREATE INDEX enrichment_job_claim_idx
    ON enrichment_job (run_after ASC, id ASC)
    WHERE status IN ('pending', 'failed');

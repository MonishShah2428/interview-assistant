-- Distinguish interview-prep tracks from general learning tracks (existing tracks stay 'interview').
ALTER TABLE track
    ADD COLUMN type TEXT NOT NULL DEFAULT 'interview'
        CHECK (type IN ('interview', 'learning'));

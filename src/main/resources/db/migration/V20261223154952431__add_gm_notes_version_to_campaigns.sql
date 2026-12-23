-- Migration: add_gm_notes_version_to_campaigns
--
-- Counts the changes to campaigns.gm_notes, so that a game master who saves from an old copy of
-- the notes is told instead of overwriting someone else's text. GM-only, like the notes.

ALTER TABLE campaigns ADD COLUMN gm_notes_version INT NOT NULL DEFAULT 0;

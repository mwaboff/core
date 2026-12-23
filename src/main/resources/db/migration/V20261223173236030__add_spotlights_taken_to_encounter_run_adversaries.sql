-- How many times an adversary was spotlighted in the current GM turn.
-- The default stays: the previous release inserts run adversaries without naming this column.
ALTER TABLE encounter_run_adversaries
    ADD COLUMN spotlights_taken INTEGER NOT NULL DEFAULT 0;

ALTER TABLE encounter_run_adversaries
    ADD CONSTRAINT check_encounter_run_adversary_spotlights_taken
        CHECK (spotlights_taken >= 0);

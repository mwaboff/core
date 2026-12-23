-- A run keeps its own copy of its encounter's extra-damage adjustment, so that editing the saved
-- encounter does not change a fight already started.
-- The default stays: the previous release inserts runs without naming this column.
ALTER TABLE encounter_runs
    ADD COLUMN adjustment_bonus_damage BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE encounter_runs r
SET adjustment_bonus_damage = e.adjustment_bonus_damage
FROM encounters e
WHERE e.id = r.encounter_id;

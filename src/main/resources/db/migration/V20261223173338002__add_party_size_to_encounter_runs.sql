-- A run keeps the party size its encounter had when it started, so that editing the saved encounter
-- does not change a fight already started.
-- Nullable: a GM need not set it, and the previous release inserts runs without naming this column.
ALTER TABLE encounter_runs
    ADD COLUMN party_size INTEGER;

UPDATE encounter_runs r
SET party_size = e.party_size
FROM encounters e
WHERE e.id = r.encounter_id;

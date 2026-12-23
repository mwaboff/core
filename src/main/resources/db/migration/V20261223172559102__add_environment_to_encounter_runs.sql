-- A run keeps the environment its encounter had when it started, so that editing the saved
-- encounter does not change a fight already started.
-- Nullable: the previous release inserts runs without naming this column.
ALTER TABLE encounter_runs
    ADD COLUMN environment_id BIGINT;

ALTER TABLE encounter_runs
    ADD CONSTRAINT fk_encounter_run_environment FOREIGN KEY (environment_id)
        REFERENCES environments(id) ON DELETE SET NULL;

CREATE INDEX idx_encounter_runs_environment ON encounter_runs(environment_id);

UPDATE encounter_runs r
SET environment_id = e.environment_id
FROM encounters e
WHERE e.id = r.encounter_id;

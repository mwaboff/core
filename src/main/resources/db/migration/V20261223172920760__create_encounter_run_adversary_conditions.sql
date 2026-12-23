-- Conditions on an adversary in a fight: one from the conditions catalogue, or a name the GM typed.
CREATE TABLE encounter_run_adversary_conditions (
    id BIGSERIAL PRIMARY KEY,
    encounter_run_adversary_id BIGINT NOT NULL,
    condition_id BIGINT,
    name VARCHAR(100),

    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_modified_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_encounter_run_adversary_condition_adversary FOREIGN KEY (encounter_run_adversary_id)
        REFERENCES encounter_run_adversaries(id) ON DELETE CASCADE,
    CONSTRAINT fk_encounter_run_adversary_condition_condition FOREIGN KEY (condition_id)
        REFERENCES conditions(id) ON DELETE CASCADE,
    CONSTRAINT check_encounter_run_adversary_condition_source
        CHECK ((condition_id IS NULL) <> (name IS NULL))
);

CREATE INDEX idx_encounter_run_adversary_conditions_adversary
    ON encounter_run_adversary_conditions(encounter_run_adversary_id);
CREATE INDEX idx_encounter_run_adversary_conditions_condition
    ON encounter_run_adversary_conditions(condition_id);

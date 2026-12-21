-- Migration: create_feature_actions_tables
-- Description: Creates the feature_actions / feature_action_steps / feature_action_step_materials
-- tables from the Feature Actions encoding contract (.research/feature-actions/contract/).
-- Phase 1 models every card type the contract allows; no data is inserted by this migration.

-- ============================================================================
-- feature_actions: one row is one clickable chip, or one always-on passive block
-- ============================================================================
CREATE TABLE feature_actions (
    id BIGSERIAL PRIMARY KEY,
    feature_id BIGINT NOT NULL,
    display_order INTEGER NOT NULL,
    label VARCHAR(100),
    action_type VARCHAR(20) NOT NULL,
    "trigger" TEXT,
    reset_cadence VARCHAR(20),
    uses_max INTEGER,
    uses_max_expression TEXT,
    expires_on TEXT,
    consumes_use_on VARCHAR(10),
    requires_gm BOOLEAN NOT NULL DEFAULT FALSE,
    vault_on_use BOOLEAN NOT NULL DEFAULT FALSE,
    synergy_gate_domain_id BIGINT,
    synergy_gate_min_count INTEGER,
    notes TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_modified_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_at TIMESTAMP,

    CONSTRAINT fk_feature_actions_feature FOREIGN KEY (feature_id)
        REFERENCES features(id) ON DELETE CASCADE,
    CONSTRAINT fk_feature_actions_synergy_gate_domain FOREIGN KEY (synergy_gate_domain_id)
        REFERENCES domains(id) ON DELETE RESTRICT,

    CONSTRAINT chk_feature_actions_action_type CHECK (action_type IN (
        'ACTIVE', 'PASSIVE', 'TOGGLE', 'REACTION', 'ONE_TIME_CHOICE'
    )),
    CONSTRAINT chk_feature_actions_reset_cadence CHECK (reset_cadence IS NULL OR reset_cadence IN (
        'ANY_REST', 'LONG_REST', 'SHORT_REST', 'SESSION', 'SCENE', 'GM_TURN', 'PERMANENT'
    )),
    CONSTRAINT chk_feature_actions_consumes_use_on CHECK (consumes_use_on IS NULL OR consumes_use_on IN (
        'SUCCESS', 'FAILURE'
    )),
    -- uses_max / uses_max_expression are mutually exclusive (contract: exactly one, or neither)
    CONSTRAINT chk_feature_actions_uses_max_pair CHECK (
        uses_max IS NULL OR uses_max_expression IS NULL
    ),
    -- consumes_use_on is meaningless without a use cap
    CONSTRAINT chk_feature_actions_consumes_use_on_needs_cap CHECK (
        consumes_use_on IS NULL OR uses_max IS NOT NULL OR uses_max_expression IS NOT NULL
    ),
    -- synergy_gate is a two-part precondition: both columns set, or neither
    CONSTRAINT chk_feature_actions_synergy_gate_pair CHECK (
        (synergy_gate_domain_id IS NULL) = (synergy_gate_min_count IS NULL)
    )
);

CREATE INDEX idx_feature_actions_feature ON feature_actions(feature_id);
CREATE INDEX idx_feature_actions_synergy_gate_domain ON feature_actions(synergy_gate_domain_id);
CREATE INDEX idx_feature_actions_deleted_at ON feature_actions(deleted_at);
CREATE INDEX idx_feature_actions_active ON feature_actions(feature_id) WHERE deleted_at IS NULL;

-- ============================================================================
-- feature_action_steps: a single ordered effect inside a feature_action
-- ============================================================================
CREATE TABLE feature_action_steps (
    id BIGSERIAL PRIMARY KEY,
    feature_action_id BIGINT NOT NULL,
    display_order INTEGER NOT NULL,
    step_type VARCHAR(30) NOT NULL,
    renders_chip BOOLEAN NOT NULL,
    repeatable BOOLEAN NOT NULL DEFAULT FALSE,

    -- SPEND_RESOURCE / GAIN_RESOURCE / CLEAR_RESOURCE
    resource VARCHAR(50),
    amount INTEGER,
    amount_expression TEXT,

    -- who bears the effect / who rolls (payer_optionality: both null on transferless steps)
    payer VARCHAR(30),
    roller VARCHAR(30),

    -- ROLL
    roll_type VARCHAR(20),
    "trait" VARCHAR(20),
    difficulty INTEGER,

    -- DAMAGE, and ROLL with roll_type = FLAT (embedded DamageRoll, damage_-prefixed to avoid
    -- colliding with the step's own separate `modifier_*` MODIFY_STAT payload below)
    damage_dice_count INTEGER,
    damage_dice_count_expression TEXT,
    damage_dice_type VARCHAR(10),
    damage_modifier INTEGER,
    damage_modifier_expression TEXT,
    damage_type VARCHAR(20),
    damage_scale VARCHAR(10),
    aggregation VARCHAR(10),

    -- APPLY_CONDITION
    condition_applied VARCHAR(50),
    is_temporary BOOLEAN NOT NULL DEFAULT FALSE,
    substitutes_for TEXT,
    range VARCHAR(20),

    -- MODIFY_STAT (embedded modifier; see class javadoc for why this is not a feature_modifiers FK)
    modifier_target VARCHAR(30),
    modifier_operation VARCHAR(10),
    modifier_value INTEGER,
    modifier_value_expression TEXT,
    modifier_condition_stat VARCHAR(30),
    modifier_condition_comparator VARCHAR(5),
    modifier_condition_value INTEGER,

    -- PLAYER_CHOICE / any step forming part of a choice menu
    choice_group VARCHAR(100),
    choice_option VARCHAR(100),
    choice_picks INTEGER,
    choice_picks_expression TEXT,
    choice_allow_repeats BOOLEAN NOT NULL DEFAULT TRUE,

    -- NARRATIVE, and prose residue on any step
    "text" TEXT,

    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_modified_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_feature_action_steps_action FOREIGN KEY (feature_action_id)
        REFERENCES feature_actions(id) ON DELETE CASCADE,

    CONSTRAINT chk_feature_action_steps_step_type CHECK (step_type IN (
        'SPEND_RESOURCE', 'GAIN_RESOURCE', 'CLEAR_RESOURCE', 'ROLL', 'DAMAGE', 'APPLY_CONDITION',
        'MODIFY_STAT', 'NARRATIVE', 'SUMMON', 'GRANT_SPOTLIGHT', 'PLAYER_CHOICE', 'CRAFT',
        'NEGATE_EFFECT', 'RECLASSIFY_OUTCOME'
    )),
    CONSTRAINT chk_feature_action_steps_payer CHECK (payer IS NULL OR payer IN (
        'SELF', 'TARGET', 'ALLY', 'EACH_CREATURE_IN_AREA', 'GM'
    )),
    CONSTRAINT chk_feature_action_steps_roller CHECK (roller IS NULL OR roller IN (
        'SELF', 'TARGET', 'ALLY', 'EACH_CREATURE_IN_AREA', 'GM'
    )),
    CONSTRAINT chk_feature_action_steps_roll_type CHECK (roll_type IS NULL OR roll_type IN (
        'SPELLCAST', 'ATTACK', 'TRAIT', 'REACTION', 'FLAT'
    )),
    CONSTRAINT chk_feature_action_steps_trait CHECK ("trait" IS NULL OR "trait" IN (
        'AGILITY', 'STRENGTH', 'FINESSE', 'INSTINCT', 'PRESENCE', 'KNOWLEDGE'
    )),
    -- 5 values, strictly narrower than the Java Range enum: OUT_OF_RANGE is weapon-table-only
    -- and is not valid on a step (contract: closed.range).
    CONSTRAINT chk_feature_action_steps_range CHECK (range IS NULL OR range IN (
        'MELEE', 'VERY_CLOSE', 'CLOSE', 'FAR', 'VERY_FAR'
    )),
    CONSTRAINT chk_feature_action_steps_damage_type CHECK (damage_type IS NULL OR damage_type IN (
        'PHYSICAL', 'MAGIC', 'PHYSICAL_AND_MAGIC'
    )),
    CONSTRAINT chk_feature_action_steps_damage_scale CHECK (damage_scale IS NULL OR damage_scale IN (
        'FULL', 'HALF'
    )),
    CONSTRAINT chk_feature_action_steps_aggregation CHECK (aggregation IS NULL OR aggregation IN (
        'SUM', 'MAX'
    )),
    -- 22 values: the 21 already live on feature_modifiers.target, plus ADVANTAGE (contract 1.6.0)
    CONSTRAINT chk_feature_action_steps_modifier_target CHECK (modifier_target IS NULL OR modifier_target IN (
        'AGILITY', 'STRENGTH', 'FINESSE', 'INSTINCT', 'PRESENCE', 'KNOWLEDGE',
        'EVASION', 'MAJOR_DAMAGE_THRESHOLD', 'SEVERE_DAMAGE_THRESHOLD',
        'HIT_POINT_MAX', 'STRESS_MAX', 'HOPE_MAX', 'ARMOR_MAX', 'GOLD',
        'ATTACK_ROLL', 'DAMAGE_ROLL', 'PRIMARY_DAMAGE_ROLL', 'ARMOR_SCORE', 'PROFICIENCY',
        'BONUS_DOMAIN_CARD_SELECTIONS', 'BONUS_EXPERIENCE_MODIFIER', 'ADVANTAGE'
    )),
    CONSTRAINT chk_feature_action_steps_modifier_operation CHECK (modifier_operation IS NULL OR modifier_operation IN (
        'ADD', 'SET', 'MULTIPLY'
    )),
    CONSTRAINT chk_feature_action_steps_modifier_condition_stat CHECK (modifier_condition_stat IS NULL OR modifier_condition_stat IN (
        'STRESS_UNMARKED', 'HIT_POINTS_UNMARKED', 'HOPE', 'EQUIPPED_ARMOR'
    )),
    CONSTRAINT chk_feature_action_steps_modifier_condition_comparator CHECK (modifier_condition_comparator IS NULL OR modifier_condition_comparator IN (
        'EQ', 'NEQ', 'LT', 'LTE', 'GT', 'GTE'
    )),

    -- Mutually exclusive pairs the contract enforces (linter-side there; DB-side here)
    CONSTRAINT chk_feature_action_steps_amount_pair CHECK (
        amount IS NULL OR amount_expression IS NULL
    ),
    CONSTRAINT chk_feature_action_steps_damage_dice_count_pair CHECK (
        damage_dice_count IS NULL OR damage_dice_count_expression IS NULL
    ),
    CONSTRAINT chk_feature_action_steps_damage_modifier_pair CHECK (
        damage_modifier IS NULL OR damage_modifier_expression IS NULL
    ),
    CONSTRAINT chk_feature_action_steps_modifier_value_pair CHECK (
        modifier_value IS NULL OR modifier_value_expression IS NULL
    ),
    CONSTRAINT chk_feature_action_steps_choice_picks_pair CHECK (
        choice_picks IS NULL OR choice_picks_expression IS NULL
    ),
    -- modifier_condition is a 3-column gate: all set together, or none at all
    CONSTRAINT chk_feature_action_steps_modifier_condition_group CHECK (
        (modifier_condition_stat IS NULL) = (modifier_condition_comparator IS NULL)
        AND (modifier_condition_stat IS NULL) = (modifier_condition_value IS NULL)
    )
);

CREATE INDEX idx_feature_action_steps_action ON feature_action_steps(feature_action_id);
CREATE INDEX idx_feature_action_steps_step_type ON feature_action_steps(step_type);

-- ============================================================================
-- feature_action_step_materials: the repeating material bill of a CRAFT step
-- ============================================================================
CREATE TABLE feature_action_step_materials (
    id BIGSERIAL PRIMARY KEY,
    feature_action_step_id BIGINT NOT NULL,
    display_order INTEGER NOT NULL,
    resource VARCHAR(50),
    amount INTEGER NOT NULL,
    "text" TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_modified_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_feature_action_step_materials_step FOREIGN KEY (feature_action_step_id)
        REFERENCES feature_action_steps(id) ON DELETE CASCADE
);

CREATE INDEX idx_feature_action_step_materials_step ON feature_action_step_materials(feature_action_step_id);

-- Migration: create_character_sheet_card_state_tables
-- Created: Tue Dec 22 05:42:46 PM EST 2026

-- What a player has recorded on the cards their character holds. Keyed on the card and not on
-- character_sheet_domain_cards, whose rows are replaced each time the loadout is edited. Rows stay
-- when a card leaves the sheet, so undoing a level-up brings its state back.

CREATE TABLE character_sheet_action_states (
    id BIGSERIAL PRIMARY KEY,
    character_sheet_id BIGINT NOT NULL,
    card_id BIGINT NOT NULL,
    feature_action_id BIGINT NOT NULL,
    used INTEGER NOT NULL DEFAULT 0,
    active BOOLEAN NOT NULL DEFAULT FALSE,
    -- What was picked in a ONE_TIME_CHOICE action. An ID here can be of an Experience since deleted
    chosen_options VARCHAR(100)[] NOT NULL DEFAULT '{}',
    experience_ids BIGINT[] NOT NULL DEFAULT '{}',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_modified_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_cs_action_states_character_sheet FOREIGN KEY (character_sheet_id)
        REFERENCES character_sheets(id) ON DELETE CASCADE,
    CONSTRAINT fk_cs_action_states_card FOREIGN KEY (card_id)
        REFERENCES cards(id) ON DELETE CASCADE,
    CONSTRAINT fk_cs_action_states_feature_action FOREIGN KEY (feature_action_id)
        REFERENCES feature_actions(id) ON DELETE CASCADE,
    CONSTRAINT uq_cs_action_states UNIQUE (character_sheet_id, card_id, feature_action_id),
    CONSTRAINT chk_cs_action_states_used CHECK (used >= 0)
);

CREATE INDEX idx_cs_action_states_card ON character_sheet_action_states(card_id);
CREATE INDEX idx_cs_action_states_feature_action ON character_sheet_action_states(feature_action_id);

CREATE TABLE character_sheet_card_tokens (
    id BIGSERIAL PRIMARY KEY,
    character_sheet_id BIGINT NOT NULL,
    card_id BIGINT NOT NULL,
    tokens INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_modified_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_cs_card_tokens_character_sheet FOREIGN KEY (character_sheet_id)
        REFERENCES character_sheets(id) ON DELETE CASCADE,
    CONSTRAINT fk_cs_card_tokens_card FOREIGN KEY (card_id)
        REFERENCES cards(id) ON DELETE CASCADE,
    CONSTRAINT uq_cs_card_tokens UNIQUE (character_sheet_id, card_id),
    CONSTRAINT chk_cs_card_tokens_tokens CHECK (tokens >= 0)
);

CREATE INDEX idx_cs_card_tokens_card ON character_sheet_card_tokens(card_id);

-- Migration: create_journal_tables
-- Created: Sun Dec 27 01:36:14 AM EST 2026
--
-- A campaign's journal: pages, each made of parts, and who they are for.
--
-- audience of a page or part:
--   GM   - only those who run the campaign
--   ALL  - every player; on a part, everyone who has its page
--   SOME - the players with a row in journal_grants; rows are ignored for the other two
--
-- ids are random, so that they say nothing about pages somebody may not see.
-- Deleting is real deleting: everything that belongs to a page goes with it.

CREATE TABLE journal_pages (
    id VARCHAR(12) PRIMARY KEY,
    campaign_id BIGINT NOT NULL,

    kind VARCHAR(20) NOT NULL,
    title VARCHAR(200) NOT NULL,
    summary VARCHAR(300),
    -- CHARACTER: the player character. PERSON: the NPC, which players never learn of.
    character_sheet_id BIGINT,
    session_number INTEGER,
    session_date DATE,

    audience VARCHAR(4) NOT NULL,
    audience_at TIMESTAMP NOT NULL,

    version INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_modified_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_journal_page_campaign FOREIGN KEY (campaign_id)
        REFERENCES campaigns(id) ON DELETE CASCADE,
    CONSTRAINT fk_journal_page_character_sheet FOREIGN KEY (character_sheet_id)
        REFERENCES character_sheets(id) ON DELETE SET NULL,
    CONSTRAINT uq_journal_page_character_sheet UNIQUE (campaign_id, character_sheet_id),
    CONSTRAINT check_journal_page_kind
        CHECK (kind IN ('SESSION', 'PERSON', 'PLACE', 'QUEST', 'HISTORY', 'CHARACTER', 'FRAME',
                        'OTHER', 'MAP', 'PICTURE')),
    CONSTRAINT check_journal_page_audience CHECK (audience IN ('GM', 'ALL', 'SOME'))
);

CREATE INDEX idx_journal_pages_campaign_id ON journal_pages(campaign_id);
CREATE INDEX idx_journal_pages_character_sheet_id ON journal_pages(character_sheet_id);

CREATE TABLE journal_parts (
    id VARCHAR(12) PRIMARY KEY,
    page_id VARCHAR(12) NOT NULL,

    position INTEGER NOT NULL,
    heading VARCHAR(200),
    body TEXT NOT NULL,

    audience VARCHAR(4) NOT NULL,
    audience_at TIMESTAMP NOT NULL,

    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_modified_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_journal_part_page FOREIGN KEY (page_id)
        REFERENCES journal_pages(id) ON DELETE CASCADE,
    CONSTRAINT check_journal_part_audience CHECK (audience IN ('GM', 'ALL', 'SOME'))
);

CREATE INDEX idx_journal_parts_page_id ON journal_parts(page_id);

CREATE TABLE journal_grants (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    page_id VARCHAR(12),
    part_id VARCHAR(12),
    granted_at TIMESTAMP NOT NULL,

    CONSTRAINT fk_journal_grant_user FOREIGN KEY (user_id)
        REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_journal_grant_page FOREIGN KEY (page_id)
        REFERENCES journal_pages(id) ON DELETE CASCADE,
    CONSTRAINT fk_journal_grant_part FOREIGN KEY (part_id)
        REFERENCES journal_parts(id) ON DELETE CASCADE,
    CONSTRAINT check_journal_grant_target CHECK (num_nonnulls(page_id, part_id) = 1),
    CONSTRAINT uq_journal_grant_page_user UNIQUE (page_id, user_id),
    CONSTRAINT uq_journal_grant_part_user UNIQUE (part_id, user_id)
);

CREATE INDEX idx_journal_grants_user_id ON journal_grants(user_id);

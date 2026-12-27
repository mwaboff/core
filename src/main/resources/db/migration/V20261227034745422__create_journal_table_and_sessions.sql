-- Migration: create_journal_table_and_sessions
-- Created: Sun Dec 27 03:47:45 EST 2026
--
-- What happens in a campaign's journal while the group plays: the running session and its lines, what
-- is on the table, and whether players see the Fear.

ALTER TABLE campaigns ADD COLUMN fear_shared BOOLEAN NOT NULL DEFAULT FALSE;

-- A line is a short part of a session, written during play. The last two columns are for lines only:
-- the name the browser gave to the request that made it, so that a repeat is recognized, and the number
-- of its last change, so that an older one that arrives late is.
ALTER TABLE journal_parts ADD COLUMN is_line BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE journal_parts ADD COLUMN sent_key VARCHAR(36);
ALTER TABLE journal_parts ADD COLUMN step INTEGER NOT NULL DEFAULT 0;

-- One row for each campaign that needs one, so at most one session runs, one page is on the table and
-- one line is written live.
CREATE TABLE journal_state (
    campaign_id BIGINT PRIMARY KEY,
    running_page_id VARCHAR(12),
    shown_page_id VARCHAR(12),
    shown_at TIMESTAMP,
    live_line_id VARCHAR(12),
    -- When the live line was last heard of.
    live_at TIMESTAMP,

    CONSTRAINT fk_journal_state_campaign FOREIGN KEY (campaign_id)
        REFERENCES campaigns(id) ON DELETE CASCADE,
    CONSTRAINT fk_journal_state_running_page FOREIGN KEY (running_page_id)
        REFERENCES journal_pages(id) ON DELETE SET NULL,
    CONSTRAINT fk_journal_state_shown_page FOREIGN KEY (shown_page_id)
        REFERENCES journal_pages(id) ON DELETE SET NULL,
    CONSTRAINT fk_journal_state_live_line FOREIGN KEY (live_line_id)
        REFERENCES journal_parts(id) ON DELETE SET NULL
);

CREATE INDEX idx_journal_state_running_page_id ON journal_state(running_page_id);
CREATE INDEX idx_journal_state_shown_page_id ON journal_state(shown_page_id);
CREATE INDEX idx_journal_state_live_line_id ON journal_state(live_line_id);

-- What was on the table while a session ran.
CREATE TABLE journal_showings (
    session_page_id VARCHAR(12) NOT NULL,
    page_id VARCHAR(12) NOT NULL,
    shown_at TIMESTAMP NOT NULL,

    CONSTRAINT pk_journal_showings PRIMARY KEY (session_page_id, page_id),
    CONSTRAINT fk_journal_showing_session_page FOREIGN KEY (session_page_id)
        REFERENCES journal_pages(id) ON DELETE CASCADE,
    CONSTRAINT fk_journal_showing_page FOREIGN KEY (page_id)
        REFERENCES journal_pages(id) ON DELETE CASCADE
);

CREATE INDEX idx_journal_showings_page_id ON journal_showings(page_id);

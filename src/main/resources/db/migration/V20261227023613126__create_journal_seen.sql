-- Migration: create_journal_seen
-- Created: Sun Dec 27 02:36:13 EST 2026
--
-- When a player last opened a page of a campaign's journal. What they were given after that is new
-- to them.

CREATE TABLE journal_seen (
    user_id BIGINT NOT NULL,
    page_id VARCHAR(12) NOT NULL,
    seen_at TIMESTAMP NOT NULL,

    CONSTRAINT pk_journal_seen PRIMARY KEY (user_id, page_id),
    CONSTRAINT fk_journal_seen_user FOREIGN KEY (user_id)
        REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_journal_seen_page FOREIGN KEY (page_id)
        REFERENCES journal_pages(id) ON DELETE CASCADE
);

CREATE INDEX idx_journal_seen_page_id ON journal_seen(page_id);

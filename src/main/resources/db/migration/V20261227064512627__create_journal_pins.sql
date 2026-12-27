-- Migration: create_journal_pins
-- Created: Sun Dec 27 06:45:12 EST 2026
--
-- Pins on the maps of a campaign's journal. A pin has an audience of its own, as a part does: it can be
-- for fewer people than its map, never for more.

CREATE TABLE journal_pins (
    id VARCHAR(12) PRIMARY KEY,
    page_id VARCHAR(12) NOT NULL,

    -- From the left and from the top, as a share of the picture: a pin keeps its place when the map gets
    -- a picture of another size.
    x DOUBLE PRECISION NOT NULL,
    y DOUBLE PRECISION NOT NULL,
    label VARCHAR(80),
    -- One of JournalPinSign, which can grow without a migration.
    sign VARCHAR(20) NOT NULL,
    link_page_id VARCHAR(12),

    audience VARCHAR(4) NOT NULL,
    audience_at TIMESTAMP NOT NULL,

    created_at TIMESTAMP NOT NULL,

    CONSTRAINT fk_journal_pin_page FOREIGN KEY (page_id)
        REFERENCES journal_pages(id) ON DELETE CASCADE,
    CONSTRAINT fk_journal_pin_link_page FOREIGN KEY (link_page_id)
        REFERENCES journal_pages(id) ON DELETE SET NULL,
    CONSTRAINT check_journal_pin_place CHECK (x BETWEEN 0 AND 1 AND y BETWEEN 0 AND 1),
    CONSTRAINT check_journal_pin_audience CHECK (audience IN ('GM', 'ALL', 'SOME'))
);

CREATE INDEX idx_journal_pins_page_id ON journal_pins(page_id);
CREATE INDEX idx_journal_pins_link_page_id ON journal_pins(link_page_id);

ALTER TABLE journal_grants ADD COLUMN pin_id VARCHAR(12);
ALTER TABLE journal_grants ADD CONSTRAINT fk_journal_grant_pin FOREIGN KEY (pin_id)
    REFERENCES journal_pins(id) ON DELETE CASCADE;
ALTER TABLE journal_grants ADD CONSTRAINT uq_journal_grant_pin_user UNIQUE (pin_id, user_id);
ALTER TABLE journal_grants DROP CONSTRAINT check_journal_grant_target;
ALTER TABLE journal_grants ADD CONSTRAINT check_journal_grant_target
    CHECK (num_nonnulls(page_id, part_id, pin_id) = 1);

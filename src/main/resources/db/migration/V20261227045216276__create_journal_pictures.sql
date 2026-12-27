-- Migration: create_journal_pictures
-- Created: Sun Dec 27 04:52:16 EST 2026
--
-- Pictures of a campaign's journal. The files lie in a folder, named after the id; see PictureFolder.
-- A picture has no audience of its own: whoever sees a page or text that uses it sees the picture.

CREATE TABLE journal_pictures (
    id VARCHAR(12) PRIMARY KEY,
    campaign_id BIGINT NOT NULL,

    title VARCHAR(200) NOT NULL,
    width INTEGER NOT NULL,
    height INTEGER NOT NULL,
    -- Both files together, the large and the small one.
    size_bytes INTEGER NOT NULL,

    created_at TIMESTAMP NOT NULL,

    CONSTRAINT fk_journal_picture_campaign FOREIGN KEY (campaign_id)
        REFERENCES campaigns(id) ON DELETE CASCADE
);

CREATE INDEX idx_journal_pictures_campaign_id ON journal_pictures(campaign_id);

ALTER TABLE journal_pages ADD COLUMN picture_id VARCHAR(12);
ALTER TABLE journal_pages ADD CONSTRAINT fk_journal_page_picture FOREIGN KEY (picture_id)
    REFERENCES journal_pictures(id) ON DELETE SET NULL;

CREATE INDEX idx_journal_pages_picture_id ON journal_pages(picture_id);

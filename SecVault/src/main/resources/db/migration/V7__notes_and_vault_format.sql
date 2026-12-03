-- Encrypted notes.
CREATE TABLE notes
(
    id                    TEXT PRIMARY KEY,
    user_id               TEXT     NOT NULL,
    title                 TEXT     NOT NULL,
    content               TEXT     NOT NULL,
    favorite              INTEGER           DEFAULT 0,
    deleted               INTEGER           DEFAULT 0,
    creation_date_time    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by            TEXT,
    last_update_date_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updated_by       TEXT,
    version               INTEGER           DEFAULT 1,
    FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE INDEX idx_notes_user ON notes (user_id);

-- Which fields of a user's vault are encrypted:
--   NULL/1 = passwords, card numbers, CVCs and PINs (per-user salt)
--   2      = every stored field (names, usernames, emails, websites, categories, card notes and expiry dates)
-- The application upgrades a vault the next time its master password is entered.
ALTER TABLE users ADD COLUMN vault_format INTEGER NULL;

-- Email address the user confirmed for sharing the Google Drive backup folder.
ALTER TABLE google_drive_config ADD COLUMN share_email TEXT NULL;

-- Per-login group path ("Work/Servers"), tags (comma-separated), icon key and SSH agent settings (JSON).
-- All stored encrypted, like the other login fields.
ALTER TABLE passwords ADD COLUMN group_path TEXT NULL;
ALTER TABLE passwords ADD COLUMN tags TEXT NULL;
ALTER TABLE passwords ADD COLUMN icon TEXT NULL;
ALTER TABLE passwords ADD COLUMN ssh_agent TEXT NULL;

-- Files attached to a login. name is encrypted text; data is AES-GCM (12-byte IV + ciphertext + tag).
CREATE TABLE password_attachments
(
    id                 TEXT PRIMARY KEY,
    password_id        TEXT     NOT NULL,
    name               TEXT     NOT NULL,
    size               INTEGER  NOT NULL,
    data               BLOB     NOT NULL,
    created_date_time  DATETIME NOT NULL,
    FOREIGN KEY (password_id) REFERENCES passwords (id) ON DELETE CASCADE
);

CREATE INDEX idx_password_attachments_password ON password_attachments (password_id);

-- YubiKey HMAC-SHA1 challenge-response: the slot (1 or 2) and the current challenge (hex, not secret).
-- NULL challenge means no YubiKey is needed to unlock.
ALTER TABLE users ADD COLUMN yubikey_slot INTEGER NULL;
ALTER TABLE users ADD COLUMN yubikey_challenge TEXT NULL;

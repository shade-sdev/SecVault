-- Key derivation settings. NULL kdf means PBKDF2-HMAC-SHA256 with kdf_iterations (vaults before 0.7.0);
-- the application moves such a vault to Argon2id the next time its master password is entered.
ALTER TABLE users ADD COLUMN kdf TEXT NULL;
ALTER TABLE users ADD COLUMN kdf_memory_kib INTEGER NULL;
ALTER TABLE users ADD COLUMN kdf_parallelism INTEGER NULL;
-- 1 when unlocking also needs a key file.
ALTER TABLE users ADD COLUMN key_file_required INTEGER NOT NULL DEFAULT 0;
-- Minutes without input before the vault locks; 0 never locks on idle. NULL uses the default.
ALTER TABLE users ADD COLUMN auto_lock_minutes INTEGER NULL;
-- 1 to lock when Windows locks, sleeps or hibernates.
ALTER TABLE users ADD COLUMN lock_on_session_lock INTEGER NOT NULL DEFAULT 1;

-- Per-login notes, expiry date (yyyy-MM-dd) and custom fields (JSON list). All stored encrypted.
ALTER TABLE passwords ADD COLUMN notes TEXT NULL;
ALTER TABLE passwords ADD COLUMN expires TEXT NULL;
ALTER TABLE passwords ADD COLUMN custom_fields TEXT NULL;

-- Earlier versions of a login, kept when it is edited. Values are encrypted like the login itself.
CREATE TABLE password_history
(
    id                 TEXT PRIMARY KEY,
    password_id        TEXT     NOT NULL,
    name               TEXT     NOT NULL,
    username           TEXT,
    email              TEXT,
    password           TEXT     NOT NULL,
    website            TEXT,
    notes              TEXT,
    totp               TEXT,
    custom_fields      TEXT,
    changed_date_time  DATETIME NOT NULL,
    FOREIGN KEY (password_id) REFERENCES passwords (id) ON DELETE CASCADE
);

CREATE INDEX idx_password_history_password ON password_history (password_id);

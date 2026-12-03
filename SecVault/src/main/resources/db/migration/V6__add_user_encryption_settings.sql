-- Per-user key derivation settings.
-- NULL values mark a user whose vault still uses the legacy key derivation (salt = master password).
-- The application re-encrypts that user's data the next time the master password is entered.
ALTER TABLE users ADD COLUMN encryption_salt TEXT NULL;
ALTER TABLE users ADD COLUMN kdf_iterations INTEGER NULL;
ALTER TABLE users ADD COLUMN key_check TEXT NULL;

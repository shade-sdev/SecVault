-- Fingerprint (HMAC with the vault key) of the vault contents last written to the Google Drive backup file.
-- Lets a backup skip the upload when nothing changed since the last sync.
ALTER TABLE google_drive_config ADD COLUMN last_backup_hash TEXT NULL;

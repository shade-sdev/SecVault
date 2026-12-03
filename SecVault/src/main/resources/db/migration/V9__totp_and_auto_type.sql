-- Per-login TOTP secret (secret or otpauth:// link) and custom Auto-Type sequence. Both stored encrypted.
ALTER TABLE passwords ADD COLUMN totp TEXT NULL;
ALTER TABLE passwords ADD COLUMN auto_type TEXT NULL;

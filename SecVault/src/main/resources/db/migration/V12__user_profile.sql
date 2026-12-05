-- Profile shown in the app: display name, profile picture and the window background image with its look.
-- One row per user, created the first time the profile is saved. The Windows user name stays in users.user_name.
CREATE TABLE user_profile
(
    user_id            TEXT    NOT NULL PRIMARY KEY,
    display_name       TEXT    NULL,
    avatar             BLOB    NULL,
    background         BLOB    NULL,
    background_opacity REAL    NOT NULL DEFAULT 0.45,
    background_blur    INTEGER NOT NULL DEFAULT 18,
    updated_date_time  DATETIME NULL,
    FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

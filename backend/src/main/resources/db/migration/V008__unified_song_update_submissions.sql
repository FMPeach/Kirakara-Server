ALTER TABLE submissions DROP CONSTRAINT submissions_type_check;
ALTER TABLE submissions ADD CONSTRAINT submissions_type_check
    CHECK (type IN ('NEW_SONG', 'EDIT_METADATA', 'REPLACE_MEDIA', 'UPDATE_SONG'));

ALTER TABLE submissions DROP CONSTRAINT ck_submissions_target;
ALTER TABLE submissions ADD CONSTRAINT ck_submissions_target CHECK (
    (type = 'NEW_SONG' AND target_song_id IS NULL)
    OR (type IN ('EDIT_METADATA', 'REPLACE_MEDIA', 'UPDATE_SONG')
        AND target_song_id IS NOT NULL)
);

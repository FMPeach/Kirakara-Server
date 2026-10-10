ALTER SEQUENCE songs_id_seq START WITH 10001;

SELECT setval(
    'songs_id_seq'::regclass,
    GREATEST(
        COALESCE((SELECT MAX(id) FROM songs), 0),
        10000
    ),
    TRUE
);

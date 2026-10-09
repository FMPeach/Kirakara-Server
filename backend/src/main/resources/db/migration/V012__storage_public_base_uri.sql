ALTER TABLE storage_settings
    ADD COLUMN public_base_uri TEXT NOT NULL DEFAULT 'http://localhost:7392/'
        CHECK (btrim(public_base_uri) <> '');

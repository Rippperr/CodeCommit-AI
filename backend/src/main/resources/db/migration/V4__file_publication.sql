ALTER TABLE repositories ADD COLUMN writer_epoch bigint NOT NULL DEFAULT 0;
ALTER TABLE repository_files
    ADD COLUMN chunker_version integer NOT NULL DEFAULT 0,
    ADD COLUMN chunking_outcome varchar(32);


-- Add syntax-aware metadata to code chunks.

ALTER TABLE code_chunks
    ADD COLUMN chunk_type VARCHAR(50),
    ADD COLUMN symbol_name VARCHAR(255),
    ADD COLUMN parent_symbol VARCHAR(500),
    ADD COLUMN qualified_name VARCHAR(1000),
    ADD COLUMN segment_index INTEGER NOT NULL DEFAULT 0;

-- Index qualified names for symbol-based retrieval.
CREATE INDEX idx_code_chunks_qualified_name
    ON code_chunks(qualified_name);

-- Index chunk types for filtering.
CREATE INDEX idx_code_chunks_chunk_type
    ON code_chunks(chunk_type);

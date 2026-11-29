ALTER TABLE repositories
    ADD COLUMN owner_user_id UUID,
    ADD CONSTRAINT fk_repositories_owner_user
        FOREIGN KEY (owner_user_id) REFERENCES users(id) ON DELETE RESTRICT;

CREATE INDEX idx_repositories_owner_user_id
    ON repositories (owner_user_id)
    WHERE owner_user_id IS NOT NULL;

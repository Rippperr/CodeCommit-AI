CREATE TABLE users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email VARCHAR(254) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    role VARCHAR(20) NOT NULL DEFAULT 'USER',
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_users_email UNIQUE (email),
    CONSTRAINT chk_users_email_normalized
        CHECK (email = LOWER(BTRIM(email)) AND email <> ''),
    CONSTRAINT chk_users_display_name
        CHECK (display_name ~ '[^[:space:]]'),
    CONSTRAINT chk_users_password_hash
        CHECK (password_hash ~ '[^[:space:]]'),
    CONSTRAINT chk_users_role
        CHECK (role = 'USER')
);

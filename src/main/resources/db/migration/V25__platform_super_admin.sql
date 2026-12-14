-- Hidden per-company account that the platform owner acts through.
ALTER TABLE users ADD COLUMN platform_managed BOOLEAN NOT NULL DEFAULT FALSE;

CREATE UNIQUE INDEX uk_users_platform_managed_company
    ON users(company_id) WHERE platform_managed;

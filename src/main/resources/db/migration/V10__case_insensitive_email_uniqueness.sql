CREATE UNIQUE INDEX uk_users_email_case_insensitive ON users (lower(email));
CREATE UNIQUE INDEX uk_companies_email_case_insensitive ON companies (lower(email));

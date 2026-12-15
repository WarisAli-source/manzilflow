ALTER TABLE companies ADD COLUMN plan_paid_until DATE;
CREATE TABLE platform_audit_logs (
    id BIGSERIAL PRIMARY KEY, actor VARCHAR(100) NOT NULL, action VARCHAR(60) NOT NULL,
    company_id BIGINT, detail VARCHAR(500), created_by VARCHAR(255), created_at TIMESTAMP NOT NULL, updated_by VARCHAR(255), updated_at TIMESTAMP NOT NULL);
CREATE TABLE announcements (
    id BIGSERIAL PRIMARY KEY, message VARCHAR(500) NOT NULL, severity VARCHAR(10) NOT NULL,
    active BOOLEAN NOT NULL, expires_at TIMESTAMP, created_by VARCHAR(255), created_at TIMESTAMP NOT NULL, updated_by VARCHAR(255), updated_at TIMESTAMP NOT NULL);
CREATE TABLE subscription_payments (
    id BIGSERIAL PRIMARY KEY, company_id BIGINT NOT NULL REFERENCES companies(id),
    amount NUMERIC(12, 2) NOT NULL, months INTEGER NOT NULL, paid_on DATE NOT NULL,
    method VARCHAR(30) NOT NULL, reference VARCHAR(100), created_by VARCHAR(255), created_at TIMESTAMP NOT NULL, updated_by VARCHAR(255), updated_at TIMESTAMP NOT NULL);

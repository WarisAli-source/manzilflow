ALTER TABLE users ADD COLUMN driver_id BIGINT;

ALTER TABLE users
    ADD CONSTRAINT fk_users_driver FOREIGN KEY (driver_id) REFERENCES drivers(id);

ALTER TABLE users
    ADD CONSTRAINT uk_users_driver UNIQUE (driver_id);

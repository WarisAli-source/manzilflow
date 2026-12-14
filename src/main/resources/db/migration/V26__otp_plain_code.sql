-- Readable copy of each one-time code, filled only when OTP_STORE_PLAIN_TEXT=true.
ALTER TABLE otp_challenges ADD COLUMN plain_code VARCHAR(128);

-- Driver phone numbers are globally unique (OTP sign-in resolves a number
-- across all companies). Persist the normalised digits form
-- (PhoneNumbers.digits: strip non-digits, drop a leading 0 on 11-digit
-- numbers, prefix 91 to 10-digit numbers) and enforce it with a unique index.
--
-- SAFETY: this migration refuses to run if existing drivers already share a
-- normalised number, rather than deleting or merging real driver rows.
-- Before deploying, check for duplicates with:
--   SELECT normalised, count(*) FROM (
--     SELECT CASE
--       WHEN length(d) = 11 AND d LIKE '0%' THEN substring(d FROM 2)
--       WHEN length(d) = 10 THEN '91' || d
--       ELSE d END AS normalised
--     FROM (SELECT regexp_replace(phone_number, '\D', '', 'g') AS d FROM drivers) x
--   ) y GROUP BY normalised HAVING count(*) > 1;
-- Resolve any rows it returns (correct the number or deactivate/remove the
-- duplicate driver through the app), then deploy.
ALTER TABLE drivers ADD COLUMN normalised_phone_number VARCHAR(30);

UPDATE drivers SET normalised_phone_number = CASE
    WHEN length(digits) = 11 AND digits LIKE '0%' THEN substring(digits FROM 2)
    WHEN length(digits) = 10 THEN '91' || digits
    ELSE digits
END
FROM (SELECT id, regexp_replace(phone_number, '\D', '', 'g') AS digits FROM drivers) x
WHERE drivers.id = x.id;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM drivers
        GROUP BY normalised_phone_number
        HAVING count(*) > 1
    ) THEN
        RAISE EXCEPTION 'Duplicate normalised driver phone numbers exist; '
            'resolve duplicates before applying V38 (see migration header)';
    END IF;
END $$;

ALTER TABLE drivers ALTER COLUMN normalised_phone_number SET NOT NULL;
CREATE UNIQUE INDEX uk_drivers_normalised_phone
    ON drivers (normalised_phone_number);

-- Unguessable public tracking token. Shipment numbers are sequential, so
-- the public tracking endpoint now also requires this token. Existing
-- shipments are backfilled with a random token; public links without the
-- token stop working (deliberate security trade-off). Authenticated
-- shipment/customer responses expose publicTrackingToken so the frontend
-- can build shareable tracking links.
ALTER TABLE shipments ADD COLUMN public_tracking_token VARCHAR(64);

UPDATE shipments
SET public_tracking_token = replace(gen_random_uuid()::text, '-', '')
WHERE public_tracking_token IS NULL;

ALTER TABLE shipments ALTER COLUMN public_tracking_token SET NOT NULL;
CREATE UNIQUE INDEX uk_shipments_public_tracking_token
    ON shipments (public_tracking_token);

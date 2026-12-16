# ManzilFlow operations runbook

## Keep the free Render backend awake
Render free web services sleep after about 15 minutes without traffic (first request then takes 30 to 60 seconds).
1. Create a free job at cron-job.org or UptimeRobot.
2. GET `https://manzilflow.onrender.com/api/v1/health` every 14 minutes.
One always-awake service uses about 744 of the ~750 free instance-hours a month, so keep only one free service. For real customers use a paid instance (about 7 USD a month), which never sleeps and also allows SMTP.

## Error tracking (Sentry)
Backend: create a Sentry project (Java / Spring Boot), copy its DSN into the Render variable `SENTRY_DSN`. Leave it empty to disable. Optional: `SENTRY_ENVIRONMENT`.
Frontend: create a second Sentry project (React), put its DSN in the Vercel variable `VITE_SENTRY_DSN`, redeploy.

## Database backups (Neon)
Neon keeps a history window you can restore from (point-in-time restore). Check it once:
1. Neon console -> your project -> Backup & Restore (or Branches -> Restore).
2. Confirm the retention window shown for your plan.
3. Test it: create a branch from a time a few minutes ago (Restore -> "Create branch from a point in time"), connect to the branch URL with `psql`, run `select count(*) from shipments;`, then delete the branch.
Do the test after every big release. For an extra copy, run `pg_dump "$DATABASE_URL" > backup.sql` from your computer monthly and keep the file private (never in the public repo).

## Email delivery
Emails go through Brevo's HTTPS API (`BREVO_API_KEY`, `NOTIFICATIONS_EMAIL_FROM` must be a verified sender). If a send fails, it is stored in `email_outbox` and retried up to 5 times (sign-in codes only for 9 minutes). The super admin console has an **Email log** page to see failures and retry them. Brevo's own log is under Transactional -> Email -> Logs.

## Rate limits
Public sign-in endpoints allow 20 requests a minute per IP, tracking 60. Tune with `RATE_LIMIT_AUTH_PER_MINUTE`, `RATE_LIMIT_TRACKING_PER_MINUTE`, or turn off with `RATE_LIMIT_ENABLED=false`.

## Environment variables (summary)
`DATABASE_URL`-style Neon settings, `JWT_SECRET`, `CORS_ALLOWED_ORIGINS`, `FRONTEND_URL`, `SUPER_ADMIN_PHONES`, `SUPER_ADMIN_EMAIL`, `NOTIFICATIONS_EMAIL_ENABLED`, `NOTIFICATIONS_EMAIL_FROM`, `BREVO_API_KEY`, `SENTRY_DSN`, storage keys. Rotate any secret that was ever pasted in chat.

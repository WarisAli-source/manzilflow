# Deploying the backend on Render with Neon

Never commit passwords or keys. Enter them in the Render dashboard only.

## 1. Neon
1. Object Storage: create a private bucket named `manzilflow-documents`.
2. Credentials: create one with storage read and write access.
3. Database: copy the direct connection details (host without `-pooler`), which
   Flyway needs for migrations.

## 2. Render
1. New > Blueprint, pick this repository. `render.yaml` defines the service.
2. Fill in the values it asks for:

| Variable | Value |
| --- | --- |
| `DATABASE_URL` | `jdbc:postgresql://<direct-host>/neondb?sslmode=require&channelBinding=require` |
| `DATABASE_USERNAME`, `DATABASE_PASSWORD` | Neon database role and password, not inside the URL |
| `AWS_ENDPOINT_URL_S3` | Neon storage endpoint |
| `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY` | Neon storage credential |
| `DELIVERY_OTP_ENCRYPTION_KEY` | output of `openssl rand -base64 32` |
| `SUPER_ADMIN_PHONES` | platform owner number, for example `+919800000000` |
| `NOTIFICATIONS_EMAIL_ENABLED`, `NOTIFICATIONS_EMAIL_FROM`, `SMTP_HOST`, `SMTP_USERNAME`, `SMTP_PASSWORD` | needed for staff sign-in |
| `NOTIFICATIONS_SMS_ENABLED`, `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN`, `TWILIO_FROM_NUMBER` | needed for super admin, customer, and delivery codes |

3. Deploy, then open `https://<service>.onrender.com/api/v1/health`.

## Reading codes during testing
`OTP_STORE_PLAIN_TEXT=true` saves each code in `otp_challenges.plain_code`.
Anyone who can read the database can then sign in as any user, so set it to
`false` before real customers use the app, and clear the old values:

```sql
UPDATE otp_challenges SET plain_code = NULL;
```

## 3. Frontend
It is hosted at `https://manzilflow-front.vercel.app`, which `render.yaml`
already allows. In Vercel, set `VITE_API_BASE_URL` to the Render backend URL
(no trailing slash) and redeploy. `vercel.json` serves `index.html` for every
path so `/platform`, `/customer`, and `/track` work.

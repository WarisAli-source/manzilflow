# ManzilFlow local end-to-end guide

This is a copy/paste walkthrough for creating and logging in as a company
administrator, dispatcher, driver, and customer, then exercising a shipment
from creation through delivery. The sample accounts below are **local test
credentials only**. They are not pre-seeded: create them using the steps here.
Do not use these passwords outside a private local development environment.

## 1. Start the services

Keep the existing PostgreSQL data. Do **not** remove the database volume or run
`DROP DATABASE`, `docker compose down -v`, or a reset script. Flyway applies
additive schema changes; Hibernate is configured to validate the schema.

Start PostgreSQL, then start the backend from the repository root:

```bash
./mvnw spring-boot:run
```

Check that it is available:

```bash
curl http://localhost:8080/api/v1/health
```

Swagger is at <http://localhost:8080/swagger-ui/index.html>.

For customer phone verification, password reset, shipment invitations, and
delivery OTP SMS, configure Twilio and the persistent OTP encryption key in the
backend run configuration:

```text
NOTIFICATIONS_SMS_ENABLED=true
TWILIO_ACCOUNT_SID=<your Twilio account SID>
TWILIO_AUTH_TOKEN=<your Twilio auth token>
TWILIO_FROM_NUMBER=<your Twilio sender number>
DELIVERY_OTP_ENCRYPTION_KEY=<persistent Base64-encoded 32-byte key>
```

Generate the encryption key once with `openssl rand -base64 32`, then keep the
same value across application restarts. Store real Twilio credentials and the
key in your local IDE environment or secret store, not in this document or Git.
The key is required to issue customer verification, password-reset, and
delivery codes.

The `local` profile enables the OTP inbox by default; no SMTP or Twilio setup
is needed just to test login and copy OTPs. The local-only inbox key is:

```text
manzilflow-local-only-otp-inbox-key-change-before-production
```

The inbox is registered only with the `local` profile, requires this key, and
accepts loopback requests only. It shows the latest 50 challenges for an exact
phone number or email, with purpose, expiry, attempts, and validity status.
For local development only, new OTPs are also stored as plain text in
`otp_challenges.local_code`, so you can copy them directly from PostgreSQL:

```sql
SELECT purpose, recipient, local_code AS otp, expires_at, attempts, max_attempts
FROM otp_challenges
WHERE recipient = 'admin@manzilflow.local'
ORDER BY created_at DESC
LIMIT 20;
```

Rows created before these migrations have no `local_code`; request a fresh
OTP or shipment invitation.
Production leaves `local_code` null and keeps OTPs encrypted/hashed. This
predictable key and local encryption-key default are for local development
only. Production disables the inbox and uses separately managed secrets.

## 2. Local test account credentials

The username and password values below are examples to enter when creating
each account. You can change them, but use the chosen values consistently in
the login calls later.

| Account | Username | Local test password | Created by |
|---|---|---|---|
| Company admin | `admin@manzilflow.local` | `LocalAdmin-ChangeMe123!` | Company registration |
| Dispatcher | `dispatcher@manzilflow.local` | `LocalDispatcher-ChangeMe123!` | Admin creates a user |
| Driver | `driver@manzilflow.local` | `LocalDriver-ChangeMe123!` | Admin creates a user linked to a driver |
| Customer | Your verified E.164 phone, e.g. `+14155550123` | `LocalCustomer-ChangeMe123!` | Customer registration |

The customer phone must be a real phone you control and must be able to receive
SMS from your configured Twilio sender. Use that exact phone number on the
shipment and customer account.

If you already have a company or accounts in the database, do not register
duplicates: log in with the credentials you originally chose and continue
using those records. Passwords are stored as hashes and cannot be recovered
from the API or database. The sample passwords only work if you use them while
creating these local test accounts. Existing drivers and vehicles can be
listed with `GET /api/v1/drivers` and `GET /api/v1/vehicles`; use their returned
IDs rather than creating duplicate assets.

## 3. Create and log in as the company admin

Create the company and initial admin. This example registers the admin
credentials from the table:

```bash
curl -X POST http://localhost:8080/api/v1/auth/register \
  -H 'Content-Type: application/json' \
  -d '{
    "companyName": "ManzilFlow Local Test",
    "companyEmail": "office@manzilflow.local",
    "companyPhone": "555-0100",
    "address": "100 Local Test Street",
    "firstName": "Local",
    "lastName": "Admin",
    "email": "admin@manzilflow.local",
    "password": "LocalAdmin-ChangeMe123!"
  }'
```

The first registration response contains an access token and
`role: "COMPANY_ADMIN"`. Subsequent logins require password plus an email OTP:

```bash
curl -X POST http://localhost:8080/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{
    "email": "admin@manzilflow.local",
    "password": "LocalAdmin-ChangeMe123!"
  }'
```

This returns an OTP challenge, not a token. Copy the active `USER_LOGIN` code
from the local inbox and verify it:

```bash
curl -H 'X-Local-OTP-Key: manzilflow-local-only-otp-inbox-key-change-before-production' \
  'http://localhost:8080/api/v1/local/otp-inbox?recipient=admin%40manzilflow.local'

curl -X POST http://localhost:8080/api/v1/auth/verify-login \
  -H 'Content-Type: application/json' \
  -d '{"email":"admin@manzilflow.local","code":"<USER_LOGIN_CODE>"}'
```

Copy `accessToken` from the verification response and use it as
`<ADMIN_TOKEN>`. The OTP expires in 10 minutes and permits five attempts. A
token is not the password; repeat both login steps after it expires.

## 4. Create the driver, vehicle, dispatcher, and driver login

Create a driver record as the admin. Keep the returned driver `id`:

```bash
curl -X POST http://localhost:8080/api/v1/drivers \
  -H 'Authorization: Bearer <ADMIN_TOKEN>' \
  -H 'Content-Type: application/json' \
  -d '{
    "driverCode": "LOCAL-DRIVER-001",
    "firstName": "Local",
    "lastName": "Driver",
    "phoneNumber": "555-0123",
    "licenseNumber": "LOCAL-LICENSE-001",
    "licenseExpiryDate": "2030-12-31"
  }'
```

Create an active vehicle. Keep its returned `id` too:

```bash
curl -X POST http://localhost:8080/api/v1/vehicles \
  -H 'Authorization: Bearer <ADMIN_TOKEN>' \
  -H 'Content-Type: application/json' \
  -d '{
    "vehicleNumber": "LOCAL-TRUCK-001",
    "vehicleType": "TRUCK",
    "capacity": 5000,
    "registrationNumber": "LOCAL-REG-001",
    "insuranceExpiryDate": "2030-12-31"
  }'
```

Create the dispatcher:

```bash
curl -X POST http://localhost:8080/api/v1/users \
  -H 'Authorization: Bearer <ADMIN_TOKEN>' \
  -H 'Content-Type: application/json' \
  -d '{
    "firstName": "Local",
    "lastName": "Dispatcher",
    "email": "dispatcher@manzilflow.local",
    "password": "LocalDispatcher-ChangeMe123!",
    "role": "DISPATCHER"
  }'
```

Create the driver login using the driver record `id` from above:

```bash
curl -X POST http://localhost:8080/api/v1/users \
  -H 'Authorization: Bearer <ADMIN_TOKEN>' \
  -H 'Content-Type: application/json' \
  -d '{
    "firstName": "Local",
    "lastName": "Driver",
    "email": "driver@manzilflow.local",
    "password": "LocalDriver-ChangeMe123!",
    "role": "DRIVER",
    "driverId": 1
  }'
```

Replace `driverId: 1` if the driver response returned a different ID. This
driver user must be linked to an active driver to authenticate and update only
shipments assigned to that driver.

Staff login is two-step for dispatcher and driver as well. Start each login
with its email and password:

```bash
# Dispatcher
curl -X POST http://localhost:8080/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"dispatcher@manzilflow.local","password":"LocalDispatcher-ChangeMe123!"}'

# Driver
curl -X POST http://localhost:8080/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"driver@manzilflow.local","password":"LocalDriver-ChangeMe123!"}'
```

For each login, query the inbox using that account's email, then verify the
code:

```bash
curl -H 'X-Local-OTP-Key: manzilflow-local-only-otp-inbox-key-change-before-production' \
  'http://localhost:8080/api/v1/local/otp-inbox?recipient=dispatcher%40manzilflow.local'

curl -X POST http://localhost:8080/api/v1/auth/verify-login \
  -H 'Content-Type: application/json' \
  -d '{"email":"dispatcher@manzilflow.local","code":"<DISPATCHER_LOGIN_CODE>"}'

curl -H 'X-Local-OTP-Key: manzilflow-local-only-otp-inbox-key-change-before-production' \
  'http://localhost:8080/api/v1/local/otp-inbox?recipient=driver%40manzilflow.local'

curl -X POST http://localhost:8080/api/v1/auth/verify-login \
  -H 'Content-Type: application/json' \
  -d '{"email":"driver@manzilflow.local","code":"<DRIVER_LOGIN_CODE>"}'
```

Copy the `accessToken` from each verify response as `<DISPATCHER_TOKEN>` or
`<DRIVER_TOKEN>`.

## 5. Create, invite, and link a customer shipment

Create a shipment using the customer's real, verified phone in E.164 format.
Keep the returned shipment `id` and `shipmentNumber`.

```bash
curl -X POST http://localhost:8080/api/v1/shipments \
  -H 'Authorization: Bearer <ADMIN_TOKEN>' \
  -H 'Content-Type: application/json' \
  -d '{
    "customerName": "Local Test Customer",
    "customerPhone": "+14155550123",
    "pickupAddress": "10 Pickup Road",
    "deliveryAddress": "25 Delivery Avenue",
    "weight": 125,
    "description": "Local end-to-end test shipment",
    "estimatedDeliveryDate": "2030-12-31"
  }'
```

Replace `+14155550123` with your own SMS-capable number. Issue a one-time
invitation to that phone (replace `1` with the shipment ID):

```bash
curl -X PATCH http://localhost:8080/api/v1/shipments/1/customer-contact \
  -H 'Authorization: Bearer <ADMIN_TOKEN>' \
  -H 'Content-Type: application/json' \
  -d '{"customerPhone":"+14155550123"}'

curl -X POST http://localhost:8080/api/v1/shipments/1/customer-invitation \
  -H 'Authorization: Bearer <ADMIN_TOKEN>'
```

The invitation token can be copied locally from `otp_challenges.local_code`:

```sql
SELECT purpose, recipient, local_code AS invitation_token, expires_at
FROM otp_challenges
WHERE shipment_id = 1 AND purpose = 'SHIPMENT_INVITATION'
ORDER BY created_at DESC
LIMIT 1;
```

Register the customer using the same phone number and the customer password
from the credentials table:

```bash
curl -X POST http://localhost:8080/api/v1/customer/auth/register \
  -H 'Content-Type: application/json' \
  -d '{
    "phoneNumber": "+14155550123",
    "password": "LocalCustomer-ChangeMe123!"
  }'
```

Replace the phone in this command too. Enter the six-digit verification code
received by SMS, or retrieve it from the local inbox:

```bash
curl -H 'X-Local-OTP-Key: manzilflow-local-only-otp-inbox-key-change-before-production' \
  'http://localhost:8080/api/v1/local/otp-inbox?recipient=%2B14155550123'
```

Use the row whose purpose is `CUSTOMER_PHONE_VERIFICATION` and status is
`ACTIVE`.

```bash
curl -X POST http://localhost:8080/api/v1/customer/auth/verify-phone \
  -H 'Content-Type: application/json' \
  -d '{"phoneNumber":"+14155550123","code":"<PHONE_VERIFICATION_CODE>"}'
```

Phone verification completes registration and returns a customer access token.
For subsequent customer logins, submit the password to request a sign-in OTP:

```bash
curl -X POST http://localhost:8080/api/v1/customer/auth/login \
  -H 'Content-Type: application/json' \
  -d '{
    "phoneNumber": "+14155550123",
    "password": "LocalCustomer-ChangeMe123!"
  }'
```

The login response is an OTP challenge, not a token. Read the active
`CUSTOMER_LOGIN` code from the inbox and verify it:

```bash
curl -H 'X-Local-OTP-Key: manzilflow-local-only-otp-inbox-key-change-before-production' \
  'http://localhost:8080/api/v1/local/otp-inbox?recipient=%2B14155550123'

curl -X POST http://localhost:8080/api/v1/customer/auth/verify-login \
  -H 'Content-Type: application/json' \
  -d '{"phoneNumber":"+14155550123","code":"<CUSTOMER_LOGIN_CODE>"}'
```

Copy the `accessToken` from verification as `<CUSTOMER_TOKEN>`.

To test password reset, request a code, read the active
`CUSTOMER_PASSWORD_RESET` entry from the local inbox above, then submit it as
the `token` field:

```bash
curl -X POST http://localhost:8080/api/v1/customer/auth/forgot-password \
  -H 'Content-Type: application/json' \
  -d '{"phoneNumber":"+14155550123}'

curl -H 'X-Local-OTP-Key: manzilflow-local-only-otp-inbox-key-change-before-production' \
  'http://localhost:8080/api/v1/local/otp-inbox?recipient=%2B14155550123'

curl -X POST http://localhost:8080/api/v1/customer/auth/reset-password \
  -H 'Content-Type: application/json' \
  -d '{
    "phoneNumber": "+14155550123",
    "token": "<PASSWORD_RESET_CODE>",
    "newPassword": "LocalCustomer-NewPassword123!"
  }'
```

After reset, customer login also requires the new password and a fresh
`CUSTOMER_LOGIN` code.

Redeem the invitation token received by SMS:

```bash
curl -X POST http://localhost:8080/api/v1/customer/shipments/link \
  -H 'Authorization: Bearer <CUSTOMER_TOKEN>' \
  -H 'Content-Type: application/json' \
  -d '{"invitationToken":"<SHIPMENT_INVITATION_TOKEN>"}'
```

Now verify the customer sees only linked shipments:

```bash
curl http://localhost:8080/api/v1/customer/shipments \
  -H 'Authorization: Bearer <CUSTOMER_TOKEN>'
```

## 6. Assign and progress the shipment

Assign the shipment as admin or dispatcher. Replace IDs with the values from
the create responses:

```bash
curl -X POST http://localhost:8080/api/v1/shipments/1/assignment \
  -H 'Authorization: Bearer <ADMIN_TOKEN>' \
  -H 'Content-Type: application/json' \
  -d '{"driverId":1,"vehicleId":1,"remarks":"Local test assignment"}'
```

Progress the statuses in order. Use the assigned driver's token to exercise
driver authorization. The body works the same at each status:

```bash
curl -X PATCH http://localhost:8080/api/v1/shipments/1/status \
  -H 'Authorization: Bearer <DRIVER_TOKEN>' \
  -H 'Content-Type: application/json' \
  -d '{"status":"ACCEPTED","remarks":"Driver accepted"}'
```

Repeat with each next status:

```text
PICKED_UP
IN_TRANSIT
OUT_FOR_DELIVERY
```

On transition to `OUT_FOR_DELIVERY`, the system generates and SMSes a
six-hour delivery OTP. It is visible only to the authenticated customer.
For local copy/paste testing, query the same inbox and use the active
`SHIPMENT_DELIVERY` row:

```bash
curl -H 'X-Local-OTP-Key: manzilflow-local-only-otp-inbox-key-change-before-production' \
  'http://localhost:8080/api/v1/local/otp-inbox?recipient=%2B14155550123'
```

The normal customer tracker remains the only non-local API response that
includes the active delivery code:

```bash
curl http://localhost:8080/api/v1/customer/shipments/1 \
  -H 'Authorization: Bearer <CUSTOMER_TOKEN>'
```

The same OTP must be entered by the driver to confirm delivery. First upload
delivery proof (replace the file path with a real JPG, PNG, or PDF):

```bash
curl -X POST http://localhost:8080/api/v1/shipments/1/documents \
  -H 'Authorization: Bearer <DRIVER_TOKEN>' \
  -F 'documentType=DELIVERY_PROOF' \
  -F 'file=@/path/to/delivery-proof.jpg'
```

Upload the customer's signature the same way:

```bash
curl -X POST http://localhost:8080/api/v1/shipments/1/documents \
  -H 'Authorization: Bearer <DRIVER_TOKEN>' \
  -F 'documentType=SIGNATURE' \
  -F 'file=@/path/to/signature.png'
```

Then confirm delivery:

```bash
curl -X PATCH http://localhost:8080/api/v1/shipments/1/status \
  -H 'Authorization: Bearer <DRIVER_TOKEN>' \
  -H 'Content-Type: application/json' \
  -d '{
    "status": "DELIVERED",
    "deliveryOtp": "<OTP_FROM_CUSTOMER_TRACKER>",
    "remarks": "Received by customer"
  }'
```

Delivery is rejected without a valid OTP, a `DELIVERY_PROOF` document, and a
`SIGNATURE` document. OTPs expire after six hours, are single-use, and
have attempt and resend limits. Public tracking must never show the OTP:

```bash
curl http://localhost:8080/api/v1/tracking/<SHIPMENT_NUMBER>
```

## 7. Test customer concerns

As the customer, raise a concern against the linked shipment:

```bash
curl -X POST http://localhost:8080/api/v1/customer/shipments/1/concerns \
  -H 'Authorization: Bearer <CUSTOMER_TOKEN>' \
  -H 'Content-Type: application/json' \
  -d '{
    "category": "OTHER",
    "description": "This is a local end-to-end test concern."
  }'
```

As admin or dispatcher, view the queue and reply. Replace the concern ID:

```bash
curl http://localhost:8080/api/v1/concerns?status=OPEN \
  -H 'Authorization: Bearer <ADMIN_TOKEN>'

curl -X PATCH http://localhost:8080/api/v1/concerns/1 \
  -H 'Authorization: Bearer <ADMIN_TOKEN>' \
  -H 'Content-Type: application/json' \
  -d '{
    "status": "IN_PROGRESS",
    "companyResponse": "We received your test concern."
  }'
```

The customer can check their own concern history:

```bash
curl http://localhost:8080/api/v1/customer/concerns \
  -H 'Authorization: Bearer <CUSTOMER_TOKEN>'
```

Each concern response includes a chronological `timeline` showing creation,
status changes, company replies, and assignments. Existing concerns receive a
best-effort baseline from their saved timestamps; any transition history that
was not previously stored cannot be recovered.

## 8. Optional smoke checks

Submit a driver location update for the assigned shipment:

```bash
curl -X POST http://localhost:8080/api/v1/tracking/locations \
  -H 'Authorization: Bearer <DRIVER_TOKEN>' \
  -H 'Content-Type: application/json' \
  -d '{
    "shipmentId": 1,
    "latitude": 37.7749,
    "longitude": -122.4194,
    "accuracyMeters": 15,
    "estimatedArrivalAt": "2030-12-31T18:30:00Z"
  }'
```

Create an invoice for the shipment as admin:

```bash
curl -X POST http://localhost:8080/api/v1/invoices \
  -H 'Authorization: Bearer <ADMIN_TOKEN>' \
  -H 'Content-Type: application/json' \
  -d '{
    "shipmentId": 1,
    "invoiceDate": "2026-12-12",
    "amount": 100,
    "tax": 0,
    "currencyCode": "USD",
    "paymentTermsDays": 30
  }'
```

The shipment can have only one invoice. If an invoice already exists, use
`GET /api/v1/invoices` instead of creating another.

## Login reference

| Role | Login endpoint | Username field |
|---|---|---|
| Company admin, dispatcher, driver | `POST /api/v1/auth/login` | `email` |
| Customer | `POST /api/v1/customer/auth/login` | `phoneNumber` (E.164) |

Each password login returns an OTP challenge, not an `accessToken`. Staff
receive `USER_LOGIN` codes by email; customers receive `CUSTOMER_LOGIN` codes
by SMS. Submit the code to the corresponding `/verify-login` endpoint to get
the JWT. For local testing, retrieve codes through the inbox commands above.
Registration and customer phone verification still return a token directly;
subsequent logins require password plus OTP. Admin tokens cannot be used to
verify customer-only data isolation.

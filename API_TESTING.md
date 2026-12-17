# API Testing in Postman

Base URL:

```text
http://localhost:8080
```

For JSON requests, select **Body → raw → JSON** and set `Content-Type` to
`application/json`. For authenticated endpoints, select **Authorization →
Bearer Token** and paste the `accessToken` returned by registration or login
verification.

## Swagger UI

Open `http://localhost:8080/swagger-ui/index.html` to explore and call the API.
Use **Authorize** to enter a JWT for protected endpoints.

For production, activate the `prod` Spring profile and provide `DATABASE_URL`,
`DATABASE_USERNAME`, `DATABASE_PASSWORD`, `JWT_SECRET` (at least 32 bytes),
`DOCUMENT_STORAGE_LOCATION`, and `CORS_ALLOWED_ORIGINS` as environment
variables. API docs are disabled by default in that profile; set
`OPENAPI_ENABLED=true` only when they should be exposed.

Invoice defaults use `INVOICE_DEFAULT_CURRENCY`, `INVOICE_DEFAULT_TAX_RATE`,
and `INVOICE_DEFAULT_TERMS_DAYS`. Email notifications require SMTP settings
(`SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`,
`NOTIFICATIONS_EMAIL_FROM`) and `NOTIFICATIONS_EMAIL_ENABLED=true`. SMS
notifications require `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN`,
`TWILIO_FROM_NUMBER`, and `NOTIFICATIONS_SMS_ENABLED=true`.

## Health

### Check API health

**GET** `/api/v1/health`

No authentication or request body is required.

Expected response:

```json
{
  "status": "UP"
}
```

## Authentication

### Register a company and its first admin

**POST** `/api/v1/auth/register`

No authentication is required. All fields below are required except `gstNumber`.
Use an email address not already registered.

```json
{
  "companyName": "Test Logistics",
  "companyEmail": "office@testlogistics.com",
  "companyPhone": "555-0100",
  "gstNumber": "GST123",
  "address": "123 Main Street",
  "firstName": "Test",
  "lastName": "Admin",
  "email": "admin@testlogistics.com",
  "password": "password123"
}
```

Expected status: `201 Created`. The response contains an `accessToken` and the
new admin's details. Copy the token for the authenticated requests below.

### Log in with email OTP

**POST** `/api/v1/auth/login`

No authentication is required.

```json
{
  "email": "admin@testlogistics.com",
  "password": "password123"
}
```

Expected status: `202 Accepted`; this starts a login challenge and does not
return a token. The code is sent to the user's email. With the default `local`
profile, retrieve it using the local-only key:

```text
GET /api/v1/local/otp-inbox?recipient=admin%40testlogistics.com
X-Local-OTP-Key: manzilflow-local-only-otp-inbox-key-change-before-production
```

No Bearer token is required for the local inbox; it is protected by the key
and loopback-only checks. Verify the code:

**POST** `/api/v1/auth/verify-login`

```json
{
  "email": "admin@testlogistics.com",
  "code": "123456"
}
```

Copy `accessToken` from the verification response.

### Log out

**POST** `/api/v1/auth/logout`

Requires a Bearer token. No request body is required.

Expected status: `204 No Content`.

## Company

All company endpoints require a Bearer token. `GET` is available to company
users; `PUT` requires the `COMPANY_ADMIN` role.

### View the authenticated user's company

**GET** `/api/v1/company`

No request body is required.

### Update the authenticated user's company

**PUT** `/api/v1/company`

All fields are required except `gstNumber`.

```json
{
  "companyName": "Test Logistics Updated",
  "email": "office@testlogistics.com",
  "phone": "555-0101",
  "gstNumber": "GST456",
  "address": "456 New Street"
}
```

## Users

All user endpoints require a Bearer token for a `COMPANY_ADMIN`. User records
are scoped to the admin's company.

### List users

**GET** `/api/v1/users`

No request body is required.

### Create a user

**POST** `/api/v1/users`

All fields except `driverId` are required. Password must be at least 8
characters. `role` must be `COMPANY_ADMIN`, `DISPATCHER`, or `DRIVER`.

```json
{
  "firstName": "Sam",
  "lastName": "Dispatcher",
  "email": "dispatcher@testlogistics.com",
  "password": "password123",
  "role": "DISPATCHER",
  "driverId": null
}
```

Expected status: `201 Created`.

When creating a user with role `DRIVER`, set `driverId` to an active driver
record in the same company. For other roles, omit it or set it to `null`.

### Update a user

**PUT** `/api/v1/users/{id}`

Replace `{id}` with the user's ID. `firstName`, `lastName`, `email`, `role`, and
`enabled` are required. `password` is optional; if provided, it must be at least
8 characters. Use one of the supported roles listed above.

```json
{
  "firstName": "Sam",
  "lastName": "Dispatcher",
  "email": "dispatcher@testlogistics.com",
  "role": "DISPATCHER",
  "enabled": true,
  "driverId": null
}
```

When the user's role is `DRIVER`, provide the ID of an active driver in the
company. For other roles, use `null`.

### Disable a user

**DELETE** `/api/v1/users/{id}`

Replace `{id}` with the user's ID. No request body is required.

Expected status: `204 No Content`.

## Drivers

Driver endpoints are scoped to the authenticated user's company. `GET` list
and detail are available to `COMPANY_ADMIN` and `DISPATCHER`; creating,
updating, and deactivating drivers require `COMPANY_ADMIN`.

### List drivers

**GET** `/api/v1/drivers`

No request body is required.

### View a driver

**GET** `/api/v1/drivers/{id}`

Replace `{id}` with the driver's ID. No request body is required.

### Create a driver

**POST** `/api/v1/drivers`

All fields are required. Dates use the `YYYY-MM-DD` format. Driver codes must
be unique within the company.

```json
{
  "driverCode": "DRV-001",
  "firstName": "Alex",
  "lastName": "Driver",
  "phoneNumber": "555-0123",
  "licenseNumber": "LIC-123456",
  "licenseExpiryDate": "2028-12-31"
}
```

Expected status: `201 Created`.

### Update a driver

**PUT** `/api/v1/drivers/{id}`

Replace `{id}` with the driver's ID. Send all fields from the create request.

### Deactivate a driver

**DELETE** `/api/v1/drivers/{id}`

Replace `{id}` with the driver's ID. No request body is required. This
deactivates the driver without deleting the record.

Expected status: `204 No Content`.

## Vehicles

Vehicle endpoints are scoped to the authenticated user's company. `GET` list
and detail are available to `COMPANY_ADMIN` and `DISPATCHER`; creating,
updating, and deactivating vehicles require `COMPANY_ADMIN`.

### List vehicles

**GET** `/api/v1/vehicles`

No request body is required.

### View a vehicle

**GET** `/api/v1/vehicles/{id}`

Replace `{id}` with the vehicle's ID. No request body is required.

### Create a vehicle

**POST** `/api/v1/vehicles`

All fields are required. Capacity must be greater than zero. Dates use the
`YYYY-MM-DD` format. Vehicle and registration numbers must each be unique
within the company.

```json
{
  "vehicleNumber": "TRUCK-001",
  "vehicleType": "Truck",
  "capacity": 12000.0,
  "registrationNumber": "ABC-1234",
  "insuranceExpiryDate": "2028-12-31"
}
```

Expected status: `201 Created`.

### Update a vehicle

**PUT** `/api/v1/vehicles/{id}`

Replace `{id}` with the vehicle's ID. Send all fields from the create request.

### Deactivate a vehicle

**DELETE** `/api/v1/vehicles/{id}`

Replace `{id}` with the vehicle's ID. No request body is required. This
deactivates the vehicle without deleting the record.

Expected status: `204 No Content`.

## Shipments

Shipment management endpoints require a Bearer token. Company admins and
dispatchers can create, assign, and view shipments. Drivers can view only their
assigned shipments and update their status. A driver login must be linked to
its driver record by setting `driverId` when creating/updating that user.

### Create a shipment

**POST** `/api/v1/shipments`

Required fields: customer name/phone, pickup and delivery addresses, and
positive weight. `description` and `remarks` are optional.

```json
{
  "customerName": "Jane Customer",
  "customerPhone": "+14155550199",
  "pickupAddress": "10 Pickup Road",
  "deliveryAddress": "25 Delivery Avenue",
  "weight": 750.0,
  "description": "Palletized goods",
  "remarks": "Handle with care",
  "estimatedDeliveryDate": "2026-12-20"
}
```

The response contains the generated shipment number, initial `CREATED` status,
and status timeline. Expected status: `201 Created`.

### List shipments

**GET** `/api/v1/shipments`

No request body is required. Drivers see only shipments assigned to their
linked driver profile.

### View a shipment and its timeline

**GET** `/api/v1/shipments/{id}`

Replace `{id}` with the shipment's ID. No request body is required.

### Assign a driver and vehicle

**POST** `/api/v1/shipments/{id}/assignment`

Only created or assigned shipments can be assigned/reassigned. The driver and
vehicle must be active and belong to the same company.

```json
{
  "driverId": 1,
  "vehicleId": 1,
  "remarks": "Assigned for morning delivery"
}
```

Successful assignment changes status to `ASSIGNED` and adds a history entry.

### Update shipment status

**PATCH** `/api/v1/shipments/{id}/status`

Send the next allowed status and optional remarks. Valid transitions are
`ASSIGNED → ACCEPTED → PICKED_UP → IN_TRANSIT → OUT_FOR_DELIVERY → DELIVERED`.
Admins/dispatchers can also cancel non-terminal shipments. Drivers can progress
only shipments assigned to their linked profile and cannot cancel shipments.

```json
{
  "status": "ACCEPTED",
  "remarks": "Assignment accepted"
}
```

`DELIVERED` also requires `deliveryOtp`, an uploaded `DELIVERY_PROOF` document,
and an uploaded `SIGNATURE` document. Each successful status change is added to
the shipment timeline.

### Publicly track a shipment

**GET** `/api/v1/tracking/{shipmentNumber}?token={publicTrackingToken}`

Replace `{shipmentNumber}` with the generated shipment number, for example
`SHP-20260001`, and `token` with the `publicTrackingToken` from the shipment
response. No authentication or request body is required; without the token
(or with a wrong one) the response is 404, because shipment numbers are
sequential. The public response includes status and timeline only — never
pickup/delivery addresses, customer contact, or driver positions.

## Invoices

Invoice reads are available to company admins and dispatchers. Creating an
invoice and changing payment status require a company admin. A shipment can
have one invoice and must not be cancelled.

### Create an invoice

**POST** `/api/v1/invoices`

```json
{
  "shipmentId": 1,
  "invoiceDate": "2026-12-11",
  "amount": 1000.00,
  "tax": 180.00
}
```

The API generates the invoice number, computes `totalAmount`, and starts
payment status at `PENDING`.

### List invoices

**GET** `/api/v1/invoices`

### View an invoice

**GET** `/api/v1/invoices/{id}`

### Update payment status

**PATCH** `/api/v1/invoices/{id}/payment-status`

Allowed transitions are `PENDING` to `PAID` or `OVERDUE`, and `OVERDUE` to
`PAID`.

```json
{
  "status": "PAID"
}
```

## Dashboards

Dashboard endpoints are company-scoped and require a Bearer token.

### Admin metrics

**GET** `/api/v1/dashboard/admin`

Requires `COMPANY_ADMIN`. Revenue is the sum of invoices; pending payment amount
is the unpaid balance of `PENDING`, `PARTIALLY_PAID`, and `OVERDUE` invoices.

### Dispatcher metrics

**GET** `/api/v1/dashboard/dispatcher`

Available to company admins and dispatchers. Today's shipment counts use UTC;
delays are active shipments with an estimated delivery date before today's UTC
date.

## Shipment documents

Documents are stored under the configured local storage directory (default
`./uploads`) and are accessible only to users from the shipment's company.
Uploads accept JPG, JPEG, PNG, or PDF files up to 10 MB. The file's extension,
content type, and file signature must match.

### Upload shipment proof

**POST** `/api/v1/shipments/{shipmentId}/documents`

In Postman, choose **Body → form-data** and add:

| Key | Type | Value |
| --- | --- | --- |
| `documentType` | Text | `PICKUP_PROOF`, `DELIVERY_PROOF`, or `INVOICE` |
| `file` | File | Select a supported file |

Admins and dispatchers can upload all supported document types. Drivers can
upload pickup or delivery proof only for shipments assigned to their linked
driver profile.

### List shipment documents

**GET** `/api/v1/shipments/{shipmentId}/documents`

Returns document metadata for the shipment. No request body is required.

### Download a document

**GET** `/api/v1/documents/{documentId}/download`

Replace `{documentId}` with the ID returned by upload/list. The file downloads
as an attachment.

### Delete a document

**DELETE** `/api/v1/documents/{documentId}`

Requires a `COMPANY_ADMIN` Bearer token. Deletes the document and its stored
file. No request body is required. Expected status: `204 No Content`.

## Shipment search, live tracking, and dispatch

### Search shipments

**GET** `/api/v1/shipments?status=IN_TRANSIT&fromDate=2026-12-01&toDate=2026-12-31&driverId=1&vehicleId=2&page=0&size=20&sortBy=createdAt&direction=desc`

All filters are optional. `page` is zero-based; `size` must be 1-100. Dates
filter shipment creation timestamps in UTC. Valid sort fields are `createdAt`,
`shipmentNumber`, `status`, and `estimatedDeliveryDate`. The response is a page
object with `content`, `totalElements`, `totalPages`, `number`, and `size`.
Driver accounts can only query their linked driver's shipments.

### Submit driver location

**POST** `/api/v1/tracking/locations`

Requires a driver Bearer token and an active shipment assigned to that driver.

```json
{
  "shipmentId": 1,
  "latitude": 37.7749,
  "longitude": -122.4194,
  "accuracyMeters": 15.0,
  "estimatedArrivalAt": "2026-12-20T18:30:00Z"
}
```

Public `GET /api/v1/tracking/{shipmentNumber}?token={publicTrackingToken}`
returns status and timeline only, never driver positions. Up to 100 newest-first points are available at
`GET /api/v1/tracking/{shipmentNumber}/locations` with a company admin,
dispatcher, or assigned driver token.

### Check driver and vehicle availability

**GET** `/api/v1/dispatch/availability`

Requires a company admin or dispatcher token. Returns whether each active
driver/vehicle is available, plus license/insurance expiry alerts. Assignment
requests reject assets with active conflicting assignments or expired documents.

## Proof of delivery, payments, and audit history

Before marking the shipment `DELIVERED`, upload its `DELIVERY_PROOF` and
`SIGNATURE` documents using
`POST /api/v1/shipments/{shipmentId}/documents`. After delivery, record the
proof metadata:

**POST** `/api/v1/shipments/{shipmentId}/proof-of-delivery`

```json
{
  "deliveryDocumentId": 12,
  "signatureDocumentId": 13,
  "recipientName": "Jane Customer",
  "deliveredAt": "2026-12-20T18:25:00Z",
  "latitude": 37.7749,
  "longitude": -122.4194
}
```

Invoices accept optional `dueDate`, `paymentTermsDays`, `taxRate`, and
`currencyCode` when created. An explicit `taxRate` calculates tax from the
invoice amount; otherwise the explicit `tax` amount is used, or the configured
default rate if `tax` is omitted.

Record a payment (company admin only) to create a receipt:

**POST** `/api/v1/invoices/{id}/payments`

```json
{
  "amount": 500.00,
  "paymentDate": "2026-12-12",
  "paymentMethod": "BANK_TRANSFER",
  "reference": "BANK-REF-123"
}
```

Use `GET /api/v1/invoices/{id}/payments` to list receipts and
`GET /api/v1/invoices/{id}/history` to view actor-linked invoice changes.
Shipment status actor IDs are included in the shipment timeline;
`GET /api/v1/shipments/{id}/assignment-history` returns driver/vehicle
assignment changes with actor IDs.

## Common responses

- `400 Bad Request`: invalid request data, duplicate company/user email, or
  duplicate driver code or vehicle/registration number within the company.
- `401 Unauthorized`: missing/invalid token or invalid login credentials.
- `403 Forbidden`: authenticated user does not have the required role.
- `413 Payload Too Large`: upload exceeds the 10 MB request limit.
- `404 Not Found` may be returned by the framework for an unknown route.

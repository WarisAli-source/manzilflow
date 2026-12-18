# Backend API Handoff for Frontend Agent

Use this document with `RePRODUCT_REQUIREMENTS.md` to implement the Manzilflow
frontend. It describes the backend that exists now; do not assume endpoints or
fields beyond those listed here. The backend is a Spring Boot API. Frontend
stack requested by the product requirements: React, TypeScript, and Material UI.

## Local development

- API base URL: `http://localhost:8080`
- Swagger UI: `http://localhost:8080/swagger-ui/index.html`
- OpenAPI JSON: `http://localhost:8080/v3/api-docs`
- Start backend from the repository root with `./mvnw spring-boot:run`.
- The default local profile connects to PostgreSQL at `localhost:5432` using
  database, username, and password `manzilflow`.
- Frontend should read the API base URL from its own environment configuration,
  e.g. `VITE_API_BASE_URL`, rather than hard-coding it throughout components.

## API conventions

- API paths are prefixed with `/api/v1`.
- JSON request bodies use `Content-Type: application/json`.
- Authenticated requests use `Authorization: Bearer <accessToken>`.
- Dates are ISO-8601 strings (`YYYY-MM-DD`); timestamps are ISO-8601 instants.
- IDs are numeric database IDs. Use those IDs for update, assignment, and detail
  routes; shipment and invoice numbers are display/tracking identifiers.
- Most collection routes return JSON arrays. Shipment listing returns a
  Spring `Page` response with `content`, `totalElements`, `totalPages`,
  `number`, and `size`.
- `POST` creates resources and generally returns `201`; `DELETE` deactivations
  and logout return `204` with no body.

## Authentication and authorization

Public endpoints:

- `POST /api/v1/auth/register`
- `POST /api/v1/auth/login`
- `POST /api/v1/auth/verify-login`
- `GET /api/v1/health`
- `GET /api/v1/tracking/{shipmentNumber}?token={publicTrackingToken}`

Registration creates a company and its first `COMPANY_ADMIN`. Registration
returns an `accessToken`; login requires a password followed by an email OTP.
`POST /api/v1/auth/login` returns `202 Accepted` with a challenge and no token.
Submit the code to `POST /api/v1/auth/verify-login` to receive the regular auth
response and JWT. The token expires after 24 hours by default.
`POST /api/v1/auth/logout` revokes the current token; clear it from frontend
state after a successful logout.

Roles:

- `COMPANY_ADMIN`: manage company, users, drivers, vehicles, invoices; manage
  and view shipments and dashboards.
- `DISPATCHER`: view company, drivers, vehicles, shipments, invoices, and
  dispatcher dashboard; create/assign shipments and update shipment statuses.
- `DRIVER`: view their assigned shipments, update assigned shipment statuses,
  submit location updates, and upload pickup/delivery/signature proof. The user
  account must be linked to an active driver using `driverId`.

The backend scopes business data to the authenticated user's company. The UI
should still hide actions the current role cannot perform; API authorization is
the enforcement layer.

## Implemented pages and API operations

### Authentication

- Register company: `POST /api/v1/auth/register`
- Login: `POST /api/v1/auth/login`
- Verify login code: `POST /api/v1/auth/verify-login`
- Logout: `POST /api/v1/auth/logout`

Register body:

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

Login body:

```json
{
  "email": "admin@testlogistics.com",
  "password": "password123"
}
```

Login returns `202 Accepted` with `email`, `role`, and `expiresAt`; it does not
return a token until OTP verification. Verify with:

```json
{
  "email": "admin@testlogistics.com",
  "code": "123456"
}
```

Registration and successful login verification return this auth response:

```json
{
  "accessToken": "<jwt>",
  "companyId": 1,
  "email": "admin@testlogistics.com",
  "firstName": "Test",
  "lastName": "Admin",
  "role": "COMPANY_ADMIN"
}
```

Recommended frontend behavior: keep the token in application auth state, attach
it to API requests, handle `401` by clearing auth state and returning to login,
and do not treat client-side role checks as a security boundary.

### Company

- View: `GET /api/v1/company`
- Update: `PUT /api/v1/company` (`COMPANY_ADMIN`)

Company response fields: `id`, `name`, `email`, `phone`, `gstNumber`, `address`,
`active`. Update body fields: `companyName`, `email`, `phone`, `gstNumber`
(optional), `address`.

### Users

- List: `GET /api/v1/users`
- Create: `POST /api/v1/users`
- Update: `PUT /api/v1/users/{id}`
- Disable: `DELETE /api/v1/users/{id}`

All user routes require `COMPANY_ADMIN`. User response fields: `id`,
`firstName`, `lastName`, `email`, `role`, `driverId` (nullable), `enabled`.
Roles are `COMPANY_ADMIN`, `DISPATCHER`, and `DRIVER`. A `DRIVER` user must be
linked to an active driver by `driverId`; other roles should omit it or set it
to `null`. Password is required on create and optional on update.

### Drivers

- List: `GET /api/v1/drivers` (`COMPANY_ADMIN`, `DISPATCHER`)
- Detail: `GET /api/v1/drivers/{id}` (`COMPANY_ADMIN`, `DISPATCHER`)
- Create: `POST /api/v1/drivers` (`COMPANY_ADMIN`)
- Update: `PUT /api/v1/drivers/{id}` (`COMPANY_ADMIN`)
- Deactivate: `DELETE /api/v1/drivers/{id}` (`COMPANY_ADMIN`)

Driver fields: `id`, `driverCode`, `firstName`, `lastName`, `phoneNumber`,
`licenseNumber`, `licenseExpiryDate`, `active`. Create/update use the same
fields except `id` and `active`.

### Vehicles

- List: `GET /api/v1/vehicles` (`COMPANY_ADMIN`, `DISPATCHER`)
- Detail: `GET /api/v1/vehicles/{id}` (`COMPANY_ADMIN`, `DISPATCHER`)
- Create: `POST /api/v1/vehicles` (`COMPANY_ADMIN`)
- Update: `PUT /api/v1/vehicles/{id}` (`COMPANY_ADMIN`)
- Deactivate: `DELETE /api/v1/vehicles/{id}` (`COMPANY_ADMIN`)

Vehicle fields: `id`, `vehicleNumber`, `vehicleType`, `capacity`,
`registrationNumber`, `insuranceExpiryDate`, `active`. Capacity must be greater
than zero. Create/update use the same fields except `id` and `active`.

### Shipments and tracking

- List: `GET /api/v1/shipments`
- Detail with status timeline: `GET /api/v1/shipments/{id}`
- Create: `POST /api/v1/shipments` (`COMPANY_ADMIN`, `DISPATCHER`)
- Update receiver phone: `PATCH /api/v1/shipments/{id}/customer-contact`
  (`COMPANY_ADMIN`, `DISPATCHER`)
- Invite receiver: `POST /api/v1/shipments/{id}/customer-invitation`
  (`COMPANY_ADMIN`, `DISPATCHER`)
- Receiver invitation audit log:
  `GET /api/v1/shipments/{id}/customer-invitation/logs`
  (`COMPANY_ADMIN`, `DISPATCHER`)
- Assign/reassign: `POST /api/v1/shipments/{id}/assignment`
  (`COMPANY_ADMIN`, `DISPATCHER`)
- Update status: `PATCH /api/v1/shipments/{id}/status`
- Public tracking: `GET /api/v1/tracking/{shipmentNumber}?token={publicTrackingToken}` (no login)
- Driver location update: `POST /api/v1/tracking/locations` (`DRIVER`)
- Location history: `GET /api/v1/tracking/{shipmentNumber}/locations`
  (`COMPANY_ADMIN`, `DISPATCHER` of the owning company, or the assigned `DRIVER`)
- Customer-owned tracking: `GET /api/v1/customer/shipments/{id}/tracking`
  (`CUSTOMER`)
- Assignment history: `GET /api/v1/shipments/{id}/assignment-history`

Admins and dispatchers can view company shipments; drivers can view only
shipments assigned to their linked driver. Create body:

```json
{
  "customerName": "Jane Customer",
  "customerPhone": "+14155550199",
  "customerEmail": "jane@example.com",
  "pickupAddress": "10 Pickup Road",
  "deliveryAddress": "25 Delivery Avenue",
  "weight": 750.0,
  "description": "Palletized goods",
  "remarks": "Handle with care",
  "estimatedDeliveryDate": "2026-12-20"
}
```

Shipment response includes `id`, `shipmentNumber`, customer and route fields,
`weight`, `description`, `estimatedDeliveryDate`, `status`, assigned driver and
vehicle IDs/names/numbers, `createdAt`, and `timeline`. Each timeline entry
includes `oldStatus`, `newStatus`, `remarks`, `changedAt`, and `actorUserId`.
Customer email is optional and is used for email notifications.

Shipment receiver phone numbers must use E.164 format. To correct an existing
unlinked shipment, call `PATCH /api/v1/shipments/{id}/customer-contact` with
`{"customerPhone":"+919115320654"}` (use the receiver's actual country code).
Changing the number revokes pending invitations; the receiver can then be
invited again. A linked shipment's phone cannot be changed through this route
because its customer account phone is verified separately.

Shipments are automatically linked when their receiver phone matches an
existing active, phone-verified customer account. This runs on shipment
creation, and also lazily when that customer opens their shipment list or
follows a shipment notification, so older matching shipments become accessible.
Receivers without an account still register/verify and enter the invitation
token once; subsequent shipments for that verified phone are linked
automatically. The invitation endpoint returns `linkedAutomatically` and
`expiresAt`; when `linkedAutomatically` is true, no token is sent or required.
For example, an automatic match returns
`{"linkedAutomatically":true,"expiresAt":null}`. A first-time invitation returns
`{"linkedAutomatically":false,"expiresAt":"<timestamp>"}`. The audit log records
invitation issuance, revocation, token-based linking, and automatic linking;
it never exposes the invitation token.
Notifications identify a shipment with `relatedType: "SHIPMENT"` and numeric
`relatedId`; the customer detail endpoint is
`GET /api/v1/customer/shipments/{relatedId}`.

Shipment listing accepts `status`, `fromDate`, `toDate`, `driverId`, `vehicleId`,
`page` (zero-based), `size` (1-100), `sortBy`, and `direction` (`asc`/`desc`).
Dates filter shipment creation timestamps in UTC. Allowed sort fields are
`createdAt`, `shipmentNumber`, `status`, and `estimatedDeliveryDate`. Drivers
are restricted to their linked driver record regardless of requested filters.

Assignment body:

```json
{
  "driverId": 1,
  "vehicleId": 1,
  "remarks": "Assigned for morning delivery"
}
```

Status body:

```json
{
  "status": "ACCEPTED",
  "remarks": "Assignment accepted"
}
```

Statuses: `CREATED`, `ASSIGNED`, `ACCEPTED`, `PICKED_UP`, `IN_TRANSIT`,
`OUT_FOR_DELIVERY`, `DELIVERED`, `CANCELLED`. Assignment sets status to
`ASSIGNED`. Valid progression is
`ASSIGNED → ACCEPTED → PICKED_UP → IN_TRANSIT → OUT_FOR_DELIVERY → DELIVERED`.
Admins/dispatchers can cancel non-terminal shipments. Drivers can update only
their assigned shipment and cannot cancel it.

Assignment/reassignment is allowed from every non-terminal status, including
after the driver has accepted or picked the parcel up (`ACCEPTED`,
`PICKED_UP`, `IN_TRANSIT`, `OUT_FOR_DELIVERY`); only `DELIVERED` and
`CANCELLED` shipments cannot be assigned (`400`). A reassignment always
returns the shipment to `ASSIGNED`, so the new driver accepts and marks
`PICKED_UP` again to confirm the parcel is physically with them; the status
timeline records the step back (e.g. `PICKED_UP → ASSIGNED`) and the
assignment history records the previous and new driver/vehicle. Reassigning
from `OUT_FOR_DELIVERY` invalidates the receiver delivery code issued for
the previous driver; a fresh code is issued at the next `OUT_FOR_DELIVERY`.
Assigning the driver and vehicle that already hold the shipment is `409`.
The previous and new drivers both get in-app notifications, and the
customer/staff notification reads "Shipment reassigned". Driver/vehicle
eligibility (active, licence/insurance in date, not busy on another active
shipment) and company scoping apply to reassignment exactly as to first
assignment.

Public tracking requires the shipment's unguessable `publicTrackingToken`
(returned on authenticated shipment and customer-shipment responses) as the
`token` query parameter; the sequential shipment number alone returns 404.
It returns `shipmentNumber`, `currentStatus`, and a status timeline, with
`pickupLocation`/`deliveryLocation` always `null`. On this public route
`latestLocation` is always `null` and `locationHistory` is always empty. It
does not expose customer contact details, internal remarks, or driver
positions. The
authenticated location routes return up to 100 points, newest first.

Driver location updates require a linked active driver with an active shipment
assignment. Body:

```json
{
  "shipmentId": 1,
  "latitude": 37.7749,
  "longitude": -122.4194,
  "accuracyMeters": 15.0,
  "estimatedArrivalAt": "2026-12-20T18:30:00Z"
}
```

The dispatcher map endpoint is `GET /api/v1/dispatch/map`
(`COMPANY_ADMIN`, `DISPATCHER`). It returns active company shipments with
pickup/delivery addresses, assignment details, delayed flag, and each shipment's
latest known driver coordinates and ETA (`null` until the driver reports a
location). The customer-owned tracking endpoint returns the same timeline and
location data while enforcing shipment ownership; public tracking requires
the shipment number plus its `publicTrackingToken` and returns status only.

The map endpoint is polled rather than WebSocket-based. The frontend can poll it
every 10-30 seconds, plot latest coordinates, and use `recordedAt` to indicate
stale driver positions. The API returns addresses as text; geocoding for pickup
and delivery pins and an external routing service for road routes/ETA are
separate integrations.

### Dispatch availability and expiry alerts

- Availability and license/insurance alerts:
  `GET /api/v1/dispatch/availability` (`COMPANY_ADMIN`, `DISPATCHER`)

The response lists active drivers and vehicles, whether each is currently
available for assignment, its license/insurance expiry date, and an
`expiryAlert` value of `NONE`, `EXPIRING_SOON`, or `EXPIRED`. “Expiring soon”
means within 30 days. Expired assets cannot be assigned.

### Shipment documents

- Upload: `POST /api/v1/shipments/{shipmentId}/documents`
- List metadata: `GET /api/v1/shipments/{shipmentId}/documents`
- Download: `GET /api/v1/documents/{documentId}/download`
- Delete: `DELETE /api/v1/documents/{documentId}` (`COMPANY_ADMIN`)

Upload as `multipart/form-data` with fields `documentType` and `file`.
Document types: `PICKUP_PROOF`, `DELIVERY_PROOF`, `SIGNATURE`, `INVOICE`.
Drivers may upload pickup/delivery/signature proof for their assigned shipments;
admins/dispatchers may upload all types. Supported files are JPG/JPEG, PNG, and
PDF, up to 10 MB.
Document metadata includes `id`, `shipmentId`, `shipmentNumber`,
`documentType`, `originalFileName`, `contentType`, `fileSize`, `uploadedBy`,
and `uploadedAt`.

- Record proof metadata: `POST /api/v1/shipments/{shipmentId}/proof-of-delivery`
- View proof metadata: `GET /api/v1/shipments/{shipmentId}/proof-of-delivery`

Metadata requires an uploaded `DELIVERY_PROOF` document and optionally links a
`SIGNATURE` document. It records recipient name, delivery time, optional
coordinates, and the capturing user. A delivered shipment can have one proof
record.

Proof metadata body:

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

### Invoices

- List: `GET /api/v1/invoices` (`COMPANY_ADMIN`, `DISPATCHER`)
- Detail: `GET /api/v1/invoices/{id}` (`COMPANY_ADMIN`, `DISPATCHER`)
- Create: `POST /api/v1/invoices` (`COMPANY_ADMIN`)
- Change payment status: `PATCH /api/v1/invoices/{id}/payment-status`
  (`COMPANY_ADMIN`)
- Record payment and create receipt: `POST /api/v1/invoices/{id}/payments`
  (`COMPANY_ADMIN`)
- List payment receipts: `GET /api/v1/invoices/{id}/payments`
  (`COMPANY_ADMIN`, `DISPATCHER`)
- Audit history: `GET /api/v1/invoices/{id}/history`
  (`COMPANY_ADMIN`, `DISPATCHER`)

Create body:

```json
{
  "shipmentId": 1,
  "invoiceDate": "2026-12-11",
  "amount": 1000.00,
  "tax": 180.00,
  "taxRate": 18.00,
  "currencyCode": "USD",
  "paymentTermsDays": 30
}
```

If `taxRate` is provided, tax is calculated from amount and overrides `tax`.
Otherwise the explicit `tax` is used; when both are omitted, the configured
default tax rate is used. Currency, tax rate, and default payment terms can be
configured with `INVOICE_DEFAULT_CURRENCY`, `INVOICE_DEFAULT_TAX_RATE`, and
`INVOICE_DEFAULT_TERMS_DAYS`. `dueDate` can be set instead of
`paymentTermsDays`.

The backend generates `invoiceNumber`, calculates `totalAmount`, and initializes
`paymentStatus` to `PENDING`. Each shipment can have one invoice. Payments are
recorded individually, disallow overpayment, and return a unique receipt number.
Payment statuses are `PENDING`, `PARTIALLY_PAID`, `PAID`, and `OVERDUE`.
Overdue invoices transition automatically after the due date. Payment and
status changes are recorded with their acting user.

Record a payment using `POST /api/v1/invoices/{id}/payments`:

```json
{
  "amount": 500.00,
  "paymentDate": "2026-12-12",
  "paymentMethod": "BANK_TRANSFER",
  "reference": "BANK-REF-123"
}
```

The response includes the receipt number. Valid payment methods are `CASH`,
`BANK_TRANSFER`, `CARD`, `CHEQUE`, and `OTHER` (`MANUAL` is reserved for the
legacy payment-status endpoint).

Invoice response fields include invoice/due dates, terms, currency, tax rate,
amount/tax/total, paid amount, balance due, payment status, and creation time.

### Dashboards

- Admin: `GET /api/v1/dashboard/admin` (`COMPANY_ADMIN`)
- Dispatcher: `GET /api/v1/dashboard/dispatcher` (`COMPANY_ADMIN`, `DISPATCHER`)

Admin metrics: `totalShipments`, `activeShipments`, `deliveredShipments`,
`cancelledShipments`, `totalDrivers`, `totalVehicles`, `totalRevenue`,
`pendingPaymentAmount`, `pendingPaymentCount`. `pendingPaymentAmount` is the
outstanding balance (invoice totals minus recorded payments) of pending,
partially paid, and overdue invoices.

Dispatcher metrics: `todaysShipments`, `assignedShipments`,
`inTransitShipments`, `delayedDeliveries`. “Today” and delay calculation use
UTC. Delayed shipments are active shipments with an estimated delivery date
before the current UTC date. Current `totalDrivers` and `totalVehicles` values
count active records only. `totalRevenue` sums invoice totals regardless of
payment status.

## Notifications

In-app inbox:

- List the latest 50: `GET /api/v1/notifications`
- Unread count: `GET /api/v1/notifications/unread-count`
- Mark one read: `PATCH /api/v1/notifications/{id}/read`
- Mark all read: `POST /api/v1/notifications/read-all`

These endpoints are available to `COMPANY_ADMIN`, `DISPATCHER`, `DRIVER`, and
`CUSTOMER`. Each user sees only their own notifications; customers see only
notifications addressed to their customer account. Responses include `id`,
`title`, `message`, optional `relatedType`/`relatedId`, `createdAt`, and
`readAt` (`null` until read). Shipment creation, assignment/status changes,
customer concerns, and return events create in-app notifications. Company
admins and dispatchers receive company-scoped operational notifications;
assigned drivers and linked customers receive relevant shipment events.
ManzilFlow Go events use `relatedType: "GO_ORDER"` with the order id as
`relatedId`: customers are notified on assign, driver change, pickup,
delivery and cancel; drivers on a new job, on a job being reassigned away
from them, on cancel, and — while online and able to accept it — on a new
open delivery request.

SMTP email and Twilio SMS remain separate optional delivery channels. Delayed
shipment alerts run daily. Invoice due reminders run three days before due date,
and overdue notices are sent when invoices transition overdue. Email uses
`customerEmail`; SMS uses `customerPhone` (configure numbers in Twilio's
expected international format). Delivery status and retry attempts are
recorded internally. Configure SMTP with `SMTP_HOST`, `SMTP_PORT`,
`SMTP_USERNAME`, `SMTP_PASSWORD`, and `NOTIFICATIONS_EMAIL_FROM`; enable with
`NOTIFICATIONS_EMAIL_ENABLED=true`. Configure SMS with `TWILIO_ACCOUNT_SID`,
`TWILIO_AUTH_TOKEN`, `TWILIO_FROM_NUMBER`; enable with
`NOTIFICATIONS_SMS_ENABLED=true`. Both channels are disabled by default.

### Customer returns and inbound receiving

- Customer return request: `POST /api/v1/customer/shipments/{shipmentId}/returns`
  (`CUSTOMER`)
- Customer's return requests: `GET /api/v1/customer/returns` (`CUSTOMER`)
- Customer return detail and tracking: `GET /api/v1/customer/returns/{id}`
  (`CUSTOMER`)
- Customer return location history:
  `GET /api/v1/customer/returns/{id}/locations` (`CUSTOMER`)
- Company return queue: `GET /api/v1/returns?status=REQUESTED`
  (`COMPANY_ADMIN`, `DISPATCHER`)
- Review/receive a return: `PATCH /api/v1/returns/{id}`
  (`COMPANY_ADMIN`, `DISPATCHER`)
- Assign/reassign return pickup: `POST /api/v1/returns/{id}/assignment`
  (`COMPANY_ADMIN`, `DISPATCHER`)
- Return location history: `GET /api/v1/returns/{id}/locations`
  (`COMPANY_ADMIN`, `DISPATCHER`)
- Driver's assigned returns: `GET /api/v1/driver/returns` (`DRIVER`)
- Driver status update: `PATCH /api/v1/driver/returns/{id}/status` (`DRIVER`)
- Driver GPS/ETA update: `POST /api/v1/driver/returns/{id}/locations` (`DRIVER`)
- Log an external inbound shipment: `POST /api/v1/inbound-receipts`
  (`COMPANY_ADMIN`)
- List external inbound receipts: `GET /api/v1/inbound-receipts`
  (`COMPANY_ADMIN`)

Return requests are allowed only for delivered shipments linked to the logged-in
customer; a shipment can have one request. Reasons are `DAMAGED`, `DEFECTIVE`,
or `OTHER`. Return statuses progress through
`REQUESTED → APPROVED → ASSIGNED_FOR_PICKUP → PICKED_UP → IN_TRANSIT →
ARRIVED_AT_DISPATCHER → RECEIVED`; a company can reject a request at
`REQUESTED → REJECTED`. Assignment requires an active driver with an enabled
driver account, an eligible vehicle, and the explicit return destination
address. Only the assigned driver can update pickup/transit states or submit
GPS/ETA. The dispatcher/admin confirms the final `RECEIVED` handoff after the
driver records arrival. Every state change is recorded with its actor and time.
Existing return requests receive a current-state history snapshot during the
migration; earlier transitions cannot be reconstructed.
The customer detail response includes the status timeline, assigned driver and
vehicle, customer pickup name/phone/address (the original shipment receiver),
destination, and latest location/ETA. Location history endpoints return up to
100 newest points.

Example request:

```json
{
  "reason": "DAMAGED",
  "description": "Outer packaging was damaged and the item is defective."
}
```

Review a return with `{"status":"APPROVED","companyNote":"Return accepted"}`.
Then assign pickup:

```json
{
  "driverId": 2,
  "vehicleId": 3,
  "returnDestinationAddress": "ManzilFlow dispatch warehouse, 123 Depot Road"
}
```

Driver status updates use `{"status":"PICKED_UP","remarks":"Collected from customer"}`,
then `IN_TRANSIT` and `ARRIVED_AT_DISPATCHER`. Submit location points with:

```json
{
  "latitude": 19.076,
  "longitude": 72.8777,
  "accuracyMeters": 12.5,
  "estimatedArrivalAt": "2026-12-13T10:30:00Z"
}
```

After arrival, the company records the verified handoff with
`{"status":"RECEIVED","companyNote":"Checked in at dispatch warehouse"}`.
External inbound receipts record sender, optional tracking number, description,
item condition (`GOOD`, `DAMAGED`, `DEFECTIVE`), notes, receiving admin, and
receipt time. They are warehouse receipt records, not dispatched/tracked
shipments.

## ManzilFlow Go (on-demand delivery)

See `docs/manzilflow-go.md` for the full contract. Summary for the frontend:

- Customer (`CUSTOMER`): `POST /api/v1/go/quote`, `POST/GET /api/v1/go/orders`,
  `GET /api/v1/go/orders/{id}`, `POST /api/v1/go/orders/{id}/cancel`,
  `POST /api/v1/go/orders/{id}/rating`. The delivery code is only ever
  returned to the owning customer.
- Driver (`DRIVER`): `POST /api/v1/go/driver/online`,
  `GET /api/v1/go/driver/available` (open requests; empty while offline or
  busy), `POST /api/v1/go/driver/jobs/{id}/accept` (`409` while offline),
  `GET /api/v1/go/driver/jobs`, `POST .../jobs/{id}/pickup`, `/location`,
  `/deliver`, `/rate-customer`, `GET /api/v1/go/driver/earnings`.
- Super admin (`SUPER_ADMIN`): `GET /api/v1/platform/go/orders`,
  `GET /api/v1/platform/go/drivers`, `POST /api/v1/platform/go/orders/{id}/assign`,
  `POST /api/v1/platform/go/orders/{id}/cancel`, fare rule list/update.

Order responses include `driverId` (with `driverName`/`driverPhone`).
Platform driver rows include `online`, `busy` and `vehicleType` in addition
to `id`, `name`, `phoneNumber` and `company`. Super-admin assignment works
from `REQUESTED`, `ASSIGNED` and `PICKED_UP` (the order returns to
`ASSIGNED`); same-driver and busy-driver assignment is `409`, wrong-vehicle
and expired-licence assignment is `400`, and offline drivers remain
assignable by the super admin. Reassigning after pickup rotates the
customer's delivery code. Go in-app notifications are described under
Notifications above.

## Frontend screen scope

Implement screens described by `RePRODUCT_REQUIREMENTS.md`: login and company
registration; role-aware dashboards; company profile; user, driver, and vehicle
management; shipment list/create/detail/assignment/status timeline with pagination and
filters; dispatcher live map; invoice list/detail/payment records and receipts;
public and customer live tracking;
dispatch availability/expiry alerts; proof-of-delivery metadata; and a driver
experience for location updates and proof uploads. Add an inbox control using
the notification endpoints above, customer return request/history views, and
admin/dispatcher return queue and inbound receiving views.

Use reusable API/client and form components. Include loading, empty, validation,
and server-error states. Keep API responses in typed models; do not duplicate
backend authorization or status rules as the sole enforcement.

## Deployment

`Dockerfile` builds the service and runs it with the `prod` profile.
`render.yaml` defines the Render service, including a persistent disk for
uploaded files; set the unsynced variables in the Render dashboard.
`DATABASE_URL` must be a JDBC URL.

## Error behavior and implementation notes

- `400`: invalid input or business rule violation; common response is
  `{"error":"..."}`.
- `401`: missing, expired, revoked, or invalid JWT; clear local auth state.
- `403`: authenticated role is not permitted.
- `404`: requested company-scoped record does not exist or is not visible.
- `409`: database uniqueness/data conflict.
- `413`: file exceeds upload size.
- Other framework errors may use Spring's standard error response shape.

The backend runs local document storage under `./uploads` by default; do not
treat file URLs as public. Use the authenticated download endpoint. Remote
object storage is deferred. Email notifications use configured SMTP; SMS uses
Twilio. Both are disabled by default until credentials and sender settings are
provided.

## Customer portal, delivery verification, and concerns

Customer authentication uses a separate `CUSTOMER` role and verified E.164
phone number. Company users must issue a shipment invitation; knowing a
shipment number or receiver phone alone never links a shipment. The
invitation's one-time token is sent by SMS and is not included in the company
API response.

Customer account routes:

- Register: `POST /api/v1/customer/auth/register`
- Verify phone: `POST /api/v1/customer/auth/verify-phone`
- Resend phone code: `POST /api/v1/customer/auth/resend-verification`
- Login: `POST /api/v1/customer/auth/login`
- Verify login code: `POST /api/v1/customer/auth/verify-login`
- Request password reset: `POST /api/v1/customer/auth/forgot-password`
- Reset password: `POST /api/v1/customer/auth/reset-password`
- Link invitation: `POST /api/v1/customer/shipments/link`

Registration body uses `phoneNumber` (E.164, e.g. `+14155550123`), optional
`email`, and `password`. Phone verification uses `phoneNumber` and six-digit
`code`. Login starts with `phoneNumber` and `password`, returns a `202` OTP
challenge, and sends a sign-in code by SMS. Verify it with
`POST /api/v1/customer/auth/verify-login` using `phoneNumber` and `code` to
receive the JWT. Login codes expire after ten minutes, allow five attempts,
and are limited to five issues per account per 15 minutes. Phone verification
codes expire after ten minutes, have five attempts, and can be resent at most
three times per 24 hours with a 60-second cooldown. Password reset requests
are limited to three per account per hour; the response does not reveal
whether an account exists.

The company can update an unlinked shipment's receiver number with
`PATCH /api/v1/shipments/{id}/customer-contact`, then issue/revoke the active invitation with
`POST /api/v1/shipments/{id}/customer-invitation`
(`COMPANY_ADMIN`, `DISPATCHER`). The receiver redeems the SMS token with
`POST /api/v1/customer/shipments/link` while authenticated. Invitation tokens
expire after seven days; the invitation table stores a hash, while the central
OTP ledger stores the hash and ciphertext. The local profile also writes the
token to `local_code` for local testing only.

Customer shipment routes (customer token required):

- `GET /api/v1/customer/shipments`
- `GET /api/v1/customer/shipments/{id}`
- `POST /api/v1/customer/shipments/{id}/delivery-otp/resend`

Responses include shipment number, status, route, estimated delivery date,
customer-visible status timeline, and delivery confirmation state. They do
not include internal remarks or contact details. `deliveryOtp` and
`deliveryOtpExpiresAt` are returned only to the authenticated linked customer
and only while the shipment is `OUT_FOR_DELIVERY`; public tracking and company
or driver shipment responses never include them. Codes expire in six hours,
are limited to five verification attempts, and can be resent three times per
24 hours with a 60-second cooldown. A resend invalidates the prior code.

Set `DELIVERY_OTP_ENCRYPTION_KEY` to a persistent Base64-encoded 32-byte key
before issuing customer phone-verification, password-reset, or delivery codes
(generate one with
`openssl rand -base64 32`). Configure SMS using the Twilio variables above;
sensitive codes/tokens are not written to notification retry records or logs.
Flyway V15 adds central `otp_challenges` history for customer phone
verification, password reset, and shipment delivery. It records recipient,
issue/expiry, purpose, attempt limits, and used/invalidated state; code hashes
are used for validation and encrypted codes are retained. V16 extends the table
for staff/customer login challenges and adds the database-backed login
rate-limit table. V17 adds `local_code`, populated only for newly issued OTPs
when the local profile is active; it stays null in production. V18 expands the
local code column to hold shipment invitation tokens as well as short OTPs.

For local testing, the `local` profile enables
`GET /api/v1/local/otp-inbox?recipient=<phone-or-email>` by default. Send the
`X-Local-OTP-Key` header with the local-only key
`manzilflow-local-only-otp-inbox-key-change-before-production`. No Bearer token
is required because the inbox is used before authentication; the key and
loopback-only check protect it. The route is not registered outside the
`local` profile and `application-prod.properties` explicitly disables it.
It returns the latest 50 matching codes with purpose and validity/expiry
details. The local profile also stores new codes in plaintext in
`otp_challenges.local_code` for direct local database inspection, including
`SHIPMENT_INVITATION` tokens. Production leaves this column null; code hashes
and ciphertext remain the validation and secure-storage mechanisms. Challenges
issued before V17/V18 have no plaintext copy.

Staff login uses email OTP; customer login uses SMS OTP. Login codes expire
after ten minutes, allow five attempts, and are limited to five challenges per
account per 15 minutes. Password failures are rate-limited per account and IP:
five failures within 15 minutes lock that pair for 15 minutes. Configure SMTP
for staff login and Twilio for customer login in non-local environments.

Delivery verification is atomic with the shipment status update. Marking a
shipment `DELIVERED` through `PATCH /api/v1/shipments/{id}/status` requires
`deliveryOtp`, at least one uploaded `DELIVERY_PROOF` document, and at least one
uploaded `SIGNATURE` document (the customer's signature). Direct
`IN_TRANSIT` to `DELIVERED` transitions are not allowed. If verification or
SMS delivery cannot be used, a `COMPANY_ADMIN` can use
`POST /api/v1/shipments/{id}/delivery-exceptions` with a required `reason`;
this audited exception requires delivery proof but not a signature.

Customer concern routes:

- Create against an owned shipment: `POST /api/v1/customer/shipments/{id}/concerns`
- List own concerns: `GET /api/v1/customer/concerns`
- Read own concern: `GET /api/v1/customer/concerns/{id}`
- Company queue: `GET /api/v1/concerns` (`COMPANY_ADMIN`, `DISPATCHER`), optional
  `status` filter
- Assign, reply, or change status: `PATCH /api/v1/concerns/{id}`

Concern categories are `DELIVERY_DELAY`, `DAMAGE`, `BILLING`, and `OTHER`;
statuses are `OPEN`, `IN_PROGRESS`, `RESOLVED`, and `CLOSED`. Company updates
are scoped to the user's company and customer notifications are sent when a
concern is updated. All concern responses now include a chronological `timeline`
with creation, status changes, company responses, and assignments. Timeline
entries provide `eventType`, `actorType`, `oldStatus`, `newStatus`, `message`,
and `occurredAt`; company response text is retained for each reply rather than
only returning the latest response.

Concern attachments (JPG/JPEG, PNG, or PDF, up to 10 MB, `multipart/form-data`
field `file`, at most five per concern for each side, not allowed once `CLOSED`):

- Customer upload: `POST /api/v1/customer/concerns/{id}/attachments`
- Customer download:
  `GET /api/v1/customer/concerns/{id}/attachments/{attachmentId}/download`
- Company upload: `POST /api/v1/concerns/{id}/attachments`
  (`COMPANY_ADMIN`, `DISPATCHER`)
- Company download:
  `GET /api/v1/concerns/{id}/attachments/{attachmentId}/download`
  (`COMPANY_ADMIN`, `DISPATCHER`)

Concern responses include `attachments` with `id`, `originalFileName`,
`contentType`, `fileSize`, `uploadedByType`, and `uploadedAt`.

Flyway migration V14 adds these tables and nullable shipment-customer links;
it does not drop or rewrite existing users, shipments, or other application
data. V19 adds concern history and backfills each concern's creation time,
current status, and current response where those timestamps are available.
Earlier status transitions or replies that were never stored cannot be
reconstructed; future changes are recorded precisely. Restarting the
application applies pending migrations while
`spring.jpa.hibernate.ddl-auto=validate` preserves existing rows.

## Platform super admin

Set `SUPER_ADMIN_PHONES` (comma-separated E.164) and enable SMS delivery. The
console is at `/platform` in the frontend.

- `POST /api/v1/platform/auth/request-otp` `{phoneNumber}` returns `202`
- `POST /api/v1/platform/auth/verify` `{phoneNumber, code}` returns `{accessToken, phoneNumber, role}`
- `GET|POST /api/v1/platform/companies` (`POST` takes the company registration body)
- `GET|PUT /api/v1/platform/companies/{id}`
- `PATCH /api/v1/platform/companies/{id}/status` `{active}`
- `PATCH /api/v1/platform/companies/{id}/{users|drivers|vehicles}/{entityId}/status` `{active}`
- `POST /api/v1/platform/companies/{id}/session` returns a company-admin session
- `PATCH /api/v1/returns/{id}/driver-status` (super admin company session only)

Flyway migration V25 adds `users.platform_managed`.


## Go multi-stop bookings, chat and pagination

Go quote and booking requests accept an optional `stops` array with up to five ordered
intermediate locations. Each stop is `{address, latitude, longitude}`. Fare distance
is calculated across pickup → each stop → drop, and order responses include the
ordered `stops` array. Flyway V46 creates `go_order_stops`; existing bookings
remain valid with no stops.

Customer/driver order chat is available while an order is active:

- Customer: `GET|POST /api/v1/go/orders/{id}/messages`
- Assigned driver: `GET|POST /api/v1/go/driver/jobs/{id}/messages`
- POST body: `{ "message": "..." }` (1–1000 characters)
- Responses include sender type/name, message text and creation timestamp.
- Access is scoped to the customer who owns the order or the driver currently
  assigned to it. Chat closes when the order is delivered or cancelled.
- Flyway V45 creates `go_chat_messages`.

Pagination:

- Platform Go orders: `GET /api/v1/platform/go/orders/page?page=0&size=20`
- Driver trip history: `GET /api/v1/go/driver/trips?page=0&size=20`

Both return Spring Data `Page` payloads with `content`, `totalElements`,
`totalPages`, `number`, and `size`. Page sizes are clamped to 1–100.

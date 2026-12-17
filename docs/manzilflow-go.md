# ManzilFlow Go: on-demand in-town delivery

ManzilFlow Go lets a customer book a same-day pickup and drop inside a city (like Porter): choose pickup and drop on a map, see an instant price, place the order, watch the driver on a live map and hand over with a delivery OTP.

It runs on the **same backend, database and login system** as ManzilFlow Business. Nothing is deployed separately.

## Pilot scope (phase 1, this release)
- Customer: quote by vehicle type, place order, live status and driver location, delivery OTP shown in the app, cancel (before pickup), rate the driver.
- Super admin: see all Go orders, assign/reassign a driver, edit fare rules.
- Driver: go online, see open requests nearby on the job board and accept one (first accept wins), see assigned Go jobs, confirm pickup, send live location, finish by entering the receiver's OTP.
- Payment: cash on delivery of service only (no online payment yet).
- Matching: driver job board plus manual assignment by the super admin. Auto-dispatch is phase 2.

## Notifications
In-app (`relatedType: "GO_ORDER"`, `relatedId` = order id) plus branded HTML email where noted:
- Customer: in-app and email on assign, driver change (reassign), pickup, delivery and support cancel; in-app only when they cancel themselves.
- Driver: in-app and email on a new job (manual assign, reassignment to them, or board accept) and when a job is reassigned away from them; in-app on cancel.
- Online drivers: an in-app "New Go delivery request" alert when a new order is placed, sent only to drivers who could accept it from the board right now (online, active, idle, vehicle-matched, licence in date, within 15 km of pickup when their location is known). This is the trigger for the job-board popup.
- Super admin (`SUPER_ADMIN_EMAIL`): email on a new order or customer cancel.
Notifications never block an order action.

## Assignment and reassignment
`POST /platform/go/orders/{id}/assign` works from `REQUESTED`, `ASSIGNED` and `PICKED_UP`; the order goes back to `ASSIGNED` so the new driver confirms possession by marking pickup again. Rules:
- Reassigning to the driver who already holds the order is `409`; assigning a driver who already has another active Go job is `409`.
- A driver whose Go vehicle type does not match the order, or whose licence has expired, is rejected (`400`). Company drivers with no Go vehicle type set match any vehicle type.
- Offline drivers can still be assigned by the super admin; the online toggle only gates the job board (`GET /go/driver/available` returns nothing while offline and `POST /go/driver/jobs/{id}/accept` is `409` until the driver goes online).
- Reassigning after pickup rotates the delivery code (the customer sees the new code in the app) and resets the code-attempt counter; the order location is seeded from the new driver's last known Go location.
- The previous driver, new driver and customer are notified as above, and every super-admin assignment is written to the platform audit log (`GO_ORDER_ASSIGNED` / `GO_ORDER_REASSIGNED`, with previous driver and previous status).
- `GET /platform/go/drivers` rows include `online`, `busy` (holds an active Go job) and `vehicleType` so the assign dialog can warn before submitting; order responses include `driverId` alongside `driverName`/`driverPhone`.

## Order lifecycle
`REQUESTED -> ASSIGNED -> PICKED_UP -> DELIVERED`, or `CANCELLED` before pickup.

## Pricing
`fare = max(min_fare, base_fare + per_km * distance_km)` per vehicle type (BIKE, AUTO, MINI_TRUCK). Distance is the straight-line distance times 1.3 as a road estimate (no paid maps API in the pilot). Fare rules live in `go_fare_rules` and are editable by the super admin.

## API (all under /api/v1)
Customer (role CUSTOMER):
- `POST /go/quote` pickup and drop coordinates, returns fare per vehicle type
- `POST /go/orders` place an order
- `GET /go/orders`, `GET /go/orders/{id}` status, driver, live location, delivery code
- `POST /go/orders/{id}/cancel`, `POST /go/orders/{id}/rating`

Super admin (role SUPER_ADMIN):
- `GET /platform/go/orders`, `GET /platform/go/drivers` (rows include `online`, `busy`, `vehicleType`)
- `POST /platform/go/orders/{id}/assign` (also reassigns an order that is already picked up; it goes back to ASSIGNED — see "Assignment and reassignment")
- `POST /platform/go/orders/{id}/cancel`
- `GET /platform/go/fares`, `PUT /platform/go/fares/{vehicleType}`

Driver (role DRIVER):
- `GET /go/driver/me`, `POST /go/driver/online` (body: `online`, optional `latitude`/`longitude`)
- `GET /go/driver/available` (open requests the driver could accept now; empty while offline or busy)
- `POST /go/driver/jobs/{id}/accept` (requires online; first accept wins)
- `GET /go/driver/jobs`, `GET /go/driver/earnings`
- `POST /go/driver/jobs/{id}/pickup`, `/location`, `/deliver` (body: `code`), `/rate-customer`

## Data model (migration V31)
- `go_orders`: customer, driver, pickup and drop address and coordinates, vehicle type, item description, receiver name and phone, distance, fare, status, delivery code, last driver location, timestamps, rating.
- `go_fare_rules`: vehicle type, base fare, per-km rate, minimum fare (seeded).

## Frontend
Customer booking and tracking live at `/go` in the existing frontend. Drivers see Go jobs in the driver workspace. The super admin has a "Go orders" page in the platform console.

## Roadmap after the pilot
1. Auto-dispatch: nearest online driver, accept or skip with a timeout.
2. Payments: UPI (Razorpay or Cashfree), wallet, cancellation fee, driver earnings and payouts.
3. Trust and safety: driver document verification, pickup OTP, SOS, masked calls, share-trip link.
4. Real routing and address search (OpenStreetMap services first), then ETA.
5. Native driver app for reliable background location; scheduled pickups, multi-stop, surge pricing.

## Known limits of the pilot
- Render free tier sleeps when idle; use an uptime pinger and expect a slow first request.
- Driver location is only reliable while the driver keeps the page open; a native app fixes this.
- Distance is an estimate, so quotes can differ from real road distance.

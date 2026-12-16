# ManzilFlow Go: on-demand in-town delivery

ManzilFlow Go lets a customer book a same-day pickup and drop inside a city (like Porter): choose pickup and drop on a map, see an instant price, place the order, watch the driver on a live map and hand over with a delivery OTP.

It runs on the **same backend, database and login system** as ManzilFlow Business. Nothing is deployed separately.

## Pilot scope (phase 1, this release)
- Customer: quote by vehicle type, place order, live status and driver location, delivery OTP shown in the app, cancel (before pickup), rate the driver.
- Super admin: see all Go orders, assign any active driver, edit fare rules.
- Driver: see assigned Go jobs, confirm pickup, send live location, finish by entering the receiver's OTP.
- Payment: cash on delivery of service only (no online payment yet).
- Matching: manual, by the super admin. Auto-dispatch is phase 2.

## Notifications
Emails (branded HTML): the super admin (`SUPER_ADMIN_EMAIL`) on a new order or customer cancel; the customer (if they gave an email) on assign, pickup, delivery and support cancel; the driver on a new job (plus an in-app alert). Notifications never block an order action.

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
- `GET /platform/go/orders`, `GET /platform/go/drivers`
- `POST /platform/go/orders/{id}/assign` (also reassigns an order that is already picked up; it goes back to ASSIGNED)
- `POST /platform/go/orders/{id}/cancel`
- `GET /platform/go/fares`, `PUT /platform/go/fares/{vehicleType}`

Driver (role DRIVER):
- `GET /go/driver/jobs`
- `POST /go/driver/jobs/{id}/pickup`, `/location`, `/deliver` (body: `code`)

## Data model (migration V31)
- `go_orders`: customer, driver, pickup and drop address and coordinates, vehicle type, item description, receiver name and phone, distance, fare, status, delivery code, last driver location, timestamps, rating.
- `go_fare_rules`: vehicle type, base fare, per-km rate, minimum fare (seeded).

## Frontend
Customers and drivers use the separate **manzilflow-go-frontend** app (customer at `/`, driver at `/driver`), which calls this same backend. The super admin has a "Go orders" page in the platform console of the main app. Set `GO_FRONTEND_URL` on the backend so Go emails link to the Go app, and add its URL to `CORS_ALLOWED_ORIGINS`.

## Roadmap after the pilot
1. Auto-dispatch: nearest online driver, accept or skip with a timeout, driver online/offline toggle.
2. Payments: UPI (Razorpay or Cashfree), wallet, cancellation fee, driver earnings and payouts.
3. Trust and safety: driver document verification, pickup OTP, SOS, masked calls, share-trip link.
4. Real routing and address search (OpenStreetMap services first), then ETA.
5. Native driver app for reliable background location; scheduled pickups, multi-stop, surge pricing.

## Known limits of the pilot
- Render free tier sleeps when idle; use an uptime pinger and expect a slow first request.
- Driver location is only reliable while the driver keeps the page open; a native app fixes this.
- Distance is an estimate, so quotes can differ from real road distance.

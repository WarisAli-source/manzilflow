# Logistics Visibility Platform MVP

Version: 1.0

Status: Planning

Author: Waris Ali

---

# 1. Project Overview

## Vision

Create a SaaS platform that helps transportation and logistics companies manage shipments from creation to delivery while providing visibility to dispatchers, drivers, customers, and company administrators.

The platform should replace manual operations currently performed through:

- Excel Sheets
- Phone Calls
- WhatsApp
- Paper Registers

---

# 2. Business Goals

The platform should allow logistics companies to:

- Manage drivers
- Manage vehicles
- Create shipments
- Assign shipments
- Track shipment progress
- Record proof of delivery
- Generate invoices
- Monitor operational KPIs

---

# 3. Users

## Company Admin

Responsibilities:

- Manage company
- Manage users
- Manage drivers
- Manage vehicles
- View dashboard
- Generate invoices

---

## Dispatcher

Responsibilities:

- Create shipments
- Assign drivers
- Assign vehicles
- Monitor deliveries

---

## Driver

Responsibilities:

- Accept assigned trips
- Update shipment status
- Upload delivery evidence

---

## Customer

Responsibilities:

- View shipment status
- Track shipment progress

No login required in MVP.

Tracking using Tracking Number.

---

# 4. System Architecture

Monolithic Architecture

Frontend:

- React
- TypeScript
- Material UI

Backend:

- Java 21
- Spring Boot 3
- Spring Security
- Spring Data JPA

Database:

- PostgreSQL

Storage:

- Local File Storage

Authentication:

- JWT

Deployment:

Frontend:
- Vercel

Backend:
- Render

Database:
- Neon PostgreSQL

---

# 5. Functional Modules

## Module 1 - Authentication

### Features

- Company Registration
- User Login
- JWT Authentication
- Password Encryption
- Logout

### Roles

COMPANY_ADMIN

DISPATCHER

DRIVER

---

## Module 2 - Company Management

### Create Company

Information:

- Company Name
- Email
- Phone
- GST Number
- Address

### Update Company

### View Company

---

## Module 3 - User Management

### Create User

Fields:

- First Name
- Last Name
- Email
- Password
- Role

### Update User

### Disable User

### List Users

---

## Module 4 - Driver Management

### Create Driver

Fields:

- Driver Code
- First Name
- Last Name
- Phone Number
- License Number
- License Expiry Date

### Update Driver

### View Driver

### Deactivate Driver

### List Drivers

---

## Module 5 - Vehicle Management

### Create Vehicle

Fields:

- Vehicle Number
- Vehicle Type
- Capacity
- Registration Number
- Insurance Expiry Date

### Update Vehicle

### View Vehicle

### Deactivate Vehicle

### List Vehicles

---

# 6. Shipment Management

## Shipment Entity

Fields:

- Shipment Number
- Customer Name
- Customer Phone
- Pickup Address
- Delivery Address
- Weight
- Description
- Shipment Status
- Assigned Vehicle
- Assigned Driver
- Created By
- Created Date

---

## Shipment Statuses

CREATED

ASSIGNED

ACCEPTED

PICKED_UP

IN_TRANSIT

OUT_FOR_DELIVERY

DELIVERED

CANCELLED

---

## Create Shipment

Dispatcher enters:

- Customer Name
- Customer Phone
- Pickup Address
- Delivery Address
- Weight
- Remarks

System generates shipment number.

Example:

SHP-20270001

---

## Shipment Assignment

Dispatcher can:

- Select Driver
- Select Vehicle
- Assign Shipment

Status changes to:

ASSIGNED

---

## Shipment Tracking

Current status should always be available.

Timeline should display:

Created

Assigned

Accepted

Picked Up

In Transit

Delivered

---

# 7. Shipment History

Every status change must create a history record.

Table:

shipment_status_history

Fields:

- id
- shipment_id
- old_status
- new_status
- remarks
- changed_by
- changed_at

---

# 8. Driver Workflow

## Accept Assignment

Driver logs in.

Views assigned shipments.

Accepts shipment.

Status:

ACCEPTED

---

## Pickup

Driver reaches pickup location.

Updates shipment.

Status:

PICKED_UP

May upload photo.

---

## Transit

Driver updates shipment.

Status:

IN_TRANSIT

---

## Delivery

Driver uploads:

- Delivery Photo
- Customer Signature

Status:

DELIVERED

---

# 9. Document Management

Supported Files

- JPG
- JPEG
- PNG
- PDF

Document Types

PICKUP_PROOF

DELIVERY_PROOF

INVOICE

---

# 10. Invoice Module

Invoice Fields:

- Invoice Number
- Shipment
- Invoice Date
- Amount
- Tax
- Total Amount
- Payment Status

---

Payment Status

PENDING

PAID

OVERDUE

---

# 11. Dashboard

Company Admin Dashboard

Metrics:

Total Shipments

Active Shipments

Delivered Shipments

Cancelled Shipments

Total Drivers

Total Vehicles

Total Revenue

Pending Payments

---

Dispatcher Dashboard

Metrics:

Today's Shipments

Assigned Shipments

In Transit Shipments

Delayed Deliveries

---

# 12. Public Tracking Portal

URL

/track/{shipmentNumber}

Features:

Customer enters shipment number.

Customer can see:

- Shipment Number
- Current Status
- Pickup Location
- Delivery Location
- Timeline

Customer cannot view internal company data.

---

# 13. Security

Password Encryption:

BCrypt

JWT Token Authentication

Role Based Authorization

Audit Fields:

created_by

created_at

updated_by

updated_at

Must exist on all entities.

---

# 14. Non Functional Requirements

Performance:

Response Time < 2 seconds

Availability:

99%

Logging:

Application Logs

Exception Logs

Monitoring:

Basic Health Endpoint

/api/v1/health

---

# 15. Database Entities

Company

User

Role

Driver

Vehicle

Shipment

ShipmentStatusHistory

Document

Invoice

---

# 16. Frontend Pages

Authentication

- Login
- Register Company

Dashboard

- Admin Dashboard
- Dispatcher Dashboard

Company

- View Company
- Edit Company

Users

- User List
- User Form

Drivers

- Driver List
- Driver Form

Vehicles

- Vehicle List
- Vehicle Form

Shipments

- Shipment List
- Shipment Create
- Shipment Detail
- Shipment Assignment

Invoices

- Invoice List
- Invoice Detail

Tracking

- Public Tracking Page

---

# 17. API Groups

Auth APIs

Company APIs

User APIs

Driver APIs

Vehicle APIs

Shipment APIs

Tracking APIs

Document APIs

Invoice APIs

Dashboard APIs

---

# 18. MVP Success Criteria

A logistics company should be able to:

1. Register company

2. Create users

3. Create drivers

4. Create vehicles

5. Create shipment

6. Assign shipment

7. Update shipment status

8. Upload delivery proof

9. Generate invoice

10. Allow customers to track shipment

without using Excel, WhatsApp, or phone calls.

This is the definition of MVP success.

---

# 19. Platform Super Admin

The ManzilFlow owner can run every company's operation without asking the company,
driver, customer, or receiver to use a page or phone.

Role: SUPER_ADMIN

Sign-in: a fixed, pre-configured phone number and a one-time SMS code. No password.

The super admin can:

- Create companies and their first company admin
- Onboard further admins, dispatchers, drivers, and vehicles
- Mark companies, users, drivers, and vehicles active or inactive
- Open any company and do its work, including completing a delivery without the
  receiver's code and recording a driver's return steps

Inactive companies, users, and drivers lose access immediately.

Company self-registration is unchanged.

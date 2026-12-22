# ERD SkyTrip

```mermaid
erDiagram
    ACCOUNTS ||--o{ PASSENGERS : owns
    ACCOUNTS ||--o{ BOOKINGS : places
    ACCOUNTS ||--o{ ALERTS : receives
    ACCOUNTS ||--o{ ACTIVITY_LOGS : performs
    AIRPORTS ||--o{ ROUTES : origin_or_destination
    ROUTES ||--o{ MANAGED_FLIGHTS : schedules
    AIRLINES ||--o{ MANAGED_FLIGHTS : operates

    ACCOUNTS {
        INTEGER id PK
        TEXT name
        TEXT email UK
        TEXT phone UK
        TEXT secret
        TEXT birth
        TEXT gender
        TEXT nationality
        TEXT avatar
        TEXT role
        INTEGER isActive
    }
    PASSENGERS {
        INTEGER id PK
        INTEGER owner FK
        TEXT name
        TEXT birth
        TEXT gender
        TEXT nationality
        TEXT documentType
        TEXT document
    }
    BOOKINGS {
        TEXT code PK
        INTEGER owner FK
        TEXT attempt UK
        TEXT status
        INTEGER createdAt
        TEXT payload
    }
    ALERTS {
        TEXT id PK
        INTEGER owner FK
        TEXT type
        TEXT title
        TEXT message
        INTEGER time
        TEXT bookingCode
        TEXT coupon
    }
    AIRPORTS {
        TEXT code PK
        TEXT name
        TEXT city
        TEXT country
        TEXT timezone
        INTEGER isActive
    }
    AIRLINES {
        TEXT code PK
        TEXT name
        TEXT country
        TEXT aircraft
        INTEGER carryOnKg
        INTEGER isActive
    }
    ROUTES {
        INTEGER id PK
        TEXT fromCode FK
        TEXT toCode FK
        INTEGER durationMinutes
        INTEGER distanceKm
        INTEGER isActive
    }
    MANAGED_FLIGHTS {
        INTEGER id PK
        TEXT flightNumber
        TEXT airlineCode FK
        INTEGER routeId FK
        TEXT departure
        TEXT arrival
        INTEGER price
        INTEGER totalSeats
        TEXT status
    }
    ACTIVITY_LOGS {
        INTEGER id PK
        INTEGER actorId FK
        TEXT actorName
        TEXT actorRole
        TEXT action
        TEXT targetType
        TEXT targetId
        INTEGER createdAt
        TEXT summary
    }
```

`UK` là unique index. Ba khóa ngoại đều dùng `ON DELETE CASCADE`.

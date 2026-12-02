# System architecture

EventSphere uses JavaFX for the desktop UI, Java services for application rules, and SQLite for durable state. `Main.launchWindow` initializes the database, loads the FXML shell, and wires the screen controllers through `AppContext`. The individual screens create dynamic JavaFX controls because the rows in each catalog, graph, and seat map depend on the database. CSS provides the shared visual system.

```mermaid
flowchart LR
    A["Main + FXML shell"] --> B["Dashboard, catalog, reservations, bookings, check-in, reports"]
    B --> C["AppContext → domain services"]
    C --> D["Repositories and prepared statements"]
    C --> E["SeatRecommendationStrategy and PricingStrategy"]
    D --> F["Database"]
    C --> F
    F --> G[("SQLite file")]
```

The catalog controllers collect form values and show service errors. `OverviewController` renders analytics queries in charts and tables. `ReservationController` builds the seat chart and passes selected seat IDs to `BookingService`. The service rechecks availability in the database transaction before allocating seats. A preview is derived from stored tickets, which retain their original seat-level charged price even if an organizer changes event rates later.

## UML class diagram

```mermaid
classDiagram
    class Repository~T~ {
        <<interface>>
        +list() List
        +find(id) Optional
    }
    class PricingStrategy {
        <<interface>>
        +price(eventPrices) long
    }
    class SeatRecommendationStrategy {
        <<interface>>
        +recommend(seats, groupSize, category, budget, position) List
    }
    class Ticket {
        <<abstract>>
        -Details details
        +id() String
        +priceCentavos() long
        +category() TicketCategory
    }
    class BookingService {
        +seats(eventId) List
        +book(eventId, customer, seatIds, paymentStatus) Booking
        +cancel(bookingId) void
    }
    class TicketService {
        +list(bookingId) List
        +validate(eventId, ticketId) CheckInResult
        +checkIn(eventId, ticketId) CheckInResult
    }
    class EventService {
        +save(event) Event
        +cancel(id) void
    }
    class VenueService {
        +save(venue) Venue
        +preview(venue) List
    }
    Repository <|.. EventRepository
    Repository <|.. VenueRepository
    Ticket <|-- VIPTicket
    Ticket <|-- PremiumTicket
    Ticket <|-- GeneralAdmissionTicket
    PricingStrategy <|.. TicketCategory
    PricingService ..> PricingStrategy
    SeatRecommendationStrategy <|.. SeatRecommendationService
    Venue *-- SeatingSection
    Ticket --> TicketCategory
    Event --> EventStatus
    Booking --> PaymentStatus
    BookingService --> BookingRepository
    BookingService --> TicketRepository
    BookingService --> PricingService
    TicketService --> TicketRepository
    TicketRepository ..> Ticket
    EventService --> EventRepository
    VenueService --> VenueRepository
```

## Database ER diagram

```mermaid
erDiagram
    VENUES ||--o{ SEATING_SECTIONS : defines
    VENUES ||--o{ VENUE_SEATS : contains
    SEATING_SECTIONS ||--o{ VENUE_SEATS : groups
    VENUES ||--o{ EVENTS : hosts
    EVENTS ||--o{ EVENT_PRICES : sets
    EVENTS ||--o{ EVENT_SEATS : inventories
    VENUE_SEATS ||--o{ EVENT_SEATS : represented_in
    EVENTS ||--o{ BOOKINGS : receives
    CUSTOMERS ||--o{ BOOKINGS : places
    BOOKINGS ||--o{ BOOKING_SEATS : includes
    EVENT_SEATS ||--o{ BOOKING_SEATS : allocation_history
    BOOKING_SEATS ||--o| TICKETS : issues
    TICKETS ||--o| CHECK_INS : records

    EVENTS {
        integer id PK
        integer venue_id FK
        text starts_at
        text ends_at
        text status
    }
    EVENT_SEATS {
        integer event_id PK,FK
        integer seat_id PK,FK
    }
    BOOKINGS {
        integer id PK
        text reference UK
        integer event_id FK
        integer customer_id FK
        integer total_centavos
        text status
        text payment_status
    }
    BOOKING_SEATS {
        integer booking_id PK,FK
        integer seat_id PK,FK
        integer event_id FK
        integer price_centavos
        integer released
    }
    TICKETS {
        text id PK
        integer booking_id FK
        integer seat_id FK
        text status
    }
    CHECK_INS {
        text ticket_id PK,FK
        text checked_in_at
    }
```

The schema is in [db/schema.sql](../src/main/resources/db/schema.sql). Venue seats define physical positions and categories. Event seats form an independent inventory for each event, so two events at the same venue can allocate the same labeled seat independently. Event prices are keyed by event and category. The composite foreign keys on booking seats tie the allocation to its booking and event inventory.

The partial unique index `active_seat_allocation` allows only one unreleased allocation per event and seat. A canceled allocation remains in the database for audit. The check-in table uses the ticket ID as its primary key. Booking and ticket references also have database uniqueness constraints. `app_metadata` stores application settings. `DemoData` maintains a foreign-key-backed registry of sample records for scoped reset.

[Database.java](../src/main/java/com/eventsphere/database/Database.java) enables foreign keys and a busy timeout on every connection. It uses WAL mode and `BEGIN IMMEDIATE` for writes. An exception during writes rolls back the full transaction. Service checks and database constraints work together to protect against stale selections and concurrent reservations.

## OOP examples in the code

| Concept | How EventSphere uses it |
| --- | --- |
| Encapsulation | [Ticket.java](../src/main/java/com/eventsphere/models/Ticket.java) keeps immutable details private. [Event.java](../src/main/java/com/eventsphere/models/Event.java) copies its category price map. Repositories expose domain objects and keep mapping logic private. |
| Inheritance | [VIPTicket](../src/main/java/com/eventsphere/models/VIPTicket.java), [PremiumTicket](../src/main/java/com/eventsphere/models/PremiumTicket.java), and [GeneralAdmissionTicket](../src/main/java/com/eventsphere/models/GeneralAdmissionTicket.java) extend the abstract ticket type and override its category. |
| Runtime polymorphism | [TicketRepository](../src/main/java/com/eventsphere/repositories/TicketRepository.java) reconstructs concrete ticket types for a `List<Ticket>`. The preview calls `category()` on the base type. [PricingService](../src/main/java/com/eventsphere/services/PricingService.java) invokes the `PricingStrategy` supplied by the seat's [TicketCategory](../src/main/java/com/eventsphere/models/TicketCategory.java), which selects that category's configured rate. |
| Abstraction | [Repository](../src/main/java/com/eventsphere/interfaces/Repository.java) defines list and lookup operations. [SeatRecommendationStrategy](../src/main/java/com/eventsphere/interfaces/SeatRecommendationStrategy.java) defines a recommendation contract independent of JavaFX and SQLite. |
| Composition and collections | A venue contains sections and an event contains category prices. [BookingService](../src/main/java/com/eventsphere/services/BookingService.java) uses a `HashMap` to find seats by ID and an `ArrayList` to collect allocations before saving. |
| Exceptions | [AppException](../src/main/java/com/eventsphere/exceptions/AppException.java) carries business and database errors to the caller. The transaction scope rolls back a failed write and JavaFX presents a message. |

CREATE TABLE IF NOT EXISTS app_metadata (
    key TEXT PRIMARY KEY,
    value TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS venues (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    name TEXT NOT NULL COLLATE NOCASE UNIQUE,
    location TEXT NOT NULL,
    rows INTEGER NOT NULL CHECK (rows BETWEEN 3 AND 26),
    seats_per_row INTEGER NOT NULL CHECK (seats_per_row BETWEEN 3 AND 40)
);
CREATE TABLE IF NOT EXISTS seating_sections (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    venue_id INTEGER NOT NULL REFERENCES venues(id) ON DELETE CASCADE,
    name TEXT NOT NULL COLLATE NOCASE,
    first_seat INTEGER NOT NULL CHECK (first_seat > 0),
    last_seat INTEGER NOT NULL CHECK (last_seat >= first_seat),
    UNIQUE (venue_id, name),
    UNIQUE (venue_id, id)
);
CREATE TABLE IF NOT EXISTS venue_seats (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    venue_id INTEGER NOT NULL REFERENCES venues(id) ON DELETE CASCADE,
    section_id INTEGER NOT NULL,
    row_number INTEGER NOT NULL CHECK (row_number > 0),
    seat_number INTEGER NOT NULL CHECK (seat_number > 0),
    label TEXT NOT NULL,
    category TEXT NOT NULL CHECK (category IN ('VIP', 'PREMIUM', 'GENERAL_ADMISSION')),
    UNIQUE (venue_id, row_number, seat_number),
    UNIQUE (venue_id, label),
    FOREIGN KEY (venue_id, section_id) REFERENCES seating_sections (venue_id, id) ON DELETE CASCADE
);
CREATE TABLE IF NOT EXISTS events (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    name TEXT NOT NULL,
    description TEXT NOT NULL,
    category TEXT NOT NULL,
    venue_id INTEGER NOT NULL REFERENCES venues(id),
    starts_at TEXT NOT NULL,
    ends_at TEXT NOT NULL CHECK (ends_at > starts_at),
    status TEXT NOT NULL CHECK (status IN ('DRAFT', 'ACTIVE', 'COMPLETED', 'CANCELLED'))
);
CREATE INDEX IF NOT EXISTS event_schedule ON events (venue_id, starts_at, ends_at);
CREATE TABLE IF NOT EXISTS event_prices (
    event_id INTEGER NOT NULL REFERENCES events(id) ON DELETE CASCADE,
    category TEXT NOT NULL CHECK (category IN ('VIP', 'PREMIUM', 'GENERAL_ADMISSION')),
    price_centavos INTEGER NOT NULL CHECK (price_centavos >= 0),
    PRIMARY KEY (event_id, category)
);
CREATE TABLE IF NOT EXISTS event_seats (
    event_id INTEGER NOT NULL REFERENCES events(id) ON DELETE CASCADE,
    seat_id INTEGER NOT NULL REFERENCES venue_seats(id),
    PRIMARY KEY (event_id, seat_id)
);
CREATE TABLE IF NOT EXISTS customers (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    name TEXT NOT NULL,
    email TEXT NOT NULL,
    phone TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS bookings (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    reference TEXT NOT NULL UNIQUE,
    event_id INTEGER NOT NULL REFERENCES events(id),
    customer_id INTEGER NOT NULL REFERENCES customers(id),
    booked_at TEXT NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('CONFIRMED', 'CANCELLED')),
    payment_status TEXT NOT NULL CHECK (payment_status IN ('PAID', 'PENDING')),
    total_centavos INTEGER NOT NULL CHECK (total_centavos >= 0),
    UNIQUE (id, event_id)
);
CREATE INDEX IF NOT EXISTS bookings_event_date ON bookings (event_id, booked_at);
CREATE TABLE IF NOT EXISTS booking_seats (
    booking_id INTEGER NOT NULL,
    event_id INTEGER NOT NULL,
    seat_id INTEGER NOT NULL,
    price_centavos INTEGER NOT NULL CHECK (price_centavos >= 0),
    released INTEGER NOT NULL DEFAULT 0 CHECK (released IN (0, 1)),
    PRIMARY KEY (booking_id, seat_id),
    FOREIGN KEY (booking_id, event_id) REFERENCES bookings(id, event_id) ON DELETE CASCADE,
    FOREIGN KEY (event_id, seat_id) REFERENCES event_seats(event_id, seat_id)
);
CREATE UNIQUE INDEX IF NOT EXISTS active_seat_allocation
    ON booking_seats (event_id, seat_id) WHERE released = 0;
CREATE TABLE IF NOT EXISTS tickets (
    id TEXT PRIMARY KEY,
    booking_id INTEGER NOT NULL,
    seat_id INTEGER NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('VALID', 'CHECKED_IN', 'CANCELLED')),
    UNIQUE (booking_id, seat_id),
    FOREIGN KEY (booking_id, seat_id) REFERENCES booking_seats(booking_id, seat_id) ON DELETE CASCADE
);
CREATE TABLE IF NOT EXISTS check_ins (
    ticket_id TEXT PRIMARY KEY REFERENCES tickets(id) ON DELETE CASCADE,
    checked_in_at TEXT NOT NULL
);

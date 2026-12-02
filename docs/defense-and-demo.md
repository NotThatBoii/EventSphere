# Live demonstration and OOP defense

## December 7, 2026 demonstration

Allow eight to ten minutes. Use a display at 1366 × 768 or larger. Reserve two extra minutes for questions and a restart.

### Before presenting

1. Open a PowerShell terminal in the repository. Check that `java -version` reports JDK 21 and `mvn -version` reports Maven using JDK 21.
2. Run `mvn clean test`, then `mvn clean javafx:run`. Do this rehearsal with network access so Maven can download the Windows JavaFX dependencies. EventSphere itself uses the local SQLite file throughout the demonstration.
3. Open **Settings** to verify the database path. The first run on an empty database loads three sample venues and five Philippine university events, with reservations and prior check-ins. **Reset demonstration data** refreshes the tracked samples after confirmation. Organizer-created records and the sample venues or events those records reference are preserved.
4. Check that **Engineering Night 2026** is still accepting reservations. Its initial date is seven days after sample setup. Read the current date from the event record. Keep this guide and the passing test results open in a separate window.

### Present the complete workflow

| Time | Action | Expected result and talking point |
| --- | --- | --- |
| 0:00–1:00 | Open **Dashboard**. Point out recorded revenue, upcoming events, occupancy, recent reservations, and ticket sales. Hover over a ticket sales point. | The dashboard reads the local records. A `Pending` booking holds seats but contributes no paid sales or revenue. |
| 1:00–2:30 | Open **Venues** and click **New venue**. Enter **CpE Demo Hall**, **Talamban, Cebu City**, `6` rows, and `14` seats per row. Keep the default Left, Center, and Right sections. Inspect the stage, two aisle gaps, and category bands. Click **Save venue**. | Each row has the same section boundaries. Seat labels and categories come from the layout generator. If this venue already exists from rehearsal, select it and show its existing layout. |
| 2:30–3:30 | In **Events**, click **New event**. Enter **CpE Demo Conference**, category **Academic**, and the new venue. Enter December 21, 2026, from `18:00` to `20:30`, in **Active** status. Set VIP to `800.00`, Premium to `500.00`, and General admission to `250.00`. Save or show the saved record if it exists from rehearsal. Attempt a second event at the same venue on that date from `19:00` to `21:00`, then dismiss the form after the validation message. | Event-specific prices are independent of the venue. The same venue can host other events at different times. The overlapping schedule is rejected before any second event is saved. |
| 3:30–5:00 | Open **Reservations** and select **Engineering Night 2026**. Set **Group size** to `2`, **Preferred category** to **General admission**, and **Preferred position** to **Center**. Enter `1` in **Max group budget (₱)** and click **Find adjacent seats**. Change it to `800` and try again. | The smaller budget yields no match. A suitable pair in one row and section is highlighted at the higher budget. Read the row and seat numbers and note that they sit on the same side of each aisle. If earlier rehearsals used the suggested seats, repeat this step on **CpE Demo Conference**. |
| 5:00–6:00 | Enter **Andrea Reyes**, `andrea.reyes@example.com`, and optionally `09171234567`. Keep the simulated payment status **Paid**. Click **Confirm reservation**, review the seat numbers and peso total, and confirm. | The selected seats turn reserved. One booking and one ticket per seat are committed together. Note the booking reference. |
| 6:00–7:00 | Open **Bookings**. Search for **Andrea Reyes** or the reference. Select the booking and click **View tickets**. Use the ticket selector to show the two seats and their distinct identifiers. Click **Copy ticket ID**. Optionally click **Export PNG** and save the currently displayed ticket. | The ticket preview shows the event, venue, attendee, seat, category, price, and status. The PNG also carries the ticket ID. |
| 7:00–8:00 | Open **Check-In**. Paste the ID. Select a different **Expected event** and click **Validate ticket** to show the mismatch. Choose the actual event and validate again. Click **Check in attendee**. Validate the same ID again. | The correct event yields a valid ticket, then a completed check-in. The second validation reports that the ticket has already been used. |
| 8:00–9:00 | Open **Reports**. Select the event you booked and set the date range to today's booking date. Click **Apply filters**. Review paid sales, occupancy, and attendance. Clear the filter to restore the comparison across events. | The new reservation appears under its booking date. The checked-in seat is recorded immediately. Show the paid category chart and the event performance table. |

### Optional verification during questions

- To demonstrate cancellation, make a separate one-seat reservation under **Paolo Santos**. Copy that ticket's ID, cancel the booking in **Bookings**, and validate the copied ID in **Check-In**. Return to **Reservations** and point to the released seat. Compare reports before and after to show the paid total decrease and the cancellation count increase.
- To demonstrate persistence, close and relaunch EventSphere. Search for **Andrea Reyes** in **Bookings** and validate the same ticket again. The booking and used ticket state survive the restart.
- To demonstrate a protected layout, try changing the row count of the venue hosting the newly booked event. The data service guards the established inventory when a venue has booking history.

## Professor questions and answers

### Where are the four pillars of OOP?

**Encapsulation.** `Ticket` holds private, final ticket details. Its constructor requires complete data, and the details constructor rejects negative prices. Accessors expose the saved values. Services control operations that change persisted bookings and attendance. [Ticket.java](../src/main/java/com/eventsphere/models/Ticket.java)

**Inheritance.** `VIPTicket`, `PremiumTicket`, and `GeneralAdmissionTicket` extend `Ticket`. They share a single set of stored ticket details and specialize the `category()` method. [Ticket hierarchy](../src/main/java/com/eventsphere/models/)

**Polymorphism.** The ticket repository materializes the category-specific subclass and returns it through a `Ticket` reference. Calling `category()` uses the subclass implementation. Booking price calculation calls the `PricingStrategy` contract through `PricingService`, using the category to resolve the configured event rate. [TicketRepository.java](../src/main/java/com/eventsphere/repositories/TicketRepository.java) · [PricingService.java](../src/main/java/com/eventsphere/services/PricingService.java) · [TicketCategory.java](../src/main/java/com/eventsphere/models/TicketCategory.java)

**Abstraction.** `Repository<T>` defines shared reading operations, `SeatRecommendationStrategy` defines what a recommendation needs and returns, and `PricingStrategy` defines how to look up a per-ticket price. Each separates its caller from implementation details. [Interfaces](../src/main/java/com/eventsphere/interfaces/)

### How does the application find adjacent seats?

`SeatRecommendationService` sorts the event inventory by row and seat number. It examines contiguous windows of the requested size within each row. It rejects any window with an unavailable seat, a gap, a section change, a category mismatch, or a price above the budget. It ranks the remaining windows by distance to the preferred row, distance to the center of that row, total price, then row and starting seat for deterministic ties. With `n` seats and group size `g`, sorting takes `O(n log n)` time and checking the windows takes at most `O(n × g)` time. The reservation screen explains when no adjacent group matches the filters. [SeatRecommendationService.java](../src/main/java/com/eventsphere/services/SeatRecommendationService.java)

### Can two people reserve the same seat?

`BookingService` starts a database write transaction before it rereads availability, then writes customer, booking, allocations, and tickets. SQLite uses `BEGIN IMMEDIATE` for that transaction. A partial unique index on the event and seat IDs applies to every unreleased allocation. A rollback discards the complete booking if a write fails. The same physical seat can still belong to different events because the index includes the event ID. [BookingService.java](../src/main/java/com/eventsphere/services/BookingService.java) · [Database.java](../src/main/java/com/eventsphere/database/Database.java) · [schema.sql](../src/main/resources/db/schema.sql)

### How do you preserve booked seats and ticket history?

Event and venue services guard changes that would replace inventory with booking history. Prices are configured for an event and copied into each booking's seat records when the sale is made. Canceling a booking releases unused seats and invalidates the associated unused tickets. Checked-in seats and attendance remain recorded. [EventService.java](../src/main/java/com/eventsphere/services/EventService.java) · [VenueService.java](../src/main/java/com/eventsphere/services/VenueService.java) · [BookingRepository.java](../src/main/java/com/eventsphere/repositories/BookingRepository.java)

### What prevents a second check-in with the same ticket?

The service checks the expected event and current ticket status inside the check-in transaction. It then commits the status update and a check-in record together. The ticket ID is the primary key of the `check_ins` table, so each ticket has one check-in record. Copying or exporting a ticket keeps the same identifier and its existing check-in state. [TicketService.java](../src/main/java/com/eventsphere/services/TicketService.java) · [schema.sql](../src/main/resources/db/schema.sql)

### What do the financial and attendance metrics count?

Recorded revenue includes confirmed bookings marked **Paid**. Bookings marked **Pending** can hold seats and appear in occupancy while contributing zero revenue. Canceled bookings have their own count. Event occupancy divides held seats by event capacity. Attendance compares recorded check-ins to held seats in the filtered data. Date filters scope reports by booking date. Prices and totals use integer centavos in SQLite and Java so peso totals remain exact. [AnalyticsService.java](../src/main/java/com/eventsphere/services/AnalyticsService.java)

### Why use JavaFX, JDBC, and SQLite?

JavaFX supplies native desktop input controls, charts, and seat buttons. FXML describes the application shell, while controllers build controls from the current event and seat data. JDBC prepared statements connect repository methods to SQLite. The organizer gets a single persistent local file that works offline once the application dependencies are available. [Shell layout](../src/main/resources/fxml/shell.fxml) · [Database.java](../src/main/java/com/eventsphere/database/Database.java)

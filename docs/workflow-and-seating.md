# Workflow and seat recommendations

## Organizer workflow

```mermaid
flowchart LR
    A["Create venue and sections"] --> B["Schedule event and set PHP prices"]
    B --> C["Pick seats or request an adjacent group"]
    C --> D["Enter contact and simulated payment"]
    D --> E["Confirm and issue one ticket per seat"]
    E --> F["Preview ticket or copy its ID"]
    F --> G["Validate against the expected event"]
    G --> H["Record one check-in"]
    E --> I["Cancel booking"]
    I --> J["Release unused seats and invalidate their tickets"]
    H --> K["Refresh attendance and reports"]
```

1. Create a venue with named sections that cover all columns once. Sections are separated by aisles. The app assigns VIP rows at the front, Premium behind them, and General Admission at the rear.
2. Create an event with a venue, start and end, status, and three rates. Schedule intervals overlap when `existing.start < new.end` and `existing.end > new.start`. Events may meet at their endpoints. Draft, active, and completed events retain their schedule. Cancellation releases the time slot.
3. Select an active event that has not ended. Pick available seats manually or use the group recommendation. Enter a customer name and at least one contact method, select a simulated payment status, and confirm.
4. The booking creates a reference and one ticket per seat. The confirmation transaction checks current inventory and pricing, then writes the customer, booking, allocations, and tickets together.
5. In **Bookings**, choose a reservation and open its tickets. Copy an ID or export a PNG. In **Check-In**, choose the expected event and validate the ID. A successful check-in updates its ticket, the seat map, and attendance totals.
6. A cancellation releases unused seats and invalidates their tickets. Checked-in seats and attendance records are retained. A canceled booking is excluded from revenue. Events and venues with dependent booking history are protected from changes that would destroy their seat mapping.

## How the recommendation works

[SeatRecommendationService.java](../src/main/java/com/eventsphere/services/SeatRecommendationService.java) accepts the event's seat inventory, group size, optional category, maximum total in centavos, and preferred row region. It returns the highest-ranked exact group. The controller highlights that group and shows its total.

- Sort seats by row and seat number. Determine the first, last, and midpoint rows from the chart.
- For each row, slide a window of the requested group size over its numbered seats. A window is feasible when every seat is available, all seat numbers are consecutive, all seats are in the same section, an optional category matches every seat, and the group total is within budget.
- Rank feasible windows first by distance to the selected row region, then by distance between the group midpoint and row center, then by the total price. Lower row and starting seat numbers break ties. With **Any position**, every row receives the same row-distance score.
- An empty result tells the organizer to adjust criteria or pick seats manually. The service does not automatically split a group.

For example, suppose row E has sections with seats **1–5**, **6–11**, and **12–16**. Seats E5 and E6 cannot form a two-person recommendation because the aisle separates them. If E7 and E8 are available at ₱250 each, the group is feasible at a ₱500 limit. If E8 has already been reserved, that candidate is rejected.

For `n` seats and group size `g`, the sort is `O(n log n)`, and checking the sliding windows is at most `O(n × g)`. Venue grids are bounded to 1,040 seats. [SeatRecommendationServiceTest.java](../src/test/java/com/eventsphere/SeatRecommendationServiceTest.java) checks ranking and filtering without a database or the JavaFX runtime.

## Report definitions

| Metric | Definition |
| --- | --- |
| Confirmed bookings | Confirmed reservations, including pending simulated payments. |
| Tickets sold | Unreleased seats in confirmed, simulated paid bookings. |
| Revenue | Stored total for confirmed, simulated paid bookings. |
| Occupancy | Unreleased allocations as a share of event capacity. Dashboard and report averages omit canceled events. |
| Attendance | Recorded check-ins as a share of unreleased allocations. |
| Canceled bookings | Bookings whose status became canceled, including cancellations triggered by the event's cancellation. |

Reports apply the date range to the time a booking was recorded, including both boundary dates. A check-in is attributed to its original booking when filtering. The **Event performance** table includes every selected event, including those with zero matching bookings. Dashboard ticket sales use the last 14 calendar days.

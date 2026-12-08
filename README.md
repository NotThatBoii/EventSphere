# EventSphere

EventSphere is a native JavaFX organizer application for event ticketing, group seat reservation, and attendee check-in. It was built for a university Object-Oriented Programming course. Its SQLite database stores events, seating, bookings, tickets, and check-ins locally.

![EventSphere dashboard with metrics, ticket sales, and seat occupancy](docs/screenshots/dashboard.png)

## Features

| Screen | What organizers can do |
| --- | --- |
| Dashboard | Review upcoming events, recent reservations, confirmed bookings, paid sales, revenue, and occupancy. |
| Events | Search, filter, create, edit, and cancel events. Set category prices in Philippine pesos. The venue schedule is checked before saving. |
| Venues | Configure a rectangular seating grid and named sections, then preview rows, categories, and aisles. |
| Reservations | Pick seats on a live chart or find an adjacent group by ticket category, budget, and front, center, or rear preference. |
| Bookings | Find reservations, view tickets, copy ticket IDs, export ticket previews to PNG, and cancel bookings. |
| Check-In | Validate a ticket ID against an event and record a single check-in. See attendance update immediately. |
| Reports | Compare event revenue, paid ticket volume, category distribution, occupancy, attendance, and cancellations. Filter by event and booking date. |
| Settings | Set the sidebar width, view the database path, and restore the demonstration records with confirmation. |

![Seat reservations with an adjacent group selected](docs/screenshots/reservations.png)

## Install and launch on Windows

1. Install **JDK 21** and **Apache Maven 3.9 or later**. Set `JAVA_HOME` to the JDK folder and add the Maven `bin` folder to PATH. Open a fresh terminal and run `mvn -version`. Its Java version should be 21.
2. Download and extract the **main** branch ZIP from GitHub, or run `git clone --branch main https://github.com/NotThatBoii/EventSphere.git`.
3. Open the extracted project folder containing `pom.xml` and double-click **Launch-EventSphere.bat**. Leave its console open while using the app. The first launch needs internet access to download dependencies. Launch it once before your presentation to populate the Maven cache.
4. EventSphere creates its local SQLite database and fictional demo records on the new computer. Copy the entire source folder when transferring the project, including `src/main/resources`, `pom.xml`, and the launcher.

### VS Code

Install the Extension Pack for Java. Choose **File → Open Folder** and select the folder containing `pom.xml`. In **Java: Configure Java Runtime**, select JDK 21. Open **Terminal → New Terminal** and run `mvn compile javafx:run`, or use the Windows launcher.

### Eclipse

Use **File → Import → Maven → Existing Maven Projects** and choose the folder containing `pom.xml`. Under **Preferences → Java → Installed JREs**, select your JDK 21. Right-click the project, choose **Run As → Maven build…**, enter `compile javafx:run` in **Goals**, select JDK 21 on the **JRE** tab, and click **Run**.

## Demonstration database

The default file is `%USERPROFILE%\.eventsphere\eventsphere.db`. On the first launch against an empty database, EventSphere creates the schema and inserts five fictional Philippine campus events, three venues, and sample bookings, tickets, and check-ins. Upcoming sample dates are relative to the setup date. Settings shows the actual database path. A previously populated database is opened as-is.

**Settings → Reset demonstration data** prompts for confirmation. It recreates registered sample records. Organizer-added records and sample venues or events still referenced by organizer records are preserved. Sample bookings and their original ticket IDs are replaced, so perform a reset before starting a rehearsal.

The Java system property `eventsphere.database` can point to a different database. For a separate rehearsal on Windows, use a new PowerShell window and run the following from the project directory.

```powershell
$env:JAVA_TOOL_OPTIONS = '-Deventsphere.database=target/launch-data/eventsphere.db'
mvn javafx:run
Remove-Item Env:JAVA_TOOL_OPTIONS
```

Use a path outside `target` if that database needs to survive `mvn clean`.

## Tests and screenshots

JUnit 5 integration tests use temporary SQLite files. They cover schedule conflicts, seat generation and boundaries, recommendation ranking and budgets, unique reservations under contention, rollback, pricing, cancellation, ticket validation, duplicate check-in, analytics, demo reset, and persistence.

Run the desktop smoke test on an interactive Windows desktop. It opens the native window, exercises management and attendee workflows, and saves rendered images to `target/smoke`.

```powershell
mvn "-Deventsphere.guiSmoke=true" test
```

The [ticket preview](docs/screenshots/ticket.png) and [reports view](docs/screenshots/reports.png) were also captured from the running application. The repository screenshots contain fictional data.

## Technology and project structure

Java 21, JavaFX 21, Maven, FXML, JavaFX CSS, SQLite with JDBC, JUnit 5, and Git.

| Path | Contents |
| --- | --- |
| `src/main/java/com/eventsphere` | Launcher and shared application context |
| `controllers` | JavaFX navigation, screens, dialogs, and interactive seat map |
| `models`, `interfaces`, `services` | Domain objects, contracts, and application rules |
| `repositories`, `database` | Prepared SQL, database initialization, transaction handling, and seed data |
| `src/main/resources` | FXML shell, CSS, and SQLite schema |
| `src/test/java` | Service, persistence, analytics, and opt-in desktop tests |
| `docs` | Diagrams, technical notes, screenshots, defense questions, and live demo script |

- [Architecture, UML, and database ER diagram](docs/architecture.md)
- [Application workflow and recommendation algorithm](docs/workflow-and-seating.md)
- [Demonstration walkthrough and professor Q&A](docs/defense-and-demo.md)

## Known limitations

- This is a local, single-workspace organizer application. It has no user accounts, network sync, or online payment processing.
- Tickets support manual ID validation and PNG export. QR generation and scanning are outside this release.
- The seat editor supports rectangular layouts of 3–26 rows and 3–40 seats per row. Sections are column ranges and category tiers are assigned by row.
- The recommendation service returns an exact adjacent group or reports that no group fits. Organizers can change their criteria or pick separated seats manually.
- Dates use the organizer computer's local time. Event status changes are managed by the organizer.

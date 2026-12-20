# Cinema Ticket Booking System (BIM2005 Term Project)

A terminal-based **Management Information System (MIS)** for managing cinema movies, screening sessions, seat availability grids, ticket bookings, FIFO waitlists, and stream-powered analytical reports. Built in **Java 25** with **Maven** and evolved from our BIM209 Cinema Ticket Booking System prototype.

---

## Features Overview

- **Connected Entities (4+):** `Movie`, `Session`, `Seat` (`SeatStatus`), `Booking`, and `WaitlistEntry`.
- **Full CRUD:**
  - **Movies:** add, list/filter/sort, find, update, safe delete (blocked while referenced by any session).
  - **Sessions:** add, list/filter/sort, find (with ASCII seat map), update (hall/time/price), safe delete (blocked while active bookings exist).
  - **Bookings & Seats:** atomic multi-seat reserve, list/filter, find, cancel (releases seats & checks waitlist), bulk atomic seat block/unblock.
- **Core Business Rules:**
  1. **Atomic seat reservation & no double booking:** all requested seats must exist, be unique, and be `AVAILABLE` before any seat is changed.
  2. **Maximum 10 seats per booking.**
  3. **No overlapping sessions in the same hall:** half-open interval overlap check `[newStart, newEnd)` using movie duration.
  4. **Strict future date/time validation:** `YYYY-MM-DD HH:MM` (`ResolverStyle.STRICT`), rejecting invalid dates (e.g., `2026-02-30`) and past dates.
  5. **Seat grid bounds (1–26 rows and columns)** validated via custom runtime `@Range` annotation.
  6. **Referential integrity & seat protection:** active bookings block session deletion; scheduled sessions block movie deletion; reserved seats cannot be blocked.
  7. **Turkish-locale safety:** all ID and seat code normalization uses `Locale.ENGLISH` (`i1` → `I1`, never `İ1`).
  8. **FIFO waitlist (`ArrayDeque`):** notified automatically when a booking is cancelled and enough seats become available.
- **Search & Filter:** filter movies (`--genre`, `--title`, `--min-duration`, `--max-duration`, `--sort`), sessions (`--movie`, `--hall`, `--date`, `--min-available`, `--sort`), and bookings (`--customer`, `--session`, `--status`).
- **Stream-Based Reports & CSV Export:** `occupancy`, `popular-movies`, `revenue`, `customer-activity`, plus `report export --report <name> --out <path>` using safe atomic writes.
- **Dual Storage Backends (Bonus):**
  - Default: **UTF-8 CSV files** (`--storage file`) with `java.nio.file`, try-with-resources, temp file + `ATOMIC_MOVE`.
  - Bonus: **Embedded H2 JDBC database** (`--storage db`) implementing the exact same `Repository<T, ID>` interface, using `PreparedStatement` only, creating tables automatically on startup, and running core booking/cancellation processes inside JDBC transactions (`commit` / `rollback`).
- **Background Concurrency:** `ScheduledExecutorService` daemon thread auto-saves dirty state every `CINEMA_AUTOSAVE_SECONDS` seconds (default `60`) and shuts down cleanly on exit.
- **Robust CLI Handling:** `--help`, `--version`, `--data-dir`, `--storage`; exit code `0` on success, `2` on wrong usage; results go to `stdout`, errors go to `stderr`. Bad input never crashes the program.

---

## Build, Test, and Run

### Requirements
- **JDK 25** (or newer JDK with `--release 25` support)
- No global Maven installation required — use the included Maven wrapper (`./mvnw` or `mvnw.cmd`).

### Build Runnable JAR
```bash
./mvnw clean package
```
This runs the JUnit 5 test suite and builds the self-contained runnable JAR (including the H2 JDBC driver) at:
`target/cinema-booking-system.jar`

### Run Tests Only
```bash
./mvnw test
```

### Run Options
```bash
java -jar target/cinema-booking-system.jar --help
java -jar target/cinema-booking-system.jar --version
java -jar target/cinema-booking-system.jar --data-dir ./data
java -jar target/cinema-booking-system.jar --data-dir ./data-db --storage db
```

One-shot command mode is also supported:
```bash
java -jar target/cinema-booking-system.jar --data-dir ./data movie list
```

### Environment Variables
| Variable | Default | Purpose |
|---|---|---|
| `CINEMA_AUTOSAVE_SECONDS` | `60` | Interval (in seconds) for the background auto-save task. |
| `CINEMA_TICKET_PRICE` | `150.00` | Default ticket price assigned when creating new sessions without `--price`. |

Example:
```bash
CINEMA_AUTOSAVE_SECONDS=30 CINEMA_TICKET_PRICE=180 java -jar target/cinema-booking-system.jar --data-dir ./data
```

---

## Commands Reference

| Command | Description |
|---|---|
| `help` | List all registered commands (auto-generated from `@Command` annotations). |
| `save` | Immediately persist all records to storage. |
| `exit` / `quit` | Save data, stop auto-save cleanly, and exit. |
| `movie add --id M4 --title "Inception" --genre "Sci-Fi" --duration 148` | Create a movie. |
| `movie list [--genre G] [--title T] [--min-duration N] [--max-duration N] [--sort title\|duration]` | List/filter/sort movies. |
| `movie find --id M1` | Show a movie by ID. |
| `movie update --id M1 [--title ...] [--genre ...] [--duration N]` | Update movie fields (checks session conflicts if duration changes). |
| `movie delete --id M4` | Delete a movie if no session references it. |
| `session add --id S5 --movie M1 --hall "Hall 3" --time "2027-01-10 20:00" --rows 4 --cols 6 [--price 180]` | Schedule a session. |
| `session list [--movie M1] [--hall "Hall 1"] [--date 2026-12-21] [--min-available N] [--sort time\|available]` | List/filter/sort sessions. |
| `session find --id S1` | Show session details and seat map. |
| `session update --id S1 [--hall ...] [--time ...] [--price P]` | Update session hall, date/time, or ticket price. |
| `session delete --id S4` | Delete a session with no active bookings. |
| `seat map --session S1` | Display the ASCII seat grid (`[O]` Available, `[X]` Reserved, `[-]` Blocked). |
| `seat block --session S1 --seats A1,A2` | Atomically block available seats for maintenance. |
| `seat unblock --session S1 --seats A1,A2` | Atomically unblock maintenance seats. |
| `booking reserve --session S1 --customer "Ali Kaya" --seats A1,A2` | Atomically reserve seats (max 10). |
| `booking list [--customer C] [--session S1] [--status active\|cancelled]` | List/filter bookings. |
| `booking find --id BK-101` | Show full booking summary. |
| `booking cancel --id BK-101` | Cancel a booking, release seats, and check waitlist. |
| `waitlist add --session S1 --customer "Ayse Demir" --seats 2` | Add a customer to the FIFO waitlist. |
| `waitlist list` | Display all waitlist entries in FIFO order. |
| `report occupancy` | Show seat occupancy percentage per session (Streams). |
| `report popular-movies` | Rank movies by active seats sold and revenue (Streams). |
| `report revenue` | Show active/cancelled counts and revenue by hall (Streams). |
| `report customer-activity` | Summarize bookings, seats, and spend per customer (Streams). |
| `report export --report occupancy --out ./occupancy.csv` | Export any report to CSV with atomic write. |

### Example Session
```text
$ java -jar target/cinema-booking-system.jar --data-dir ./data
Cinema Ticket Booking System v1.0.0
Storage   : file (CSV in /path/to/data)
Auto-save : every 60s (env: CINEMA_AUTOSAVE_SECONDS)
Type 'help' to list commands, or 'exit' to quit.
cinema> movie add --id M4 --title "Interstellar" --genre "Sci-Fi" --duration 169
Movie added: M4 - Interstellar (Sci-Fi, 169 min)
cinema> booking reserve --session S1 --customer "Ali Kaya" --seats A1,A2
Reservation confirmed!
----------------------------------
Booking ID : BK-102
Status     : ACTIVE
Customer   : Ali Kaya
Session    : S1
Movie      : Avengers: Doomsday (Action/Sci-Fi, 165 min)
Hall       : Hall 1
Date/Time  : 2026-12-21 18:00
Seats      : A1, A2
Total Price: 300.00
...
----------------------------------
cinema> report occupancy
=== Session Occupancy Report ===
ID     Movie                      Hall     Date/Time         Total  Res  Blk Avail   Occ %
S1     Avengers: Doomsday         Hall 1   2026-12-21 18:00     12    3    1     8   25.0%
...
cinema> report export --report occupancy --out ./occupancy.csv
Exported 'occupancy' report to /path/to/occupancy.csv
cinema> exit
Data saved. Goodbye!
```

---

## Data Structure Choices

| Data Structure | Where Used | Why It Was Chosen |
|---|---|---|
| `ConcurrentHashMap<String, T>` | `InMemoryRepository<T>` | O(1) lookup by normalized ID and thread-safe access while the background auto-save thread reads snapshots concurrently with user commands. |
| `LinkedHashMap<String, Seat>` | `Session.seats` | Combines O(1) seat lookup by code (`"B3"`) with guaranteed row-major insertion order (`A1..A4, B1..B4`) for clean seat map rendering. |
| `LinkedHashSet<String>` | Seat validation in `CinemaManager` | Detects duplicate seat codes in O(1) while preserving the customer's requested seat order. |
| `ArrayDeque<WaitlistEntry>` | `CinemaManager.waitlist` | Efficient FIFO queue (`addLast` / iteration) for customers waiting for seats in busy sessions. |
| `TreeMap<String, RegisteredCommand>` | `CommandRegistry.commands` | Keeps discovered `@Command` entries sorted alphabetically so `help` output is deterministic and readable. |
| `ArrayList<T>` / immutable `.toList()` | Snapshots, booking seat lists, reports | Simple indexed access and safe defensive copies so callers cannot mutate internal state. |
| Java `record`s & `equals`/`hashCode` | `Movie`, `WaitlistEntry`, report rows, `Seat`, `Session`, `Booking` | Ensures value-based equality and consistent hashing across collections. |

---

## Course Topics Checklist (BIM2005)

| Week | Topic | Implementation |
|---|---|---|
| 1 | Command line | `--help`, `--version`, `--data-dir`, `--storage`, env vars `CINEMA_AUTOSAVE_SECONDS` & `CINEMA_TICKET_PRICE`, exit code `0`/`2`, stdout/stderr split (`AppConfig`, `CinemaApp`). |
| 2 | Git | Git repository with structured commits and `v1.0.0` tag. |
| 3 | Maven | `pom.xml` + Maven wrapper (`./mvnw`), Java 25 (`<release>25</release>`), runnable shaded JAR. |
| 4 | Data structures | Purposeful `ConcurrentHashMap`, `LinkedHashMap`, `LinkedHashSet`, `ArrayDeque`, `TreeMap`, `List`, records, and `equals`/`hashCode`. |
| 5 | Files | UTF-8 CSV persistence via `java.nio.file`, try-with-resources, temp file + `ATOMIC_MOVE`, plus CSV report export (`CsvUtils`, `FileStorageBackend`). |
| 6 | Generics | `Repository<T, ID>` implemented by both `InMemoryRepository<T>` and `Jdbc*Repository`, plus `SqlFunction<T, R>`. |
| 7 | Annotations | `@Override` everywhere applicable; custom runtime `@Command` (reflection dispatch & help) and `@NotBlank` / `@Range` (`Validator`). |
| 8 | Functional programming | Lambdas, method references (`Movie::movieId`, `Seat::release`), `Comparator.comparing`, `Predicate`, `Optional`. |
| 9 | Testing | 21 JUnit 5 tests across 3 test classes including failure, concurrency, locale, CSV, H2 transaction, and CLI cases (`./mvnw test`). |
| 10 | Streams | 4 analytical reports built with Streams (`ReportService`: occupancy, popular-movies, revenue, customer-activity). |
| 11 | Concurrency | Background auto-save daemon using `ScheduledExecutorService` with clean shutdown (`AutoSaveService`) + synchronized reservation lock. |
| 12 | Atomic variables | `AtomicInteger` (`bookingCounter`, `waitlistCounter`), `AtomicBoolean` (`dirty`, `running`, `closed`), `ConcurrentHashMap`. |
| 13–14 | Database (Bonus) | Embedded H2 JDBC backend (`--storage db`), schema auto-created on startup, `PreparedStatement` only, transactional booking/cancel (`commit`/`rollback`), same `Repository<T, ID>` contract. |

---

## Design Diagrams (from BIM209)
Original UML diagrams carried over from our BIM209 project are available in [`docs/`](docs/):
- `docs/class_diagram.png` / `docs/class_diagram.violet.html`
- `docs/use_case_diagram.png` / `docs/use_case_diagram.violet.html`

---

## Team Members & Contributions
- **Kemal Alperen ÖZKARA (10138815186):** Domain models (`Movie`, `Seat`, `Session`, `Booking`, `WaitlistEntry`), schedule conflict & date/time validation, `CinemaManager` core business logic.
- **İrfan Arda KOYGUN (10505256598):** Generic `Repository<T, ID>`, CSV atomic persistence (`CsvUtils`, `FileStorageBackend`), H2 JDBC bonus backend (`DatabaseManager`, `Jdbc*Repository`), Maven build & wrapper.
- **Eren KESGİN (10433261268):** Custom annotations (`@Command`, `@NotBlank`, `@Range`, `Validator`), CLI & `CommandRegistry`, Stream reports & CSV export (`ReportService`), `AutoSaveService`, and JUnit 5 test suite.

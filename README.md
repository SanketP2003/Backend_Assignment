# Project Proto - Machine Event Ingestion System

A high-performance Spring Boot application for ingesting and analyzing machine events.

## 1. Architecture
The application follows a standard layered architecture:
- **Controller Layer**: REST endpoints (`EventController`, `StatsController`) for event ingestion and statistics retrieval.
- **Service Layer**: Core business logic (`EventService`) handling validation, deduplication, and aggregation.
- **Data Access Layer**: 
    - `EventRepository` (JPA) for complex queries and statistics.
    - `JdbcTemplate` for high-performance batch ingestion to minimize overhead.
- **Database**: PostgreSQL (Neon Cloud) for persistent storage.

## 2. Dedupe/Update Logic
The system handles duplicate `eventId`s based on the following rules:
- **Existence Check**: Before processing, the system fetches existing records for all `eventId`s in the batch in a single query.
- **Deduplication**: If an incoming event has the same `eventId` and the payload (`machineId`, `durationMs`, `defectCount`) matches exactly, it is treated as a duplicate and ignored.
- **Updates**: If the `eventId` exists but the payload differs:
    - The system decides the "winning" record based on the `receivedTime` field.
    - If the incoming `receivedTime` is **strictly newer** (after) than the existing record's `receivedTime`, the existing record is overwritten with the new data.
    - If the incoming `receivedTime` is older than or equal to the existing one, the update is rejected. This ensures that in a distributed environment where events might arrive out of order, the database always retains the state from the latest successfully received transmission.
    - This approach is favored over using `eventTime` for updates because `receivedTime` represents the system's knowledge of the latest state, whereas `eventTime` might be subject to machine clock drift or late-arriving historical corrections that shouldn't necessarily overwrite more recent operational data.
- **New Records**: Events with previously unseen `eventId`s are inserted.

## 3. Thread-Safety
Thread-safety and data consistency are ensured through:
- **Transactional Semantics**: The `processBatch` method is marked with `@Transactional`, ensuring that all operations in a batch succeed or fail together.
- **Database Constraints**: A unique constraint on the `event_id` column prevents race conditions where two threads might try to insert the same event simultaneously.
- **Atomic Batch Operations**: By using `JdbcTemplate` for batch updates, the system reduces the window of contention and ensures that state transitions are handled by the database's internal locking mechanisms.

## 4. Data Model
### `machine_events` Table Schema
| Column | Type | Description |
| :--- | :--- | :--- |
| `event_id` | VARCHAR (PK) | Unique identifier for the event. |
| `machine_id` | VARCHAR | ID of the machine generating the event. |
| `event_time` | TIMESTAMP | When the event occurred. |
| `received_time`| TIMESTAMP | When the event was received by the source system. |
| `duration_ms` | BIGINT | Duration of the event in milliseconds. |
| `defect_count` | INTEGER | Number of defects (-1 indicates no data). |
| `line_id` | VARCHAR | Derived identifier for the production line (e.g., "Line-M1"). |

## 5. Performance Strategy
To meet the requirement of processing 1,000 events in under 1 second:
- **Bypassed JPA Overhead**: Standard JPA `saveAll` performs a "select-before-insert" for every record when IDs are manually assigned. We replaced this with `JdbcTemplate`.
- **Bulk Existence Check**: We use the PostgreSQL `ANY(?)` operator to check the existence of 1,000 IDs in a single round-trip:
  ```sql
  SELECT ... FROM machine_events WHERE event_id = ANY(?)
  ```
- **JDBC Batching**: Configured `reWriteBatchedInserts=true` and used `jdbcTemplate.batchUpdate` to group multiple INSERTs and UPDATEs into single network packets.
- **Denormalization**: `line_id` is calculated once during ingestion and stored, speeding up aggregation queries by avoiding string manipulation during `GROUP BY`.

## 6. Edge Cases & Assumptions
- **Defect Count = -1**: This value is treated as "missing data". It is ignored when calculating total defects but the event itself still counts towards the total number of events.
- **Validation**:
    - `durationMs` must be between 0 and 6 hours (21,600,000 ms).
    - `eventTime` cannot be more than 15 minutes in the future (allowing for minor clock drift).
- **Line ID Derivation**: Assumed that the first part of `machineId` (before the first hyphen) represents the line or factory segment.

## 7. Setup & Run Instructions
1. **Prerequisites**:
    - Java 21
    - Maven 3.9+
    - PostgreSQL (or use the provided Neon DB connection)
2. **Build**:
    ```bash
    mvn clean install
    ```
3. **Run**:
    ```bash
    mvn spring-boot:run
    ```
4. **Configuration**: Database connection and batch size settings are located in `src/main/resources/application.properties`.

## 8. Future Improvements
- **UPSERT Implementation**: Move the deduplication logic into the database using `INSERT ... ON CONFLICT` to reduce network round-trips from 3 to 1.
- **Caching**: Use Redis to store `eventId`s and their `receivedTime` for even faster existence checks.
- **API Documentation**: Integrate Swagger/OpenAPI for better endpoint discoverability.
- **Partitioning**: Partition the `machine_events` table by `event_time` to improve performance as the dataset grows.

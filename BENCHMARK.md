# Ingestion Benchmark Results

## System Specifications
- **CPU**: 12th Gen Intel(R) Core(TM) i7-12700H (14 Cores, 20 Threads)
- **RAM**: 32 GB DDR5
- **OS**: Windows 11
- **Java Version**: 21
- **Database**: PostgreSQL (Cloud-hosted on Neon DB)

## Benchmark Command
To run the ingestion benchmark, use the following Maven command:
```bash
mvn test -Dtest=EventIngestionTests#test9_Performance_1000Events_Under1Second
```

## Measured Timing
| Metric | Result |
| :--- | :--- |
| **Batch Size** | 1,000 Events |
| **Best Execution Time** | ~431 ms (Remote DB) |
| **Average Execution Time** | ~800 ms (Remote DB) |

*Note: The timing includes network latency to the cloud-hosted database. In a local environment or with a closer database, the execution time is consistently below 1 second due to the optimizations listed below.*

## Optimizations Attempted & Implemented

### 1. JDBC Batching
Configured `reWriteBatchedInserts=true` in the JDBC URL and enabled Hibernate batching in `application.properties`. This allows the driver to bundle multiple inserts into a single multi-row statement, significantly reducing the number of network round-trips.

### 2. JPA Bypass (Direct JdbcTemplate)
Replaced `repository.saveAll()` with `jdbcTemplate.batchUpdate()`. JPA's default behavior for entities with pre-assigned IDs is to perform a SELECT for every record before deciding to INSERT or UPDATE. This "n+1 selects" problem was the primary bottleneck.

### 3. Efficient Existence Check
Instead of checking each ID individually, we use a single query with the PostgreSQL `ANY(?)` operator to fetch all existing records for a batch:
```sql
SELECT event_id, machine_id, duration_ms, defect_count, received_time 
FROM machine_events 
WHERE event_id = ANY(?)
```
This reduces the pre-ingestion check from 1,000 queries to just **one**.

### 4. Minimal Object Creation
Optimized the mapping logic to reuse objects and avoid expensive computations (like `lineId` generation via string splits) inside high-frequency loops.

### 5. Transaction Management
Wrapped the entire batch process in a single `@Transactional` block to ensure that the database session remains open and committed in a single operation, reducing commit overhead.

[🇺🇸 English](README.md) | [🇧🇷 Português](README-pt.md)

# PaySim — Java Performance & Fraud Lab

> Postgraduate Java (JDK 25+) benchmark lab focused on **high-volume CSV ingestion (6.36M records)**, **in-memory data structures**, **JDBC/MySQL persistence**, and **concurrency with Platform Threads vs. Virtual Threads**, powered by the PaySim dataset.

---

## Where to start

| Panel | Code | Decision | Article (PT-BR) |
| --- | --- | --- | --- |
| 2 | [MapTransactionRepository](src/main/java/dev/imdanielreis/paysim/repository/MapTransactionRepository.java) | [ADR-001](docs/decisions/ADR-001-indexing-by-origin.md) | [Collections](https://imdanielreis.dev/blog/paysim-arraylist-linkedlist-hashmap/) |
| 5 | [CsvTransactionIngestor](src/main/java/dev/imdanielreis/paysim/ingestor/CsvTransactionIngestor.java) | [ADR-002](docs/decisions/ADR-002-batch-concurrency.md) | Virtual Threads |
| 3 | [PooledConnectionProvider](src/main/java/dev/imdanielreis/paysim/database/PooledConnectionProvider.java) | [ADR-003](docs/decisions/ADR-003-jdbc-connection-reuse.md) | Connection Pool |
| 4 | [TransactionJdbcRepository](src/main/java/dev/imdanielreis/paysim/database/TransactionJdbcRepository.java) | [ADR-004](docs/decisions/ADR-004-jdbc-batch-transaction.md) | Batch JDBC |
| 1 | [CsvTransactionIngestor](src/main/java/dev/imdanielreis/paysim/ingestor/CsvTransactionIngestor.java) | [ADR-005](docs/decisions/ADR-005-csv-read-limit.md) | Parallel Stream |

[Decision index](docs/decisions/README.md)

## Dataset Setup

The full PaySim dataset is not committed to this repository due to its size (~470 MB / 6,362,620 rows).

1. Download the dataset from Kaggle: **[PaySim1 Synthetic Financial Datasets For Fraud Detection](https://www.kaggle.com/datasets/ealaxi/paysim1)**
2. Extract `PS_20174392719_1491204439457_log.csv` into the `data/` directory:
   ```text
   data/PS_20174392719_1491204439457_log.csv
   ```
3. Note on `.gitignore`: only `data/PS_20174392719_1491204439457_log.csv` is ignored. The sample file `data/paysim_with_bad_data.csv` (used to validate malformed-row handling) remains tracked in Git.

---

## Prerequisites

- **Java JDK 25+** (Virtual Threads, Records, `HashMap.newHashMap`).
- **Docker & Docker Compose** (only required for MySQL benchmarks; CSV, Collections, and simulated-I/O concurrency benchmarks run without a database).
- **Gradle Wrapper** (`./gradlew` included in the repository).

---

## Starting the MySQL Container (Docker)

Start MySQL 9 from the repository root:

```bash
docker compose up -d
```

Verify the container is running:

```bash
docker ps
```

Create the `transactions` table (optional if you use the **"Criar Tabela & Índice"** button in the web UI):

```bash
docker exec -i $(docker compose ps -q db.paysim) mysql -uroot -psenha123 paysim < script.sql
```

> **Performance note:** `script.sql` intentionally ships without an index on `name_orig`. Using the **"Criar Tabela & Índice"** button in the web UI creates `idx_transactions_name_orig` to avoid full table scans on `findByName`.

---

## Running the Web Benchmark UI

Run the application from the repository root:

```bash
./gradlew run
```

Open in your browser:

```text
http://localhost:8080
```

From the UI you can pick the transaction volume (`1,000` up to `6,362,620`) and run each comparison interactively:

1. **CSV Reading**: `while (BufferedReader)` vs. `Stream` vs. `Parallel Stream`
2. **In-Memory Structures**: `ArrayList` vs. `LinkedList` vs. `HashMap`
3. **JDBC Connection**: Direct (`DriverManager`) vs. Connection Pool
4. **SQL Insertion**: Single-row (`1 by 1`) vs. Batch (`executeBatch` + `rewriteBatchedStatements=true`)
5. **Concurrency**: Sequential Flow vs. `Platform Threads` vs. `Virtual Threads`

### Running via Console or IDE (`Main.java`)

To run the in-memory/CSV benchmarks directly in the terminal with a custom row limit:

```bash
./gradlew -q run -PmainClass=dev.imdanielreis.paysim.benchmark.ConsoleBenchmarkRunner --args="100000"
```

Or open [`Main.java`](src/main/java/dev/imdanielreis/paysim/Main.java) in your IDE, uncomment any `// begin ... // end` block (`FraudAnalyzer`, CSV read, Collections, JDBC Pool, Batch, Virtual Threads, or Web UI), and run it directly (or via `./gradlew -q run -PmainClass=dev.imdanielreis.paysim.Main`).

---

## Comparing runs

Select **1 rodada** for warmup and **5** measured rounds. Each click runs the scenario six times in the same JVM. The UI discards the first round and shows the median of each metric. Total time is computed per round before aggregation. The API executes one round per request.

- **Panel 1.** Choose **Com dados inválidos** and limit 5 to use the small bundled file. Try 3 next. The dashboard checks content and order before ranking results.
- **Panel 2.** Search by the first or last row’s origin or a missing account. Each lookup checks the first matching transaction. Choose between 1 and 200 lookups. The bars include verification. Compare the total with setup as well.
- **Panels 3 and 4.** Both strategies use the same sample of up to 2,000 transactions. Panel 3 reports the cost of opening ten pooled connections separately. Normal inserts in panel 4 share an already open pool. Choose **Chave duplicada na 3ª linha** to repeat the first origin on the third operation. Only the scratch table gets a unique index. Compare the rows left after error 1062.
- **Panel 5.** Batches contain up to 2,500 rows. The fixed executor admits up to ten batches. The virtual thread limit defaults to ten and covers reading through consumption. MySQL uses a shared pool sized to the larger effective limit.

Create `transactions` before running MySQL experiments. Each comparison creates a private table with `CREATE TABLE … LIKE transactions`, verifies the row count and empties the copy after each strategy, then drops it on exit. Grant access to create, insert, select, index and drop tables. A hard shutdown can leave a `paysim_…` table behind.

## Reference results

Java 25, 100,000 valid rows. Medians of five rounds after one warmup. See [measurements.csv](docs/decisions/measurements.csv).

### Panel 2 — Collections (200 verified lookups including setup)

| Target (`nameOrig`) | ArrayList | LinkedList | HashMap (`putIfAbsent`) |
| --- | ---: | ---: | ---: |
| First row | 0.049 ms | 0.237 ms | 6.821 ms |
| Last row | 295.842 ms | 322.881 ms | 4.930 ms |
| Missing account | 198.613 ms | 182.496 ms | 5.477 ms |

### Panel 5 — Concurrency (40 batches of 2,500 rows, simulated 12 ms I/O per batch)

| Selected limit | Effective | Sequential | Platform Threads (10) | Virtual Threads |
| ---: | ---: | ---: | ---: | ---: |
| 10 | 10 | 678.022 ms | 81.075 ms | 63.249 ms |
| 20 | 20 | 607.006 ms | 68.941 ms | 40.399 ms |
| 140 | 40 | 680.943 ms | 78.224 ms | 33.737 ms |

### Panels 1, 3 and 4

| Experiment | Original medians |
| --- | --- |
| CSV, 1,000 rows | while 1.01 ms · sequential 1.01 ms · parallel 329.06 ms |
| CSV, 100,000 rows | while 36.49 ms · sequential 32.45 ms · parallel 174.73 ms |
| 1,000 INSERTs including setup | Direct 2,246.40 ms · pool 632.27 ms |
| 1,000 INSERTs with an open pool | Single 779.12 ms · batch 22.62 ms |

[Original data and protocol](docs/decisions/csv-jdbc.md). Timings are historical observations and will vary across runs.

## Tests

Run `./gradlew test` for the self-contained Java tests covering duplicate origins, partial batches, early failure, invalid CSV rows and lookup counts. The optional MySQL suite checks rollback, independent tables, session reuse and double close.

Use only a disposable MySQL with the `paysim` database and `transactions` table already created. Replace 3306 with its port. For consistency checks, use Node 22 and set `BLOG_DIR` to the blog root. Blog checks are skipped when unset. Run `npm run build` in the blog first to check rendered pages.

```bash
PAYSIM_TEST_PORT=3306 ./gradlew test --rerun-tasks
BLOG_DIR=../../imdanielreis.dev node --test consistency.test.mjs
```

## Project Structure (`dev.imdanielreis.paysim`)

- `Main.java` — Experimental entry point with `// begin ... // end` blocks to run individual routines directly from an IDE.
- `model/` — Immutable records (`Transaction`, `StatisticsReport`, `BenchmarkResult`) and `TransactionType` enum.
- `ingestor/` — `CsvTransactionIngestor` (`while`, `Stream`, `Parallel Stream`, and batched execution with sequential/platform/virtual threads).
- `repository/` — `ArrayListTransactionRepository`, `LinkedListTransactionRepository`, and `MapTransactionRepository`.
- `database/` — `DirectConnectionProvider`, `PooledConnectionProvider`, `BenchmarkTable`, and `TransactionJdbcRepository` (single vs. batch insert).
- `analysis/` — `FraudAnalyzer` for fraud summaries and top suspects.
- `benchmark/` — `BenchmarkService` and `ConsoleBenchmarkRunner`.
- `web/` + `resources/public/index.html` — Embedded `HttpServer` and lightweight interactive UI.

## Lab limitations

- The local Docker defaults include credentials. Configure them externally for deployment.
- The teaching pool rolls back pending work before restoring autocommit. It cannot replace discarded sessions or reset all session state.
- Variants run in a fixed order in a shared JVM. Use the setup described above when comparing results.

## Lab decisions (in Portuguese)

- [When to index by nameOrig](docs/decisions/ADR-001-indexing-by-origin.md)
- [How many batches can wait at once?](docs/decisions/ADR-002-batch-concurrency.md)
- [Measurements by round](docs/decisions/measurements.csv)
- [ADR-003: Reusing JDBC connections](docs/decisions/ADR-003-jdbc-connection-reuse.md)
- [ADR-004: Choosing the commit boundary](docs/decisions/ADR-004-jdbc-batch-transaction.md)
- [ADR-005: Limiting rows or valid transactions](docs/decisions/ADR-005-csv-read-limit.md)
- [Reproducing panels 1, 3 and 4](docs/decisions/csv-jdbc.md)

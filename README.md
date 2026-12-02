[🇺🇸 English](README.md) | [🇧🇷 Português](README-pt.md)

# PaySim — Java Performance & Fraud Lab

> Postgraduate Java (JDK 25+) benchmark lab focused on **high-volume CSV ingestion (6.36M records)**, **in-memory data structures**, **JDBC/MySQL persistence**, and **concurrency with Platform Threads vs. Virtual Threads**, powered by the PaySim dataset.

---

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
5. **Concurrency**: Sequential Flow vs. `Platform Threads` vs. `Virtual Threads` + `Semaphore`

### Running via Console or IDE (`Main.java`)

To run the in-memory/CSV benchmarks directly in the terminal with a custom row limit:

```bash
./gradlew -q run -PmainClass=dev.imdanielreis.paysim.benchmark.ConsoleBenchmarkRunner --args="100000"
```

Or open [`Main.java`](src/main/java/dev/imdanielreis/paysim/Main.java) in your IDE, uncomment any `// begin ... // end` block (`FraudAnalyzer`, CSV read, Collections, JDBC Pool, Batch, Virtual Threads, or Web UI), and run it directly (or via `./gradlew -q run -PmainClass=dev.imdanielreis.paysim.Main`).

---

## Reference Results (100,000 transactions)

Measured locally on JDK 26 (`ConsoleBenchmarkRunner 100000`):

| Category | Approach | Duration | Throughput |
| :--- | :--- | ---: | ---: |
| **CSV Read** | Sequential `Stream` | 56.85 ms | 1,759,033 ops/s |
| **CSV Read** | `while` (`BufferedReader`) | 117.43 ms | 851,598 ops/s |
| **CSV Read** | `Files.lines().parallel()` | 759.61 ms | 131,646 ops/s |
| **Lookup (200x worst-case)** | `HashMap` (build: 17.08 ms) | **0.05 ms** | 3,666,899 ops/s |
| **Lookup (200x worst-case)** | `ArrayList` (build: 0.28 ms) | 291.77 ms | 685 ops/s |
| **Lookup (200x worst-case)** | `LinkedList` (build: 2.30 ms) | 298.33 ms | 670 ops/s |
| **Concurrency (40 batches, 12 ms I/O)** | **Virtual Threads** (`Semaphore=140`) | **34.67 ms** | 2,884,082 ops/s |
| **Concurrency (40 batches, 12 ms I/O)** | Platform Threads (`Pool=10`) | 75.26 ms | 1,328,726 ops/s |
| **Concurrency (40 batches, 12 ms I/O)** | Sequential Flow (1 thread) | 675.87 ms | 147,957 ops/s |

---

## Project Structure (`dev.imdanielreis.paysim`)

- `Main.java` — Experimental entry point with `// begin ... // end` blocks to run individual routines directly from an IDE.
- `model/` — Immutable records (`Transaction`, `StatisticsReport`, `BenchmarkResult`) and `TransactionType` enum.
- `ingestor/` — `CsvTransactionIngestor` (`while`, `Stream`, `Parallel Stream`, and batched execution with sequential/platform/virtual threads).
- `repository/` — `ArrayListTransactionRepository`, `LinkedListTransactionRepository`, and `MapTransactionRepository`.
- `database/` — `DirectConnectionProvider`, `PooledConnectionProvider`, and `TransactionJdbcRepository` (single vs. batch insert).
- `analysis/` — `FraudAnalyzer` for fraud summaries and top suspects.
- `benchmark/` — `BenchmarkService` and `ConsoleBenchmarkRunner`.
- `web/` + `resources/public/index.html` — Embedded `HttpServer` and lightweight interactive UI.

## Deep-Dive Articles

- [🇺🇸 Read the Medium post in English](MEDIUM_POST.md)
- [🇧🇷 Leia o artigo do Medium em Português](MEDIUM_POST-pt.md)

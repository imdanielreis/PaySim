# Decisões do PaySim

Comece pela pergunta do artigo, abra o código e use o painel indicado pra conferir o resultado. Os números são medições locais. Os cinco ADRs estão em discussão.

| Painel | Código | Decisão | Artigo |
| --- | --- | --- | --- |
| 2 | [MapTransactionRepository](../../src/main/java/dev/imdanielreis/paysim/repository/MapTransactionRepository.java) | [ADR-001](ADR-001-indexing-by-origin.md) | [Collections](https://imdanielreis.dev/blog/paysim-arraylist-linkedlist-hashmap/) |
| 5 | [CsvTransactionIngestor](../../src/main/java/dev/imdanielreis/paysim/ingestor/CsvTransactionIngestor.java) | [ADR-002](ADR-002-batch-concurrency.md) | Virtual Threads |
| 3 | [PooledConnectionProvider](../../src/main/java/dev/imdanielreis/paysim/database/PooledConnectionProvider.java) | [ADR-003](ADR-003-jdbc-connection-reuse.md) | Connection Pool |
| 4 | [TransactionJdbcRepository](../../src/main/java/dev/imdanielreis/paysim/database/TransactionJdbcRepository.java) | [ADR-004](ADR-004-jdbc-batch-transaction.md) | Batch JDBC |
| 1 | [CsvTransactionIngestor](../../src/main/java/dev/imdanielreis/paysim/ingestor/CsvTransactionIngestor.java) | [ADR-005](ADR-005-csv-read-limit.md) | Parallel Stream |

- [Painéis 2 e 5](measurements.csv) — buscas e concorrência.
- [Painéis 1, 3 e 4](csv-jdbc-measurements.csv) — [protocolo de leitura e gravação](csv-jdbc.md).

As tabelas preservam a coleta original, anterior aos novos seletores e à revisão do pool. Rode outra vez pra comparar o comportamento na sua máquina. Os testes de consistência recalculam os resultados registrados, sem exigir que outra execução tenha os mesmos tempos.

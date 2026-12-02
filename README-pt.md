[🇺🇸 English](README.md) | [🇧🇷 Português](README-pt.md)

# PaySim — Java Performance & Fraud Lab

> Projeto prático de pós-graduação em Java (JDK 25+) focado em **leitura de grandes volumes (6,36M de registros)**, **estruturas de dados em memória**, **persistência JDBC/MySQL** e **concorrência com Platform Threads vs. Virtual Threads**, usando o dataset PaySim.

---

## Download e Configuração do Dataset

O dataset completo do PaySim não fica versionado no repositório por conta do tamanho (~470 MB / 6.362.620 linhas).

1. Baixe o dataset no Kaggle: **[PaySim1 Synthetic Financial Datasets For Fraud Detection](https://www.kaggle.com/datasets/ealaxi/paysim1)**
2. Extraia o arquivo `PS_20174392719_1491204439457_log.csv` dentro da pasta `data/`:
   ```text
   data/PS_20174392719_1491204439457_log.csv
   ```
3. Sobre o `.gitignore`: apenas `data/PS_20174392719_1491204439457_log.csv` é ignorado. O arquivo `data/paysim_with_bad_data.csv` (usado para testar linhas inválidas) permanece versionado no Git.

---

## Pré-requisitos

- **Java JDK 25+** (suporte a Virtual Threads, Records e `HashMap.newHashMap`).
- **Docker e Docker Compose** (necessário apenas para os testes com MySQL; os benchmarks de CSV, Collections e Concorrência em I/O simulado funcionam sem banco).
- **Gradle** (via wrapper `./gradlew` incluso no projeto).

---

## Subindo o Banco de Dados (Docker)

Na raiz do repositório, suba o container do MySQL 9:

```bash
docker compose up -d
```

Verifique se o container está ativo:

```bash
docker ps
```

Crie a tabela inicial (opcional se você usar o botão **"Criar Tabela & Índice"** diretamente na interface web):

```bash
docker exec -i $(docker compose ps -q db.paysim) mysql -uroot -psenha123 paysim < script.sql
```

> **Dica de performance:** O `script.sql` original não possui índice na coluna `name_orig`. Na interface web, o botão **Criar Tabela & Índice** cria `idx_transactions_name_orig` para evitar *full table scan* em `findByName`.

---

## Executando o Painel Web de Benchmarks

Na raiz do projeto, execute:

```bash
./gradlew run
```

Abra no navegador:

```text
http://localhost:8080
```

Na interface você pode escolher o volume de linhas (`1.000` até `6.362.620`) e rodar cada comparativo individualmente:

1. **Leitura de CSV**: `while (BufferedReader)` vs `Stream` vs `Parallel Stream`
2. **Estruturas em Memória**: `ArrayList` vs `LinkedList` vs `HashMap`
3. **Conexão JDBC**: Conexão Direta (`DriverManager`) vs Pool de Conexões
4. **Inserção SQL**: Inserção Unitária (1 a 1) vs Batch (`executeBatch` + `rewriteBatchedStatements=true`)
5. **Concorrência**: Fluxo Sequencial vs `Platform Threads` vs `Virtual Threads` + `Semaphore`

### Executando via Console ou IDE (`Main.java`)

Para rodar os benchmarks de memória/CSV direto no terminal passando o limite de linhas:

```bash
./gradlew -q run -PmainClass=dev.imdanielreis.paysim.benchmark.ConsoleBenchmarkRunner --args="100000"
```

Ou abra [`Main.java`](src/main/java/dev/imdanielreis/paysim/Main.java) na sua IDE, descomente o bloco `// begin ... // end` desejado (`FraudAnalyzer`, leitura CSV, Collections, Pool JDBC, Batch, Virtual Threads ou Painel Web) e execute diretamente (ou via `./gradlew -q run -PmainClass=dev.imdanielreis.paysim.Main`).

---

## Resultados de Referência (100.000 transações)

Medições executadas localmente em JDK 26 (`ConsoleBenchmarkRunner 100000`):

| Categoria | Abordagem | Tempo | Throughput |
| :--- | :--- | ---: | ---: |
| **Leitura CSV** | `Stream` sequencial | 56,85 ms | 1.759.033 ops/s |
| **Leitura CSV** | `while` (`BufferedReader`) | 117,43 ms | 851.598 ops/s |
| **Leitura CSV** | `Files.lines().parallel()` | 759,61 ms | 131.646 ops/s |
| **Busca (200x pior caso)** | `HashMap` (montagem: 17,08 ms) | **0,05 ms** | 3.666.899 ops/s |
| **Busca (200x pior caso)** | `ArrayList` (montagem: 0,28 ms) | 291,77 ms | 685 ops/s |
| **Busca (200x pior caso)** | `LinkedList` (montagem: 2,30 ms) | 298,33 ms | 670 ops/s |
| **Concorrência (40 lotes, I/O 12 ms)** | **Virtual Threads** (`Semaphore=140`) | **34,67 ms** | 2.884.082 ops/s |
| **Concorrência (40 lotes, I/O 12 ms)** | Platform Threads (`Pool=10`) | 75,26 ms | 1.328.726 ops/s |
| **Concorrência (40 lotes, I/O 12 ms)** | Fluxo Sequencial (1 thread) | 675,87 ms | 147.957 ops/s |

---

## Estrutura do Projeto (`dev.imdanielreis.paysim`)

- `Main.java` — Ponto de entrada experimental com blocos `// begin ... // end` para rodar cada rotina isoladamente na IDE.
- `model/` — Records imutáveis (`Transaction`, `StatisticsReport`, `BenchmarkResult`) e enum `TransactionType`.
- `ingestor/` — `CsvTransactionIngestor` (`while`, `Stream`, `Parallel Stream` e execução em lotes com fluxo sequencial, platform threads e virtual threads).
- `repository/` — `ArrayListTransactionRepository`, `LinkedListTransactionRepository` e `MapTransactionRepository`.
- `database/` — `DirectConnectionProvider`, `PooledConnectionProvider` e `TransactionJdbcRepository` (insert unitário vs. batch).
- `analysis/` — `FraudAnalyzer` para consolidação de fraudes e principais suspeitos.
- `benchmark/` — `BenchmarkService` e `ConsoleBenchmarkRunner`.
- `web/` + `resources/public/index.html` — `HttpServer` embutido com painel web interativo.

## Artigos no Medium

- [🇺🇸 Read the Medium post in English](MEDIUM_POST.md)
- [🇧🇷 Leia o artigo do Medium em Português](MEDIUM_POST-pt.md)

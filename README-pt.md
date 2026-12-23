[🇺🇸 English](README.md) | [🇧🇷 Português](README-pt.md)

# PaySim — Java Performance & Fraud Lab

> Projeto prático de pós-graduação em Java (JDK 25+) focado em **leitura de grandes volumes (6,36M de registros)**, **estruturas de dados em memória**, **persistência JDBC/MySQL** e **concorrência com Platform Threads vs. Virtual Threads**, usando o dataset PaySim.

---

## Por onde começar

| Painel | Código | Decisão | Artigo |
| --- | --- | --- | --- |
| 2 | [MapTransactionRepository](src/main/java/dev/imdanielreis/paysim/repository/MapTransactionRepository.java) | [ADR-001](docs/decisions/ADR-001-indexing-by-origin.md) | [Collections](https://imdanielreis.dev/blog/paysim-arraylist-linkedlist-hashmap/) |
| 5 | [CsvTransactionIngestor](src/main/java/dev/imdanielreis/paysim/ingestor/CsvTransactionIngestor.java) | [ADR-002](docs/decisions/ADR-002-batch-concurrency.md) | Virtual Threads |
| 3 | [PooledConnectionProvider](src/main/java/dev/imdanielreis/paysim/database/PooledConnectionProvider.java) | [ADR-003](docs/decisions/ADR-003-jdbc-connection-reuse.md) | Connection Pool |
| 4 | [TransactionJdbcRepository](src/main/java/dev/imdanielreis/paysim/database/TransactionJdbcRepository.java) | [ADR-004](docs/decisions/ADR-004-jdbc-batch-transaction.md) | Batch JDBC |
| 1 | [CsvTransactionIngestor](src/main/java/dev/imdanielreis/paysim/ingestor/CsvTransactionIngestor.java) | [ADR-005](docs/decisions/ADR-005-csv-read-limit.md) | Parallel Stream |

[Índice dos ADRs](docs/decisions/README.md)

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
5. **Concorrência**: Fluxo Sequencial vs `Platform Threads` vs `Virtual Threads`

### Executando via Console ou IDE (`Main.java`)

Para rodar os benchmarks de memória/CSV direto no terminal passando o limite de linhas:

```bash
./gradlew -q run -PmainClass=dev.imdanielreis.paysim.benchmark.ConsoleBenchmarkRunner --args="100000"
```

Ou abra [`Main.java`](src/main/java/dev/imdanielreis/paysim/Main.java) na sua IDE, descomente o bloco `// begin ... // end` desejado (`FraudAnalyzer`, leitura CSV, Collections, Pool JDBC, Batch, Virtual Threads ou Painel Web) e execute diretamente (ou via `./gradlew -q run -PmainClass=dev.imdanielreis.paysim.Main`).

---

## Como comparar as rodadas

No topo, escolha **1 rodada** de aquecimento e **5** rodadas medidas. Cada clique executa o cenário seis vezes, na mesma JVM. O painel descarta a primeira rodada e mostra a mediana de cada métrica. O tempo total é calculado em cada rodada antes de tirar a mediana. Os botões ficam bloqueados durante a coleta. A API executa uma rodada por requisição.

- **Painel 1.** Escolha **Com dados inválidos** e limite 5. O arquivo pequeno já vem no Git. Compare as últimas contas e depois tente 3. Se as listas divergirem em conteúdo ou ordem, o painel não escolhe vencedor.
- **Painel 2.** Alterne entre a origem da primeira linha, a da última e uma conta ausente. A busca sempre devolve a primeira ocorrência. As barras medem 200 consultas com conferência do resultado. Compare também o total com montagem.
- **Painéis 3 e 4.** Cada estratégia usa o mesmo recorte de até 2.000 transações. O painel 3 mostra separadamente a abertura das dez conexões do pool. Na inserção normal, o painel 4 usa o mesmo pool já aberto para as duas estratégias. Escolha **Chave duplicada na 3ª linha** pra comparar o que ficou após o erro 1062. Esse caso usa três operações e um índice único só na cópia.
- **Painel 5.** Cada lote contém até 2.500 linhas. O pool fixo admite até dez lotes. O limite das Virtual Threads começa em dez e vale desde a leitura até o fim do consumo. Em MySQL o pool compartilhado atende o maior dos dois limites efetivos.

No MySQL, crie primeiro a tabela `transactions`. Cada comparação cria uma tabela exclusiva com `CREATE TABLE … LIKE transactions`, confere a contagem após cada estratégia, esvazia a cópia e a remove ao sair. O usuário precisa de permissão para criar, inserir, consultar, indexar e remover tabelas. Um encerramento forçado pode deixar uma cópia `paysim_…`.

## Resultados de referência

Java 25, 100.000 linhas válidas, 1 rodada de aquecimento descartada e mediana das rodadas 1 a 5 (veja os dados brutos em [measurements.csv](docs/decisions/measurements.csv)):

### Painel 2 — Estruturas em memória (200 buscas com conferência, total com montagem)

| Alvo (`nameOrig`) | ArrayList | LinkedList | HashMap (`putIfAbsent`) |
| --- | ---: | ---: | ---: |
| Primeira linha | 0,049 ms | 0,237 ms | 6,821 ms |
| Última linha | 295,842 ms | 322,881 ms | 4,930 ms |
| Conta ausente | 198,613 ms | 182,496 ms | 5,477 ms |

### Painel 5 — Concorrência (40 lotes de 2.500 linhas, I/O simulado de 12 ms/lote)

| Limite escolhido | Efetivo | Sequencial | Platform Threads (10) | Virtual Threads |
| ---: | ---: | ---: | ---: | ---: |
| 10 | 10 | 678,022 ms | 81,075 ms | 63,249 ms |
| 20 | 20 | 607,006 ms | 68,941 ms | 40,399 ms |
| 140 | 40 | 680,943 ms | 78,224 ms | 33,737 ms |

### Painéis 1, 3 e 4

| Experimento | Medianas da coleta original |
| --- | --- |
| CSV, 1.000 linhas | while 1,01 ms · sequencial 1,01 ms · paralelo 329,06 ms |
| CSV, 100.000 linhas | while 36,49 ms · sequencial 32,45 ms · paralelo 174,73 ms |
| 1.000 INSERTs, incluindo abertura | Direta 2.246,40 ms · pool 632,27 ms |
| 1.000 INSERTs com pool já aberto | Unitária 779,12 ms · batch 22,62 ms |

[Dados e protocolo](docs/decisions/csv-jdbc.md). Os tempos são referências históricas. Compare a decisão, não o último decimal.

## Testes unitários

Os testes locais usam um arquivo temporário e o CSV pequeno do projeto. Rode sem MySQL e sem o arquivo de 470 MB.

```bash
./gradlew test
```

O [`BenchmarkTest`](src/test/java/dev/imdanielreis/paysim/BenchmarkTest.java) valida:

- **Duplicatas em `findByName`:** se a conta da última linha já apareceu antes, a busca devolve a primeira ocorrência (`posição 1 de 3`) e chaves inexistentes retornam `Chave ausente`.
- **Fração de lote e teto efetivo:** garante que o último lote parcial entra na contagem e que escolher `140` em um volume pequeno não ultrapassa o número real de lotes.
- **Parada em falha:** com limite `1`, uma exceção no lote interrompe a coleta antes de submeter o próximo.

O `PlaygroundTest` cobre o limite antes e depois da validação e as consultas configuráveis. O `MysqlTest` é opcional. Use só um MySQL descartável com o banco `paysim` e a tabela `transactions` já criada. Troque 3306 pela porta desse banco. Para a consistência documental, use Node 22 e aponte `BLOG_DIR` pra raiz do blog. Sem essa variável, a parte do blog fica marcada como ignorada. Pra verificar as páginas renderizadas, rode `npm run build` no blog antes.

```bash
PAYSIM_TEST_PORT=3306 ./gradlew test --rerun-tasks
BLOG_DIR=../../imdanielreis.dev node --test consistency.test.mjs
```

## Estrutura do Projeto (`dev.imdanielreis.paysim`)

- `Main.java` — Ponto de entrada experimental com blocos `// begin ... // end` para rodar cada rotina isoladamente na IDE.
- `model/` — Records imutáveis (`Transaction`, `StatisticsReport`, `BenchmarkResult`) e enum `TransactionType`.
- `ingestor/` — `CsvTransactionIngestor` (`while`, `Stream`, `Parallel Stream` e execução em lotes com `ExecutorCompletionService` para *backpressure* de ponta a ponta).
- `repository/` — `ArrayListTransactionRepository`, `LinkedListTransactionRepository` e `MapTransactionRepository` (`HashMap.newHashMap` + `putIfAbsent`).
- `database/` — `DirectConnectionProvider`, `PooledConnectionProvider`, `BenchmarkTable` (tabelas exclusivas `paysim_<uuid>`) e `TransactionJdbcRepository` (insert unitário vs. batch).
- `analysis/` — `FraudAnalyzer` para consolidação de fraudes e principais suspeitos.
- `benchmark/` — `BenchmarkService` e `ConsoleBenchmarkRunner`.
- `web/` + `resources/public/index.html` — `HttpServer` embutido com painel web interativo.

## Limitações conhecidas (uso em laboratório)

- `TransactionJdbcRepository` define URL, usuário e senha padrão *hardcoded* para o ambiente Docker local — não use em produção sem externalizar credenciais via variáveis de ambiente.
- `PooledConnectionProvider` faz rollback antes de restaurar o `autoCommit`. O pool didático não repõe uma sessão descartada nem limpa todo o estado da sessão.
- `BenchmarkService.runCollectionsBenchmark` executa as estruturas em ordem fixa (`ArrayList` → `LinkedList` → `HashMap`); para estudos mais rigorosos de JVM, vale alternar a ordem entre rodadas.

## Decisões do laboratório

- [ADR-001: Quando indexar por `nameOrig`?](docs/decisions/ADR-001-indexing-by-origin.md)
- [ADR-002: Quantos lotes podem esperar ao mesmo tempo?](docs/decisions/ADR-002-batch-concurrency.md)
- [Medições por rodada (`measurements.csv`)](docs/decisions/measurements.csv)
- [ADR-003: Como reutilizar conexões JDBC?](docs/decisions/ADR-003-jdbc-connection-reuse.md)
- [ADR-004: Quando confirmar um lote?](docs/decisions/ADR-004-jdbc-batch-transaction.md)
- [ADR-005: O limite conta linhas ou transações válidas?](docs/decisions/ADR-005-csv-read-limit.md)
- [Como reproduzir os painéis 1, 3 e 4](docs/decisions/csv-jdbc.md)

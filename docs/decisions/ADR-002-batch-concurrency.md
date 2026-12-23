# ADR-002: Limitar lotes em andamento na leitura do CSV

- **Status:** Proposto
- **Data:** 2026-12-20
- **Laboratório:** [PaySim, painel 5](../../README-pt.md)
- **Decisão relacionada:** [ADR-003](./ADR-003-jdbc-connection-reuse.md)

## Contexto

A versão inicial adquiria o semáforo dentro da tarefa, depois do parsing. Dez permissões protegiam o consumidor, mas o leitor podia continuar copiando linhas, submetendo tarefas e guardando um `Future` por lote até terminar o arquivo. No executor fixo também havia uma fila de tarefas sem limite explícito.

Pra comparar os dois executores precisamos combinar onde começa e onde termina um lote em andamento.

## Decisão

O [ingestor](../../src/main/java/dev/imdanielreis/paysim/ingestor/CsvTransactionIngestor.java) usa um `ExecutorCompletionService` por execução concorrente. Ao atingir o limite, o leitor espera pela próxima tarefa concluída antes de montar outro lote. Pode ser a quinta que terminou primeiro. O leitor não precisa esperar a primeira só porque foi enviada antes.

A janela cobre leitura, conversão e consumo. Cada executor usa o mesmo método de submissão. O fixo admite até dez lotes. O virtual começa com dez e permite variar de um a 140. O [serviço](../../src/main/java/dev/imdanielreis/paysim/benchmark/BenchmarkService.java) limita os dois pelo número de lotes possíveis no volume selecionado. O modo sequencial lê e consome um lote por vez.

### O que precisa continuar valendo

- Com limite dez, o leitor só começa o lote 11 depois de recolher uma conclusão. O limite vale por execução e mede lotes, não bytes.
- A última fração de lote também entra na contagem. As três estratégias precisam devolver o mesmo número de transações válidas.
- Uma tarefa que falha interrompe a coleta quando o leitor obtém o resultado. As tarefas já submetidas podem terminar. Não há rollback global dos commits.
- No MySQL, o [pool](../../src/main/java/dev/imdanielreis/paysim/database/PooledConnectionProvider.java) abre tantas conexões quanto o maior dos limites efetivos antes da comparação. A [tabela de trabalho](../../src/main/java/dev/imdanielreis/paysim/database/BenchmarkTable.java) usa conexões administrativas adicionais. Cada estratégia começa com a cópia vazia e tem a contagem conferida fora do cronômetro.

## O que medimos

Java 25, arm64, 100.000 linhas válidas, lotes de 2.500, I/O simulado de 12 ms por lote. Medianas das [rodadas 1 a 5](./measurements.csv) após um aquecimento por seleção.

| Limite virtual escolhido | Efetivo | Sequencial | Pool fixo de 10 | Virtual Threads |
| ---: | ---: | ---: | ---: | ---: |
| 10 | 10 | 678,022 ms | 81,075 ms | 63,249 ms |
| 20 | 20 | 607,006 ms | 68,941 ms | 40,399 ms |
| 140 | 40 | 680,943 ms | 78,224 ms | 33,737 ms |

O tempo inclui leitura, conversão, espera e encerramento do executor. Variar o limite também muda a quantidade de trabalho que pode se sobrepor. Para comparar executores, comece pela primeira linha. A variação do sequencial entre rodadas mostra que o ambiente também influencia o tempo.

## Limites e revisão da decisão

A simulação não mede commits, memória nem saturação do banco. A ordem das estratégias é fixa. No modo real a reserva de conexões muda entre seleções e cada rodada executa três cargas. Antes de escolher um limite em produção, medir memória, tempo por lote, espera por conexão e vazão com todas as instâncias ativas. O limite local não controla a soma das instâncias.

## Como conferir

Com o [CSV configurado](../../README-pt.md), rode `./gradlew run`. No [painel 5](http://localhost:8080), selecione 100.000 linhas, I/O simulado, uma rodada de aquecimento e cinco medidas. Execute com 10, 20 e 140. Em seguida, troque pra 10.000 linhas. O limite efetivo cai pra quatro.

A coleta chamou `/api/run` seis vezes por configuração, na mesma JVM. Primeiro executamos os três alvos do [ADR-001](./ADR-001-indexing-by-origin.md), depois os três limites acima. A API devolve uma rodada por requisição.

```bash
curl 'http://localhost:8080/api/run?type=concurrency&limit=100000&useDb=false&concurrency=10'
```

# ADR-003: Reutilização de conexões JDBC na ingestão

- **Status:** Proposto
- **Data:** 2026-12-22
- **Laboratório:** [PaySim, painel 3](../../README-pt.md)
- **Decisão relacionada:** [ADR-004](./ADR-004-jdbc-batch-transaction.md)

## Contexto

Pra gravar mil transações uma por vez, precisamos de mil conexões novas? O [repositório](../../src/main/java/dev/imdanielreis/paysim/database/TransactionJdbcRepository.java) pede uma conexão a cada `saveSingle` e chama `close()` ao sair do bloco. Quem decide o que acontece com a sessão física é o provedor.

## Decisão

Reutilizar conexões para gravações recorrentes. Manter o [provedor direto](../../src/main/java/dev/imdanielreis/paysim/database/DirectConnectionProvider.java) como referência de custo e o [pool didático](../../src/main/java/dev/imdanielreis/paysim/database/PooledConnectionProvider.java) como demonstração de empréstimo e devolução. Em uma aplicação de longa duração, compartilhar um pool mantido pela aplicação e usar uma implementação que valide e descarte conexões defeituosas.

### O que precisa continuar valendo

- Devolver cada conexão uma vez, inclusive quando a operação falhar. Uma transação pendente precisa ser resolvida antes de devolver a sessão.
- Limitar a espera por conexão e considerar todas as instâncias no orçamento do banco. O `poll` de dez segundos do exemplo limita a espera na fila, não o tempo do SQL.
- Comparar o mesmo recorte, com o mesmo índice e o mesmo número de commits. A cópia começa vazia em cada estratégia.

## O que medimos

| 1.000 INSERTs sequenciais | Abertura prévia | Execução | Total |
| --- | ---: | ---: | ---: |
| Direta | Nenhuma | 2.246,40 ms | 2.246,40 ms |
| Pool de 10 | 11,91 ms | 616,32 ms | 632,27 ms |

A abertura direta acontece dentro da execução. Para o total, somamos preparação e execução **por rodada** antes de calcular a mediana. A construção do repositório, a conferência da contagem, a limpeza da tabela e o encerramento do pool ficam fora desses tempos.

O [serviço](../../src/main/java/dev/imdanielreis/paysim/benchmark/BenchmarkService.java) executa um INSERT de cada vez. Dez conexões são o tamanho escolhido pelo laboratório. Só uma é emprestada por vez nesse laço.

## Limites e revisão da decisão

O pool também pode reaproveitar estado do driver. Não isolamos o custo de autenticação. O proxy recusa o uso após a devolução e ignora o segundo `close()`. Se `autoCommit` estiver desligado, executa `rollback()` antes de restaurá-lo. Descarta a conexão quando a limpeza falha. O pool didático não repõe automaticamente essa conexão nem restaura todo o estado da sessão. Antes de dimensionar um pool real, medir espera por empréstimo, duração de uso, conexões ativas, erros e saturação do servidor sob concorrência representativa.

## Como conferir

Use o [protocolo de coleta](./csv-jdbc.md), painel **3. Conexão JDBC**. Compare o total com preparação e a execução isolada nas [rodadas](./csv-jdbc-measurements.csv) de `db-connection`.

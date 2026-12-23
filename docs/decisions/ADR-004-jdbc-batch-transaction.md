# ADR-004: Fronteira de commit na importação em lote

- **Status:** Proposto
- **Data:** 2026-12-22
- **Laboratório:** [PaySim, painel 4](../../README-pt.md)
- **Decisão relacionada:** [ADR-003](./ADR-003-jdbc-connection-reuse.md)

## Contexto

Se a terceira linha falhar, a primeira e a segunda devem continuar gravadas? A resposta define até onde podemos agrupar os commits. A economia de tempo é só uma parte da decisão.

## Decisão

Na importação de um grupo que pode ser desfeito junto, usar `saveBatch` com uma transação explícita por lote. Reservar `saveSingle` em autocommit para operações que precisam de confirmação independente. Se a regra exigir atomicidade do arquivo inteiro, vários commits por lote deixam de atender ao requisito.

### O que precisa continuar valendo

- Usar a mesma conexão até o fim da transação. Confirmar depois de `executeBatch`. Em caso de `SQLException`, tentar o rollback e propagar a falha.
- Distinguir uma falha de execução com rollback confirmado de uma perda de resposta durante o commit. Antes de repetir uma carga de resultado desconhecido, reconciliar por uma identidade estável da operação.
- `nameOrig` identifica uma conta. Duas operações legítimas podem sair dela. Não usar essa coluna sozinha para deduplicar pagamentos.

## O que medimos

O [painel 4](../../src/main/java/dev/imdanielreis/paysim/benchmark/BenchmarkService.java) compartilha um pool de dez conexões já abertas. Cada variante começa com a cópia vazia e usa o mesmo recorte de até 2.000 transações.

| 1.000 transações | Mediana de execução | Linhas ao final de cada rodada |
| --- | ---: | ---: |
| Unitária | 779,12 ms | 1.000 |
| Batch | 22,62 ms | 1.000 |

O [repositório](../../src/main/java/dev/imdanielreis/paysim/database/TransactionJdbcRepository.java) muda o número de empréstimos, o preparo do comando, a forma de envio e a quantidade de commits. `rewriteBatchedStatements=true` está habilitado. Uma chamada Java a `executeBatch` não garante um único pacote de rede.

### O que acontece se a terceira linha falhar?

Em outra instância descartável, criamos uma tabela InnoDB pelo `script.sql` com um índice **único** em `name_orig` só para induzir a falha. Usamos as duas primeiras transações do CSV original e repetimos a primeira na terceira posição. A consulta foi feita após o erro, antes de limpar a tabela entre os casos.

| Caminho | Erro MySQL | Linhas que ficaram |
| --- | ---: | ---: |
| Três chamadas a `saveSingle` | 1062 | 2 |
| Uma chamada a `saveBatch` | 1062 | 0 |

A observação vale para essa falha e essa configuração. Não sabemos quantos comandos o driver enviou antes da rejeição. No painel 4, **Inserção normal** aceita origens repetidas. Pra reproduzir a falha, escolha **Chave duplicada na 3ª linha**. O painel usa três operações, um pool de uma conexão e um índice único só na cópia, independente do volume selecionado. Depois do erro 1062, confere a contagem antes de limpar cada cenário. O resultado é avaliado pela persistência, sem ranking de tempo.

## Limites e revisão da decisão

A contagem detecta diferenças de volume. Ela não prova identidade, ordem ou ausência de duplicatas compensadas por omissões. O teste também não escolhe o tamanho ideal do lote. Reavaliar quando o custo do rollback, o tempo de retenção da conexão, a pressão de memória ou a espera por locks ultrapassarem o orçamento da importação.

## Como conferir

Use o [protocolo](./csv-jdbc.md) e filtre as [medições](./csv-jdbc-measurements.csv) por `db-insert`. Na inserção normal, o painel 4 usa um batch com todo o recorte. O painel 5 divide a carga em grupos de até 2.500 linhas, cada um com sua própria transação.

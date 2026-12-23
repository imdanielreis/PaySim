# ADR-001: Índice em memória para buscas pela conta de origem

- **Status:** Proposto
- **Data:** 2026-12-20
- **Laboratório:** [PaySim, painel 2](../../README-pt.md)
- **Escopo:** `findByName` sobre um recorte do CSV já carregado em memória.
- **Artigo:** [Collections](https://imdanielreis.dev/blog/paysim-arraylist-linkedlist-hashmap/)
- **Decisão relacionada:** [ADR-005](./ADR-005-csv-read-limit.md)

## Contexto

A Alice fez dois pagamentos. Se eu procurar pelo identificador da conta dela, qual pagamento deve voltar? Antes de comparar o tempo das três estruturas, precisamos combinar o que significa acertar a busca.

As duas listas percorrem o arquivo na ordem em que os registros foram carregados e param no primeiro acerto. O [mapa](../../src/main/java/dev/imdanielreis/paysim/repository/MapTransactionRepository.java) usa `putIfAbsent`. Trocar por `put` faria o segundo pagamento tomar o lugar do primeiro.

## Decisão

Manter a lista como fonte dos registros. Para consultas repetidas pela primeira ocorrência de `nameOrig`, construir o índice uma vez por recorte e reutilizá-lo se o custo das buscas evitadas pagar a montagem e houver memória disponível. Para uma consulta avulsa, percorrer a lista já carregada.

O painel continua medindo as três alternativas. A escolha acima orienta quem vai consumir esses dados. O laboratório não troca de estrutura automaticamente.

### O que precisa continuar valendo

- Com duas operações da mesma conta, devolver a primeira na ordem de entrada, mesmo que a segunda tenha valor maior.
- Se a conta não aparecer, devolver `Optional.empty()`.
- Contar transações pela base original. No mapa, `size()` conta origens distintas. Uma análise de todas as saídas da Alice precisa das duas operações.

## O que medimos

O [BenchmarkService](../../src/main/java/dev/imdanielreis/paysim/benchmark/BenchmarkService.java) lê 100.000 registros válidos. Antes de cronometrar, percorre a base pra determinar a resposta esperada. Cada uma das 200 consultas é conferida contra essa resposta. Uma divergência interrompe a rodada. O tempo de execução inclui a conferência.

| Origem da última linha | Montagem | 200 buscas | Total com montagem |
| --- | ---: | ---: | ---: |
| ArrayList | 0,029 ms | 295,818 ms | 295,842 ms |
| LinkedList | 0,162 ms | 322,721 ms | 322,881 ms |
| HashMap | 4,915 ms | 0,017 ms | 4,930 ms |

No CSV original, `C1868032458` apareceu pela primeira vez na posição 100.000. Com a **primeira** origem, o total caiu pra 0,049 ms no ArrayList e ficou em 6,821 ms no HashMap. Pra uma conta **ausente**, os totais foram 198,613 ms e 5,477 ms. Comparar textos com conteúdos e tamanhos diferentes também tem custo.

Java 25, arm64, mesma JVM. Para cada alvo, descartamos a rodada 0 e calculamos a mediana das rodadas 1 a 5 por coluna. O total é a mediana de `setup_ms + duration_ms` de cada rodada. As [medições](./measurements.csv) incluem o aquecimento.

### Quando a conta muda?

Pro último alvo, a montagem adicional foi de 4,886 ms. A economia média estimada por consulta foi de (295,818 − 0,017) ÷ 200 ≈ 1,479 ms. A divisão dá 3,30 consultas. Vale testar perto da quarta busca. Com a primeira origem nem as 200 consultas pagaram a montagem.

## Limites e revisão da decisão

O painel repete uma chave por vez, em ordem fixa de estruturas. Não medimos heap nem uma distribuição real de acessos. Reavaliar com duplicatas, frequência de reconstrução, distribuição de acertos e memória disponível. Se precisarmos de todas as operações, rever o contrato e avaliar um índice com várias transações por origem.

## Como conferir

Com o [CSV instalado](../../README-pt.md), rode `./gradlew run` e abra o [painel](http://localhost:8080). Selecione 100.000 linhas, uma rodada de aquecimento e cinco medidas. No painel 2, escolha 200 buscas pra reproduzir a tabela. Depois varie entre 3, 4 e 5 e confira o total com montagem. Execute na ordem primeira origem, última origem e conta ausente. Confira a montagem e a posição nos detalhes. Para conferir a posição da chave sem depender do tempo, rode na raiz do PaySim com o CSV original, que usa vírgulas simples nesses campos.

```bash
awk -F, 'NR == 1 {next} NR > 100001 {exit}
  {key=$4; if (!(key in first)) first[key]=NR-1; count[key]++}
  END {print key, first[key], count[key]}' data/PS_20174392719_1491204439457_log.csv
```

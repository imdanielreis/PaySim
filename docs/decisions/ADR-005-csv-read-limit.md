# ADR-005: Semântica do limite na leitura do CSV

- **Status:** Proposto
- **Data:** 2026-12-22
- **Laboratório:** [PaySim, painel 1](../../README-pt.md)
- **Decisão relacionada:** [ADR-001](./ADR-001-indexing-by-origin.md)

## Contexto

“Traga cinco transações” pode significar devolver as cinco primeiras válidas ou examinar as cinco primeiras linhas e aproveitar o que passar pela validação. Em arquivo limpo, os dois pedidos parecem iguais.

## Decisão

Para consultas que pedem até N transações válidas na ordem do CSV, adotar o Stream sequencial como referência e manter o `while` como alternativa. A leitura termina no enésimo acerto ou no fim do arquivo. Para processar um intervalo fixo de linhas, definir a fronteira antes da validação e contabilizar as rejeições separadamente.

O [ingestor atual](../../src/main/java/dev/imdanielreis/paysim/ingestor/CsvTransactionIngestor.java) mantém as duas semânticas. A variante paralela do painel 1 limita as linhas antes do parsing. Não a substituir diretamente pelas demais quando houver rejeições. Esta proposta orienta a escolha do método e não altera a API existente.

## O que medimos

| Limite no CSV original | while | Stream sequencial | Parallel Stream |
| ---: | ---: | ---: | ---: |
| 1.000 | 1,01 ms | 1,01 ms | 329,06 ms |
| 100.000 | 36,49 ms | 32,45 ms | 174,73 ms |

Fora do trecho cronometrado, comparamos as listas com `List.equals`. As três devolveram os mesmos registros na mesma ordem nos dois recortes. No [CSV com dados inválidos](../../data/paysim_with_bad_data.csv), limite cinco, o `while` e o sequencial terminaram em `C1000005` com cinco registros. O paralelo terminou em `C1000003` com três.

### O que precisa continuar valendo

- Ignorar o cabeçalho e preservar a ordem das transações aceitas.
- Comparar conteúdo e ordem antes de comparar tempos. Duas listas de mesmo tamanho podem divergir.
- Não confundir linha rejeitada pelo parser com transação marcada como fraude. Uma transação fraudulenta pode ser um registro válido.

## Limites e revisão da decisão

Mudam a fonte de leitura, a posição do limite, a construção da lista e a estratégia de execução. Os tempos não identificam qual fator explica a diferença. Para reavaliar, manter fonte, ordem dos operadores e resultado iguais, variar só o modo de execução e repetir com arquivos e custo de conversão representativos. O painel não mede pico de memória nem quantidade de bytes lidos.

## Como conferir

Veja o [protocolo](./csv-jdbc.md) e as [medições](./csv-jdbc-measurements.csv) de `csv-read`. Para reproduzir o caso de cinco linhas na raiz do projeto, com JDK 25, rode o trecho abaixo. No painel 1, selecione **Com dados inválidos** e alterne entre 3, 5 e 10. A comparação das listas acontece após a medição. Se o conteúdo ou a ordem divergir, o painel não classifica os tempos.

```bash
./gradlew classes
jshell --class-path build/classes/java/main <<'JAVA'
import dev.imdanielreis.paysim.ingestor.CsvTransactionIngestor;
import java.nio.file.Path;
var reader = new CsvTransactionIngestor();
var file = Path.of("data/paysim_with_bad_data.csv");
var a = reader.readWithWhile(file, 5);
var b = reader.readWithStream(file, 5);
var c = reader.readWithParallelStream(file, 5);
System.out.println(a.size() + " / " + b.size() + " / " + c.size());
System.out.println(a.equals(b) + " / " + a.equals(c));
/exit
JAVA
```

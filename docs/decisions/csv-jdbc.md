# Como reproduzir as medições de leitura e gravação

O [arquivo de medições](./csv-jdbc-measurements.csv) guarda as 60 observações dos painéis 1, 3 e 4. Foram coletadas no mesmo processo Java 25, arm64, dez processadores disponíveis para a JVM, Connector/J 9.4.0 e MySQL 9.7.4 em Docker local. O arquivo original do PaySim estava em disco. A tabela foi criada com [script.sql](../../script.sql) e índice comum em `name_orig`.

1. Siga o [README](../../README-pt.md) para baixar o CSV, subir o MySQL de laboratório e executar `./gradlew run`. No [playground](http://localhost:8080), use **Criar Tabela & Índice**.
2. Selecione uma rodada de aquecimento e cinco medidas. Mantenha o arquivo original e a inserção normal. Execute os quatro recortes da tabela na ordem indicada, sem reiniciar a aplicação.
3. Compare as medianas. Se estiver usando a API, cada chamada executa uma rodada. A coleta original chamou os mesmos métodos de [BenchmarkService](../../src/main/java/dev/imdanielreis/paysim/benchmark/BenchmarkService.java) diretamente.

| Painel | `experiment` | `limit` | Ordem das variantes |
| --- | --- | ---: | --- |
| 1 | csv-read | 1.000 | while, sequencial, paralelo |
| 1 | csv-read | 100.000 | while, sequencial, paralelo |
| 3 | db-connection | 1.000 | direta, pool |
| 4 | db-insert | 1.000 | unitária, batch |

`items` é o número de registros processados pela variante. `duration_ms` mede a execução. `setup_ms` registra a abertura prévia do pool no painel 3. Zero indica que não há preparação cronometrada à parte. No painel 4 a abertura do pool comum fica fora da medição.

Exclua `round=0` de cada combinação e agrupe por experimento, limite e variante. Ordene os cinco resultados e pegue o terceiro. Para o total do painel 3, ordene a soma das duas durações de cada rodada. O cronômetro dos painéis JDBC exclui leitura do arquivo, criação da tabela, conferência da contagem e limpeza.

As estratégias rodam em ordem fixa, compartilham a JVM e podem aproveitar caches aquecidos por etapas anteriores. Não controlamos coleta de lixo, cache do sistema de arquivos ou concorrência da máquina. Os valores descrevem esta coleta. Os testes de entrada inválida e de chave duplicada foram feitos separadamente. Agora os painéis 1 e 4 também reproduzem esses casos. Consulte os [ADRs](README.md).

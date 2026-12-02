package dev.imdanielreis.paysim.repository;

import dev.imdanielreis.paysim.model.Transaction;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Busca em O(1) amortizado usando HashMap.
 * Diferente do código original, trata chaves duplicadas mantendo o primeiro registro.
 */
public class MapTransactionRepository implements TransactionSearchRepository {

    private final Map<String, Transaction> byOriginName;

    public MapTransactionRepository(List<Transaction> initialData) {
        Objects.requireNonNull(initialData);
        // Pré-dimensiona o HashMap para evitar rehashing durante a carga
        this.byOriginName = HashMap.newHashMap(initialData.size());
        for (Transaction tx : initialData) {
            this.byOriginName.putIfAbsent(tx.nameOrig(), tx);
        }
    }

    @Override
    public void save(Transaction transaction) {
        byOriginName.putIfAbsent(transaction.nameOrig(), transaction);
    }

    @Override
    public Optional<Transaction> findByName(String nameOrig) {
        return Optional.ofNullable(byOriginName.get(nameOrig));
    }

    @Override
    public int size() {
        return byOriginName.size();
    }
}

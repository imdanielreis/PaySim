package dev.imdanielreis.paysim.repository;

import dev.imdanielreis.paysim.model.Transaction;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Busca linear O(n) sobre ArrayList (contíguo em memória, boa localidade de cache).
 */
public class ArrayListTransactionRepository implements TransactionSearchRepository {

    private final List<Transaction> transactions;

    public ArrayListTransactionRepository(List<Transaction> initialData) {
        Objects.requireNonNull(initialData);
        this.transactions = new ArrayList<>(initialData);
    }

    @Override
    public void save(Transaction transaction) {
        transactions.add(transaction);
    }

    @Override
    public Optional<Transaction> findByName(String nameOrig) {
        for (int i = 0, n = transactions.size(); i < n; i++) {
            Transaction tx = transactions.get(i);
            if (tx.nameOrig().equals(nameOrig)) {
                return Optional.of(tx);
            }
        }
        return Optional.empty();
    }

    @Override
    public int size() {
        return transactions.size();
    }
}

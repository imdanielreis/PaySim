package dev.imdanielreis.paysim.repository;

import dev.imdanielreis.paysim.model.Transaction;

import java.util.LinkedList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Busca linear O(n) sobre LinkedList (nós espalhados no heap, pior localidade de cache).
 */
public class LinkedListTransactionRepository implements TransactionSearchRepository {

    private final List<Transaction> transactions;

    public LinkedListTransactionRepository(List<Transaction> initialData) {
        Objects.requireNonNull(initialData);
        this.transactions = new LinkedList<>(initialData);
    }

    @Override
    public void save(Transaction transaction) {
        transactions.add(transaction);
    }

    @Override
    public Optional<Transaction> findByName(String nameOrig) {
        for (Transaction tx : transactions) {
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

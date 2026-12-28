package com.aboff.core.util;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Does something once the current transaction is over.
 * <p>
 * It uses {@code afterCompletion} rather than {@code afterCommit}, because that is also called if this is
 * used in another callback after the commit. An error in the work is logged and reaches nobody else.
 * </p>
 */
public final class AfterTransaction {

    private AfterTransaction() {
        // Utility class — prevent instantiation.
    }

    /**
     * Does something once the transaction is committed: until then others still read the old state. Without
     * a transaction it is done at once.
     *
     * @param work what to do
     */
    public static void onCommit(Runnable work) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            on(TransactionSynchronization.STATUS_COMMITTED, work);
        } else {
            work.run();
        }
    }

    /**
     * Does something if the transaction is rolled back.
     *
     * @param work what to do
     * @throws IllegalStateException if there is no transaction
     */
    public static void onRollback(Runnable work) {
        on(TransactionSynchronization.STATUS_ROLLED_BACK, work);
    }

    private static void on(int wantedStatus, Runnable work) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == wantedStatus) {
                    work.run();
                }
            }
        });
    }
}

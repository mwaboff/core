package com.aboff.core.util;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionSynchronizationUtils;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AfterTransactionTest {

    private final List<String> done = new ArrayList<>();

    @AfterEach
    void leaveNoTransaction() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void onCommit_WithoutTransaction_WorksAtOnce() {
        AfterTransaction.onCommit(() -> done.add("work"));

        assertThat(done).containsExactly("work");
    }

    @Test
    void onRollback_WithoutTransaction_IsRefused() {
        assertThatThrownBy(() -> AfterTransaction.onRollback(() -> done.add("work")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void commit_DoesOnlyWhatWaitedForIt() {
        beginWithWorkForBoth();

        TransactionSynchronizationUtils.triggerAfterCompletion(TransactionSynchronization.STATUS_COMMITTED);

        assertThat(done).containsExactly("committed");
    }

    @Test
    void rollback_DoesOnlyWhatWaitedForIt() {
        beginWithWorkForBoth();

        TransactionSynchronizationUtils.triggerAfterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);

        assertThat(done).containsExactly("rolled back");
    }

    /** A listener for the end of a transaction uses it then. */
    @Test
    void onCommit_InAnotherCallbackAfterTheCommit_StillWorks() {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                AfterTransaction.onCommit(() -> done.add("work"));
            }
        });

        TransactionSynchronizationUtils.triggerAfterCommit();
        TransactionSynchronizationUtils.triggerAfterCompletion(TransactionSynchronization.STATUS_COMMITTED);

        assertThat(done).containsExactly("work");
    }

    private void beginWithWorkForBoth() {
        TransactionSynchronizationManager.initSynchronization();
        AfterTransaction.onCommit(() -> done.add("committed"));
        AfterTransaction.onRollback(() -> done.add("rolled back"));
        assertThat(done).isEmpty();
    }
}

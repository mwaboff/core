package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.dh.JournalState;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository for what is going on in the journals, by the ID of the campaign. Not public, see
 * {@link JournalPageRepository}.
 */
interface JournalStateRepository extends JpaRepository<JournalState, Long> {
}

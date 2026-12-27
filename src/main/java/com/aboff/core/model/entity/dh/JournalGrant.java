package com.aboff.core.model.entity.dh;

import com.aboff.core.model.entity.User;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.LocalDateTime;

/**
 * Names one player as part of the audience of one thing in the journal. Counts only while that
 * thing's audience is {@code SOME}. Exactly one of the targets is set.
 */
@Entity
@Table(name = "journal_grants", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"page_id", "user_id"}),
        @UniqueConstraint(columnNames = {"part_id", "user_id"})
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JournalGrant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "page_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private JournalPage page;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "part_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private JournalPart part;

    @Column(name = "granted_at", nullable = false)
    private LocalDateTime grantedAt;

    /**
     * Returns the id of what the player was given. Ids are random, so no two kinds of things share
     * one.
     *
     * @return the id of the page or part
     */
    public String getTargetId() {
        return page != null ? page.getId() : part.getId();
    }
}

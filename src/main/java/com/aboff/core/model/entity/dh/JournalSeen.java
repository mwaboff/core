package com.aboff.core.model.entity.dh;

import com.aboff.core.model.entity.User;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.LocalDateTime;

/**
 * Remembers when a player last opened a page of the journal. There is one for each player and page,
 * and none for a page the player never opened.
 */
@Entity
@Table(name = "journal_seen")
@IdClass(JournalSeen.Key.class)
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class JournalSeen {

    /**
     * The primary key.
     *
     * @param user the ID of the player
     * @param page the ID of the page
     */
    public record Key(Long user, String page) {
    }

    @Id
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private User user;

    @Id
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "page_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private JournalPage page;

    @Column(name = "seen_at", nullable = false)
    private LocalDateTime seenAt;
}

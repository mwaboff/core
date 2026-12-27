package com.aboff.core.model.entity.dh;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.LocalDateTime;

/**
 * Remembers that a page was on the table while a session ran. A page that was shown twice in one
 * session is here once.
 */
@Entity
@Table(name = "journal_showings")
@IdClass(JournalShowing.Key.class)
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class JournalShowing {

    /**
     * The primary key.
     *
     * @param sessionPage the ID of the session's page
     * @param page the ID of the page that was shown
     */
    public record Key(String sessionPage, String page) {
    }

    @Id
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_page_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private JournalPage sessionPage;

    @Id
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "page_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private JournalPage page;

    /**
     * When it was first shown.
     */
    @Column(name = "shown_at", nullable = false)
    private LocalDateTime shownAt;
}

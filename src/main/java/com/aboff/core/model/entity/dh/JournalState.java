package com.aboff.core.model.entity.dh;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.LocalDateTime;

/**
 * What is going on in a campaign's journal while the group plays: which session runs, what is on the
 * table and which line is being written live. A campaign without a row has nothing of it.
 */
@Entity
@Table(name = "journal_state")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JournalState {

    @Id
    @Column(name = "campaign_id")
    private Long campaignId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "campaign_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Campaign campaign;

    /**
     * The {@code SESSION} page that new lines go to, or null.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "running_page_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private JournalPage runningPage;

    /**
     * The page on the table, or null.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "shown_page_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private JournalPage shownPage;

    /**
     * When the page was put on the table.
     */
    @Column(name = "shown_at")
    private LocalDateTime shownAt;

    /**
     * The line of the running session that players read while it is written, or null.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "live_line_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private JournalPart liveLine;

    /**
     * When the live line was last heard of.
     */
    @Column(name = "live_at")
    private LocalDateTime liveAt;
}

package com.aboff.core.model.entity.dh;

import com.aboff.core.model.annotation.RandomId;
import com.aboff.core.model.enums.JournalAudienceKind;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * A piece of the text of a {@link JournalPage}, with an audience of its own. It can be for fewer
 * people than its page, never for more.
 */
@Entity
@Table(name = "journal_parts")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JournalPart {

    @Id
    @RandomId
    @Column(length = 12)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "page_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private JournalPage page;

    /**
     * Its place on the page, ascending. Never sent: a gap would tell of a part somebody may not see.
     */
    @Column(nullable = false)
    private Integer position;

    @Column(length = 200)
    private String heading;

    /**
     * Markdown as typed, so it must be escaped when shown. Links to other pages are written
     * {@code [words](page:ID)}.
     */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String body;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 4)
    private JournalAudienceKind audience;

    /**
     * When the audience last changed.
     */
    @Column(name = "audience_at", nullable = false)
    private LocalDateTime audienceAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "last_modified_at", nullable = false)
    private LocalDateTime lastModifiedAt;
}

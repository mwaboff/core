package com.aboff.core.model.entity.dh;

import com.aboff.core.model.annotation.RandomId;
import com.aboff.core.model.enums.JournalAudienceKind;
import com.aboff.core.model.enums.JournalPageKind;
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

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * A page of a campaign's journal. Its text stands in {@link JournalPart}s.
 * <p>
 * What is stored here is not what everybody may see. Who sees what is decided in
 * {@code service.dh.journal.JournalVisibility}, and answers are made from its result only. Pages are
 * therefore not search-indexed.
 * </p>
 * <p>
 * Does not extend {@code BaseEntity}, whose ids count upwards. Deleting a page deletes the row, and
 * the database deletes everything that belongs to it.
 * </p>
 */
@Entity
@Table(name = "journal_pages",
        uniqueConstraints = @UniqueConstraint(columnNames = {"campaign_id", "character_sheet_id"}))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JournalPage implements JournalAudienceHolder {

    @Id
    @RandomId
    @Column(length = 12)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "campaign_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Campaign campaign;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private JournalPageKind kind;

    /**
     * The title as typed. Readers of a character's page see the character's name instead, as long
     * as the character is in the campaign.
     */
    @Column(nullable = false, length = 200)
    private String title;

    /**
     * The one line under the title.
     */
    @Column(length = 300)
    private String summary;

    /**
     * On a {@code CHARACTER} page the player character. On a {@code PERSON} page the NPC, which only
     * those who run the campaign may learn of.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "character_sheet_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private CharacterSheet characterSheet;

    /**
     * The picture of the page. A {@code MAP} or {@code PICTURE} page is about nothing else.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "picture_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private JournalPicture picture;

    /**
     * The number of the session. {@code SESSION} pages only.
     */
    @Column(name = "session_number")
    private Integer sessionNumber;

    /**
     * The day of the session. {@code SESSION} pages only.
     */
    @Column(name = "session_date")
    private LocalDate sessionDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 4)
    private JournalAudienceKind audience;

    /**
     * When the audience last changed.
     */
    @Column(name = "audience_at", nullable = false)
    private LocalDateTime audienceAt;

    /**
     * Goes up by one each time the page's contents change, so that a save which started from an
     * older copy can be refused.
     */
    @Column(nullable = false)
    @Builder.Default
    private Integer version = 0;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "last_modified_at", nullable = false)
    private LocalDateTime lastModifiedAt;
}

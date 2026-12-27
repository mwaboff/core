package com.aboff.core.model.entity.dh;

import com.aboff.core.model.annotation.RandomId;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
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
 * A picture of a campaign's journal. Its two files, a large and a small one, are named after the ID
 * and never change.
 * <p>
 * It has no audience: whoever sees a page or a text that uses it sees the picture. That is decided in
 * {@code service.dh.journal.JournalVisibility}, like everything else in the journal.
 * </p>
 */
@Entity
@Table(name = "journal_pictures")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JournalPicture {

    @Id
    @RandomId
    @Column(length = 12)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "campaign_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Campaign campaign;

    /**
     * What the picture shows, as typed. Can be empty.
     */
    @Column(nullable = false, length = 200)
    private String title;

    /**
     * The width of the large file in pixels.
     */
    @Column(nullable = false)
    private int width;

    /**
     * The height of the large file in pixels.
     */
    @Column(nullable = false)
    private int height;

    /**
     * The size of both files together.
     */
    @Column(name = "size_bytes", nullable = false)
    private int sizeBytes;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}

package com.aboff.core.model.entity.dh;

import com.aboff.core.model.annotation.RandomId;
import com.aboff.core.model.enums.JournalAudienceKind;
import com.aboff.core.model.enums.JournalPinSign;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.LocalDateTime;

/**
 * A pin on a map, which is a {@link JournalPage} of the kind {@code MAP}. It has an audience of its own
 * and can be for fewer people than its map, never for more.
 */
@Entity
@Table(name = "journal_pins")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JournalPin implements JournalAudienceHolder {

    @Id
    @RandomId
    @Column(length = 12)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "page_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private JournalPage page;

    /**
     * Its place from the left, 0 to 1 of the picture's width.
     */
    @Column(nullable = false)
    private double x;

    /**
     * Its place from the top, 0 to 1 of the picture's height.
     */
    @Column(nullable = false)
    private double y;

    @Column(length = 80)
    private String label;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private JournalPinSign sign;

    /**
     * The page the pin leads to. Not everybody who sees the pin may know of it.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "link_page_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private JournalPage linkPage;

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
}

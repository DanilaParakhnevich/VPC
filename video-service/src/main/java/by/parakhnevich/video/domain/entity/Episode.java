package by.parakhnevich.video.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/**
 * Created by agallochum on 2026-12-10
 */
@Entity
@Table(name = "episodes")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString
public class Episode extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "season_id", nullable = false)
    @ToString.Exclude
    private Season season;

    @Column(name = "number", nullable = false)
    private Integer number;

    @Column(name = "title", nullable = false, length = 255)
    private String title;

    @Column(name = "description", length = 4000)
    private String description;

    @Column(name = "video_key", columnDefinition = "text")
    private String videoKey;

    @Column(name = "subtitle_key", columnDefinition = "text")
    private String subtitleKey;

    @Column(name = "duration_seconds")
    private Integer durationSeconds;

    @Column(name = "average_rating", nullable = false)
    @Builder.Default
    private double averageRating = 0;

    @Column(name = "rating_count", nullable = false)
    @Builder.Default
    private int ratingCount = 0;
}

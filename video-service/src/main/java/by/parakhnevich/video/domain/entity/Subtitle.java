package by.parakhnevich.video.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/**
 * A subtitle translation that is attached to a movie or an episode directly,
 * so it can be managed independently of voiceovers.
 */
@Entity
@Table(name = "subtitles")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString
public class Subtitle extends BaseEntity {

    @Column(name = "movie_id")
    private Long movieId;

    @Column(name = "episode_id")
    private Long episodeId;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "language", length = 20)
    private String language;

    @Column(name = "subtitle_key", columnDefinition = "text")
    private String subtitleKey;
}

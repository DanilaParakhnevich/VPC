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
 * Created by agallochum on 2026-12-10
 */
@Entity
@Table(name = "voiceovers")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString
public class Voiceover extends BaseEntity {

    @Column(name = "movie_id")
    private Long movieId;

    @Column(name = "episode_id")
    private Long episodeId;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "language", length = 20)
    private String language;

    @Column(name = "video_key", columnDefinition = "text")
    private String videoKey;

    @Column(name = "audio_key", columnDefinition = "text")
    private String audioKey;

    @Column(name = "subtitle_key", columnDefinition = "text")
    private String subtitleKey;
}

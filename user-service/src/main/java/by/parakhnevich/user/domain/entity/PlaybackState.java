package by.parakhnevich.user.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.ZonedDateTime;

/**
 * Created by agallochum on 2026-12-09
 */
@Entity
@Table(name = "playback_state")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PlaybackState {

    @Id
    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "track_id")
    private Long trackId;

    @Column(name = "position_ms", nullable = false)
    private long positionMs;

    @Column(name = "queue", columnDefinition = "text")
    private String queue;

    @Column(name = "queue_index")
    private Integer queueIndex;

    @Column(name = "repeat_mode", length = 10)
    private String repeatMode;

    @Column(name = "shuffle", nullable = false)
    private boolean shuffle;

    @Column(name = "updated_at", nullable = false)
    private ZonedDateTime updatedAt;

    @PrePersist
    @PreUpdate
    void touchUpdatedAt() {
        updatedAt = ZonedDateTime.now();
    }
}

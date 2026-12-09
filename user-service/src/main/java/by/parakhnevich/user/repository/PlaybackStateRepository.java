package by.parakhnevich.user.repository;

import by.parakhnevich.user.domain.entity.PlaybackState;
import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Created by agallochum on 2026-12-09
 */
@ApplicationScoped
public class PlaybackStateRepository implements PanacheRepositoryBase<PlaybackState, Long> {
}

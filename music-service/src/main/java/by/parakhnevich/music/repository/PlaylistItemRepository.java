package by.parakhnevich.music.repository;

import by.parakhnevich.music.domain.entity.PlaylistItem;
import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.Optional;

/**
 * Created by agallochum on 2026-12-09
 */
@ApplicationScoped
public class PlaylistItemRepository implements PanacheRepositoryBase<PlaylistItem, Long> {

    public List<PlaylistItem> listByPlaylist(Long playlistId) {
        return find("playlist.id = ?1 order by position asc", playlistId).list();
    }

    public Optional<PlaylistItem> findByPlaylistAndTrack(Long playlistId, Long trackId) {
        return find("playlist.id = ?1 and track.id = ?2", playlistId, trackId).firstResultOptional();
    }

    public long countByPlaylist(Long playlistId) {
        return count("playlist.id = ?1", playlistId);
    }
}

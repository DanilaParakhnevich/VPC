package by.parakhnevich.music.repository;

import by.parakhnevich.music.domain.entity.Playlist;
import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.Optional;

/**
 * Created by agallochum on 2026-12-09
 */
@ApplicationScoped
public class PlaylistRepository implements PanacheRepositoryBase<Playlist, Long> {

    public Optional<Playlist> findDefaultByOwner(Long ownerId) {
        return find("ownerId = ?1 and defaultPlaylist = true", ownerId).firstResultOptional();
    }

    public List<Playlist> listByOwner(Long ownerId) {
        return find("ownerId = ?1 order by defaultPlaylist desc, updatedAt desc", ownerId).list();
    }
}

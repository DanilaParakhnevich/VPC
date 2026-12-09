package by.parakhnevich.photo.repository;

import by.parakhnevich.photo.domain.entity.Photo;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class PhotoRepository implements PanacheRepository<Photo> {

    public long countByAlbum(Long albumId) {
        return count("albumId = ?1", albumId);
    }
}

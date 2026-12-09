package by.parakhnevich.photo.repository;

import by.parakhnevich.photo.domain.entity.PhotoAlbum;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class AlbumRepository implements PanacheRepository<PhotoAlbum> {
}

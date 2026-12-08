package by.parakhnevich.music.repository;

import by.parakhnevich.music.domain.entity.Collection;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Created by agallochum on 2026-09-25
 */
@ApplicationScoped
public class CollectionRepository implements PanacheRepository<Collection> {
}

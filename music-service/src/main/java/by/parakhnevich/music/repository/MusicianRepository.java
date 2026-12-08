package by.parakhnevich.music.repository;

import by.parakhnevich.music.domain.entity.Musician;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Created by agallochum on 2026-09-25
 */
@ApplicationScoped
public class MusicianRepository implements PanacheRepository<Musician> {
}

package by.parakhnevich.video.repository;

import by.parakhnevich.video.domain.entity.Rating;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class RatingRepository implements PanacheRepository<Rating> {

    public Optional<Rating> findByUserAndMovie(Long userId, Long movieId) {
        return find("userId = ?1 and movieId = ?2", userId, movieId).firstResultOptional();
    }

    public Optional<Rating> findByUserAndEpisode(Long userId, Long episodeId) {
        return find("userId = ?1 and episodeId = ?2", userId, episodeId).firstResultOptional();
    }

    public List<Rating> listByMovie(Long movieId) {
        return list("movieId = ?1", movieId);
    }

    public List<Rating> listByEpisode(Long episodeId) {
        return list("episodeId = ?1", episodeId);
    }
}

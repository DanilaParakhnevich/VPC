package by.parakhnevich.video.repository;

import by.parakhnevich.video.domain.entity.Subtitle;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;

@ApplicationScoped
public class SubtitleRepository implements PanacheRepository<Subtitle> {

    public List<Subtitle> listByMovie(Long movieId) {
        return list("movieId = ?1 order by name", movieId);
    }

    public List<Subtitle> listByEpisode(Long episodeId) {
        return list("episodeId = ?1 order by name", episodeId);
    }
}

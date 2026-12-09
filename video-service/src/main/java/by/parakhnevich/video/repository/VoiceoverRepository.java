package by.parakhnevich.video.repository;

import by.parakhnevich.video.domain.entity.Voiceover;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;

@ApplicationScoped
public class VoiceoverRepository implements PanacheRepository<Voiceover> {

    public List<Voiceover> listByMovie(Long movieId) {
        return list("movieId = ?1 order by name", movieId);
    }

    public List<Voiceover> listByEpisode(Long episodeId) {
        return list("episodeId = ?1 order by name", episodeId);
    }
}

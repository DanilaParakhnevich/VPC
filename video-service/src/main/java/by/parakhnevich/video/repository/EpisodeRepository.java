package by.parakhnevich.video.repository;

import by.parakhnevich.video.domain.entity.Episode;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class EpisodeRepository implements PanacheRepository<Episode> {

    public List<Episode> listBySeason(Long seasonId) {
        return list("season.id = ?1 order by number", seasonId);
    }

    public long countBySeason(Long seasonId) {
        return count("season.id = ?1", seasonId);
    }

    public long countBySeries(Long seriesId) {
        return count("season.series.id = ?1", seriesId);
    }

    public Optional<Episode> findBySeasonAndNumber(Long seasonId, Integer number) {
        return find("season.id = ?1 and number = ?2", seasonId, number).firstResultOptional();
    }
}

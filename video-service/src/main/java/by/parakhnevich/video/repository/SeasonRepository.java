package by.parakhnevich.video.repository;

import by.parakhnevich.video.domain.entity.Season;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class SeasonRepository implements PanacheRepository<Season> {

    public List<Season> listBySeries(Long seriesId) {
        return list("series.id = ?1 order by number", seriesId);
    }

    public Optional<Season> findBySeriesAndNumber(Long seriesId, Integer number) {
        return find("series.id = ?1 and number = ?2", seriesId, number).firstResultOptional();
    }
}

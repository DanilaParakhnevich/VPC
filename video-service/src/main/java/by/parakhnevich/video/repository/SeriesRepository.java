package by.parakhnevich.video.repository;

import by.parakhnevich.video.domain.entity.Series;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class SeriesRepository implements PanacheRepository<Series> {
}

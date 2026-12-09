package by.parakhnevich.video.service;

import by.parakhnevich.common.dto.request.video.SeriesRequest;
import by.parakhnevich.common.dto.response.video.VideoResponse;
import by.parakhnevich.video.domain.entity.Series;
import by.parakhnevich.video.repository.SeriesRepository;
import by.parakhnevich.video.service.exception.BadRequestException;
import by.parakhnevich.video.service.exception.NotFoundException;
import by.parakhnevich.video.utils.VideoMapper;
import io.quarkus.panache.common.Page;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Created by agallochum on 2026-12-10
 */
@ApplicationScoped
@RequiredArgsConstructor
public class SeriesService {

    private final SeriesRepository seriesRepository;
    private final VideoMapper videoMapper;

    @Transactional
    public VideoResponse.SeriesSingle create(SeriesRequest.Create req) {
        if (req.title() == null || req.title().isBlank()) {
            throw new BadRequestException("title is required");
        }
        var series = Series.builder()
                .title(req.title())
                .description(req.description())
                .startYear(req.startYear())
                .endYear(req.endYear())
                .posterUrl(req.posterUrl())
                .backdropUrl(req.backdropUrl())
                .build();
        seriesRepository.persist(series);
        return videoMapper.series(req.requestId(), series);
    }

    public VideoResponse.SeriesSingle getById(SeriesRequest.GetById req) {
        return videoMapper.series(req.requestId(), requireSeries(req.id()));
    }

    public VideoResponse.Page getAll(SeriesRequest.GetAll req) {
        Map<String, Object> params = new HashMap<>();
        var jpql = new StringBuilder("1=1");
        if (req.titleLike() != null && !req.titleLike().isBlank()) {
            jpql.append(" and lower(title) like :titleLike");
            params.put("titleLike", "%" + req.titleLike().toLowerCase() + "%");
        }
        var query = seriesRepository.find(jpql.toString(), params);
        query.page(Page.of(req.page(), req.size()));
        List<VideoResponse> content = query.list().stream()
                .<VideoResponse>map(series -> videoMapper.series(req.requestId(), series))
                .toList();
        return VideoResponse.Page.builder()
                .requestId(req.requestId())
                .content(content)
                .page(req.page())
                .size(req.size())
                .totalElements(query.count())
                .totalPages(query.pageCount())
                .build();
    }

    @Transactional
    public VideoResponse.SeriesSingle update(SeriesRequest.Update req) {
        var series = requireSeries(req.id());
        var u = req.updates() == null ? Map.<String, Object>of() : req.updates();

        if (u.containsKey("title")) {
            var title = asString(u.get("title"));
            if (title == null || title.isBlank()) {
                throw new BadRequestException("title cannot be blank");
            }
            series.setTitle(title);
        }
        if (u.containsKey("description")) series.setDescription(asString(u.get("description")));
        if (u.containsKey("startYear")) series.setStartYear(asInteger(u.get("startYear")));
        if (u.containsKey("endYear")) series.setEndYear(asInteger(u.get("endYear")));
        if (u.containsKey("posterUrl")) series.setPosterUrl(asString(u.get("posterUrl")));
        if (u.containsKey("backdropUrl")) series.setBackdropUrl(asString(u.get("backdropUrl")));

        return videoMapper.series(req.requestId(), series);
    }

    @Transactional
    public VideoResponse.Deleted delete(SeriesRequest.Delete req) {
        if (!seriesRepository.deleteById(req.id())) {
            throw new NotFoundException("Series " + req.id() + " not found");
        }
        return VideoResponse.Deleted.builder()
                .requestId(req.requestId())
                .id(req.id())
                .deletedEntity("SERIES")
                .build();
    }

    public Series requireSeries(Long id) {
        return seriesRepository.findByIdOptional(id)
                .orElseThrow(() -> new NotFoundException("Series " + id + " not found"));
    }

    private static String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static Integer asInteger(Object value) {
        if (value == null) return null;
        if (value instanceof Number number) return number.intValue();
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException e) {
            throw new BadRequestException("Expected an integer but got: " + value);
        }
    }
}

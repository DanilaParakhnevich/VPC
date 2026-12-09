package by.parakhnevich.video.service;

import by.parakhnevich.common.dto.request.video.SeasonRequest;
import by.parakhnevich.common.dto.response.video.VideoResponse;
import by.parakhnevich.video.domain.entity.Season;
import by.parakhnevich.video.repository.SeasonRepository;
import by.parakhnevich.video.service.exception.AlreadyExistsException;
import by.parakhnevich.video.service.exception.BadRequestException;
import by.parakhnevich.video.service.exception.NotFoundException;
import by.parakhnevich.video.utils.VideoMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * Created by agallochum on 2026-12-10
 */
@ApplicationScoped
@RequiredArgsConstructor
public class SeasonService {

    private final SeasonRepository seasonRepository;
    private final SeriesService seriesService;
    private final VideoMapper videoMapper;

    @Transactional
    public VideoResponse.SeasonSingle create(SeasonRequest.Create req) {
        if (req.seriesId() == null) throw new BadRequestException("seriesId is required");
        if (req.number() == null || req.number() <= 0) {
            throw new BadRequestException("number must be positive");
        }
        var series = seriesService.requireSeries(req.seriesId());
        seasonRepository.findBySeriesAndNumber(req.seriesId(), req.number()).ifPresent(existing -> {
            throw new AlreadyExistsException("Season " + req.number() + " already exists in series " + req.seriesId());
        });
        var season = Season.builder()
                .series(series)
                .number(req.number())
                .title(req.title())
                .posterUrl(req.posterUrl())
                .build();
        seasonRepository.persist(season);
        return videoMapper.season(req.requestId(), season);
    }

    public VideoResponse.SeasonSingle getById(SeasonRequest.GetById req) {
        return videoMapper.season(req.requestId(), requireSeason(req.id()));
    }

    public VideoResponse.Page getAll(SeasonRequest.GetAll req) {
        List<Season> seasons = req.seriesId() == null
                ? seasonRepository.listAll()
                : seasonRepository.listBySeries(req.seriesId());
        List<VideoResponse> content = videoMapper.seasons(req.requestId(), seasons);
        return VideoResponse.Page.builder()
                .requestId(req.requestId())
                .content(content)
                .page(0)
                .size(content.size())
                .totalElements(content.size())
                .totalPages(1)
                .build();
    }

    @Transactional
    public VideoResponse.SeasonSingle update(SeasonRequest.Update req) {
        var season = requireSeason(req.id());
        var u = req.updates() == null ? Map.<String, Object>of() : req.updates();

        if (u.containsKey("number")) {
            var number = asInteger(u.get("number"));
            if (number == null || number <= 0) {
                throw new BadRequestException("number must be positive");
            }
            seasonRepository.findBySeriesAndNumber(season.getSeries().getId(), number)
                    .filter(other -> !other.getId().equals(season.getId()))
                    .ifPresent(other -> {
                        throw new AlreadyExistsException("Season " + number + " already exists in this series");
                    });
            season.setNumber(number);
        }
        if (u.containsKey("title")) season.setTitle(asString(u.get("title")));
        if (u.containsKey("posterUrl")) season.setPosterUrl(asString(u.get("posterUrl")));

        return videoMapper.season(req.requestId(), season);
    }

    @Transactional
    public VideoResponse.Deleted delete(SeasonRequest.Delete req) {
        if (!seasonRepository.deleteById(req.id())) {
            throw new NotFoundException("Season " + req.id() + " not found");
        }
        return VideoResponse.Deleted.builder()
                .requestId(req.requestId())
                .id(req.id())
                .deletedEntity("SEASON")
                .build();
    }

    public Season requireSeason(Long id) {
        return seasonRepository.findByIdOptional(id)
                .orElseThrow(() -> new NotFoundException("Season " + id + " not found"));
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

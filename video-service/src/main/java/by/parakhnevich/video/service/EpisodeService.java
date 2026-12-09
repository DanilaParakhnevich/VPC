package by.parakhnevich.video.service;

import by.parakhnevich.common.dto.request.video.EpisodeRequest;
import by.parakhnevich.common.dto.response.video.VideoResponse;
import by.parakhnevich.video.domain.entity.Episode;
import by.parakhnevich.video.repository.EpisodeRepository;
import by.parakhnevich.video.service.exception.AlreadyExistsException;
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
public class EpisodeService {

    private final EpisodeRepository episodeRepository;
    private final SeasonService seasonService;
    private final VideoMapper videoMapper;

    @Transactional
    public VideoResponse.EpisodeSingle create(EpisodeRequest.Create req) {
        if (req.seasonId() == null) throw new BadRequestException("seasonId is required");
        if (req.number() == null || req.number() <= 0) {
            throw new BadRequestException("number must be positive");
        }
        if (req.title() == null || req.title().isBlank()) {
            throw new BadRequestException("title is required");
        }
        var season = seasonService.requireSeason(req.seasonId());
        episodeRepository.findBySeasonAndNumber(req.seasonId(), req.number()).ifPresent(existing -> {
            throw new AlreadyExistsException("Episode " + req.number() + " already exists in season " + req.seasonId());
        });
        var episode = Episode.builder()
                .season(season)
                .number(req.number())
                .title(req.title())
                .description(req.description())
                .videoKey(req.videoKey())
                .subtitleKey(req.subtitleKey())
                .durationSeconds(req.durationSeconds())
                .build();
        episodeRepository.persist(episode);
        return videoMapper.episode(req.requestId(), episode);
    }

    public VideoResponse.EpisodeSingle getById(EpisodeRequest.GetById req) {
        return videoMapper.episode(req.requestId(), requireEpisode(req.id()));
    }

    public VideoResponse.Page getAll(EpisodeRequest.GetAll req) {
        var jpql = new StringBuilder("select e from Episode e join e.season s where 1=1");
        Map<String, Object> params = new HashMap<>();
        if (req.seasonId() != null) {
            jpql.append(" and s.id = :seasonId");
            params.put("seasonId", req.seasonId());
        }
        if (req.seriesId() != null) {
            jpql.append(" and s.series.id = :seriesId");
            params.put("seriesId", req.seriesId());
        }
        if (req.titleLike() != null && !req.titleLike().isBlank()) {
            jpql.append(" and lower(e.title) like :titleLike");
            params.put("titleLike", "%" + req.titleLike().toLowerCase() + "%");
        }
        jpql.append(" order by s.number, e.number");

        var query = episodeRepository.find(jpql.toString(), params);
        query.page(Page.of(req.page(), req.size()));
        List<VideoResponse> content = query.list().stream()
                .<VideoResponse>map(episode -> videoMapper.episode(req.requestId(), episode))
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
    public VideoResponse.EpisodeSingle update(EpisodeRequest.Update req) {
        var episode = requireEpisode(req.id());
        var u = req.updates() == null ? Map.<String, Object>of() : req.updates();

        if (u.containsKey("seasonId")) {
            var seasonId = asLong(u.get("seasonId"));
            if (seasonId == null) throw new BadRequestException("seasonId cannot be null");
            episode.setSeason(seasonService.requireSeason(seasonId));
        }
        if (u.containsKey("number")) {
            var number = asInteger(u.get("number"));
            if (number == null || number <= 0) {
                throw new BadRequestException("number must be positive");
            }
            episodeRepository.findBySeasonAndNumber(episode.getSeason().getId(), number)
                    .filter(other -> !other.getId().equals(episode.getId()))
                    .ifPresent(other -> {
                        throw new AlreadyExistsException("Episode " + number + " already exists in this season");
                    });
            episode.setNumber(number);
        }
        if (u.containsKey("title")) {
            var title = asString(u.get("title"));
            if (title == null || title.isBlank()) {
                throw new BadRequestException("title cannot be blank");
            }
            episode.setTitle(title);
        }
        if (u.containsKey("description")) episode.setDescription(asString(u.get("description")));
        if (u.containsKey("videoKey")) episode.setVideoKey(asString(u.get("videoKey")));
        if (u.containsKey("subtitleKey")) episode.setSubtitleKey(asString(u.get("subtitleKey")));
        if (u.containsKey("durationSeconds")) episode.setDurationSeconds(asInteger(u.get("durationSeconds")));

        return videoMapper.episode(req.requestId(), episode);
    }

    @Transactional
    public VideoResponse.Deleted delete(EpisodeRequest.Delete req) {
        if (!episodeRepository.deleteById(req.id())) {
            throw new NotFoundException("Episode " + req.id() + " not found");
        }
        return VideoResponse.Deleted.builder()
                .requestId(req.requestId())
                .id(req.id())
                .deletedEntity("EPISODE")
                .build();
    }

    public Episode requireEpisode(Long id) {
        return episodeRepository.findByIdOptional(id)
                .orElseThrow(() -> new NotFoundException("Episode " + id + " not found"));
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

    private static Long asLong(Object value) {
        if (value == null) return null;
        if (value instanceof Number number) return number.longValue();
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException e) {
            throw new BadRequestException("Expected a number but got: " + value);
        }
    }
}

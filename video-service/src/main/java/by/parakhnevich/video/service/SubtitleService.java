package by.parakhnevich.video.service;

import by.parakhnevich.common.dto.request.video.SubtitleRequest;
import by.parakhnevich.common.dto.response.video.VideoResponse;
import by.parakhnevich.video.domain.entity.Subtitle;
import by.parakhnevich.video.repository.SubtitleRepository;
import by.parakhnevich.video.service.exception.BadRequestException;
import by.parakhnevich.video.service.exception.NotFoundException;
import by.parakhnevich.video.utils.VideoMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * Subtitles are attached to a movie or an episode directly, independently of
 * voiceovers, so translations can be added/removed without touching audio dubs.
 */
@ApplicationScoped
@RequiredArgsConstructor
public class SubtitleService {

    private final SubtitleRepository subtitleRepository;
    private final MovieService movieService;
    private final EpisodeService episodeService;
    private final VideoMapper videoMapper;

    @Transactional
    public VideoResponse.SubtitleSingle create(SubtitleRequest.Create req) {
        validateTarget(req.movieId(), req.episodeId());
        if (req.name() == null || req.name().isBlank()) {
            throw new BadRequestException("name is required");
        }
        if (req.movieId() != null) movieService.requireMovie(req.movieId());
        if (req.episodeId() != null) episodeService.requireEpisode(req.episodeId());

        var subtitle = Subtitle.builder()
                .movieId(req.movieId())
                .episodeId(req.episodeId())
                .name(req.name())
                .language(req.language())
                .subtitleKey(blankToNull(req.subtitleKey()))
                .build();
        subtitleRepository.persist(subtitle);
        return videoMapper.subtitle(req.requestId(), subtitle);
    }

    public VideoResponse.SubtitleSingle getById(SubtitleRequest.GetById req) {
        return videoMapper.subtitle(req.requestId(), requireSubtitle(req.id()));
    }

    public VideoResponse.Page getAll(SubtitleRequest.GetAll req) {
        List<Subtitle> subtitles;
        if (req.movieId() != null) {
            subtitles = subtitleRepository.listByMovie(req.movieId());
        } else if (req.episodeId() != null) {
            subtitles = subtitleRepository.listByEpisode(req.episodeId());
        } else {
            throw new BadRequestException("movieId or episodeId is required");
        }
        List<VideoResponse> content = subtitles.stream()
                .<VideoResponse>map(subtitle -> videoMapper.subtitle(req.requestId(), subtitle))
                .toList();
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
    public VideoResponse.SubtitleSingle update(SubtitleRequest.Update req) {
        var subtitle = requireSubtitle(req.id());
        var u = req.updates() == null ? Map.<String, Object>of() : req.updates();

        if (u.containsKey("name")) {
            var name = asString(u.get("name"));
            if (name == null || name.isBlank()) {
                throw new BadRequestException("name cannot be blank");
            }
            subtitle.setName(name);
        }
        if (u.containsKey("language")) subtitle.setLanguage(asString(u.get("language")));
        if (u.containsKey("subtitleKey")) subtitle.setSubtitleKey(blankToNull(asString(u.get("subtitleKey"))));

        return videoMapper.subtitle(req.requestId(), subtitle);
    }

    @Transactional
    public VideoResponse.Deleted delete(SubtitleRequest.Delete req) {
        if (!subtitleRepository.deleteById(req.id())) {
            throw new NotFoundException("Subtitle " + req.id() + " not found");
        }
        return VideoResponse.Deleted.builder()
                .requestId(req.requestId())
                .id(req.id())
                .deletedEntity("SUBTITLE")
                .build();
    }

    public Subtitle requireSubtitle(Long id) {
        return subtitleRepository.findByIdOptional(id)
                .orElseThrow(() -> new NotFoundException("Subtitle " + id + " not found"));
    }

    private static void validateTarget(Long movieId, Long episodeId) {
        if ((movieId == null) == (episodeId == null)) {
            throw new BadRequestException("Exactly one of movieId or episodeId must be set");
        }
    }

    private static String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}

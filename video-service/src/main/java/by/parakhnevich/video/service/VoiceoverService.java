package by.parakhnevich.video.service;

import by.parakhnevich.common.dto.request.video.VoiceoverRequest;
import by.parakhnevich.common.dto.response.video.VideoResponse;
import by.parakhnevich.video.domain.entity.Voiceover;
import by.parakhnevich.video.repository.VoiceoverRepository;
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
public class VoiceoverService {

    private final VoiceoverRepository voiceoverRepository;
    private final MovieService movieService;
    private final EpisodeService episodeService;
    private final VideoMapper videoMapper;

    @Transactional
    public VideoResponse.VoiceoverSingle create(VoiceoverRequest.Create req) {
        validateTarget(req.movieId(), req.episodeId());
        if (req.name() == null || req.name().isBlank()) {
            throw new BadRequestException("name is required");
        }
        if (req.movieId() != null) movieService.requireMovie(req.movieId());
        if (req.episodeId() != null) episodeService.requireEpisode(req.episodeId());

        var voiceover = Voiceover.builder()
                .movieId(req.movieId())
                .episodeId(req.episodeId())
                .name(req.name())
                .language(req.language())
                .videoKey(req.videoKey())
                .audioKey(req.audioKey())
                .subtitleKey(req.subtitleKey())
                .build();
        voiceoverRepository.persist(voiceover);
        return videoMapper.voiceover(req.requestId(), voiceover);
    }

    public VideoResponse.VoiceoverSingle getById(VoiceoverRequest.GetById req) {
        return videoMapper.voiceover(req.requestId(), requireVoiceover(req.id()));
    }

    public VideoResponse.Page getAll(VoiceoverRequest.GetAll req) {
        List<Voiceover> voiceovers;
        if (req.movieId() != null) {
            voiceovers = voiceoverRepository.listByMovie(req.movieId());
        } else if (req.episodeId() != null) {
            voiceovers = voiceoverRepository.listByEpisode(req.episodeId());
        } else {
            throw new BadRequestException("movieId or episodeId is required");
        }
        List<VideoResponse> content = voiceovers.stream()
                .<VideoResponse>map(v -> videoMapper.voiceover(req.requestId(), v))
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
    public VideoResponse.VoiceoverSingle update(VoiceoverRequest.Update req) {
        var voiceover = requireVoiceover(req.id());
        var u = req.updates() == null ? Map.<String, Object>of() : req.updates();

        if (u.containsKey("name")) {
            var name = asString(u.get("name"));
            if (name == null || name.isBlank()) {
                throw new BadRequestException("name cannot be blank");
            }
            voiceover.setName(name);
        }
        if (u.containsKey("language")) voiceover.setLanguage(asString(u.get("language")));
        if (u.containsKey("videoKey")) voiceover.setVideoKey(asString(u.get("videoKey")));
        if (u.containsKey("audioKey")) voiceover.setAudioKey(asString(u.get("audioKey")));
        if (u.containsKey("subtitleKey")) voiceover.setSubtitleKey(asString(u.get("subtitleKey")));

        return videoMapper.voiceover(req.requestId(), voiceover);
    }

    @Transactional
    public VideoResponse.Deleted delete(VoiceoverRequest.Delete req) {
        if (!voiceoverRepository.deleteById(req.id())) {
            throw new NotFoundException("Voiceover " + req.id() + " not found");
        }
        return VideoResponse.Deleted.builder()
                .requestId(req.requestId())
                .id(req.id())
                .deletedEntity("VOICEOVER")
                .build();
    }

    public Voiceover requireVoiceover(Long id) {
        return voiceoverRepository.findByIdOptional(id)
                .orElseThrow(() -> new NotFoundException("Voiceover " + id + " not found"));
    }

    private static void validateTarget(Long movieId, Long episodeId) {
        if ((movieId == null) == (episodeId == null)) {
            throw new BadRequestException("Exactly one of movieId or episodeId must be set");
        }
    }

    private static String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}

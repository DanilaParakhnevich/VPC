package by.parakhnevich.gateway.controller.video;

import by.parakhnevich.common.dto.request.video.VoiceoverRequest;
import by.parakhnevich.common.dto.response.media.MediaResponse;
import by.parakhnevich.common.dto.response.video.VideoResponse;
import by.parakhnevich.gateway.domain.dto.request.video.CreateVoiceoverRequestDto;
import by.parakhnevich.gateway.domain.dto.request.video.VoiceoverMediaRequestDto;
import by.parakhnevich.gateway.kafka.producer.MediaRequestProducer;
import by.parakhnevich.gateway.kafka.producer.VideoRequestProducer;
import by.parakhnevich.gateway.security.CurrentUserProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Created by agallochum on 2026-12-10
 */
@Tag(name = "Voiceovers", description = "Dub variants of a movie or an episode with their own media and subtitles")
@RestController
@RequestMapping("/api/video/voiceovers")
public class VoiceoverController extends BaseVideoController {

    public VoiceoverController(VideoRequestProducer producer, ObjectMapper objectMapper,
                               MediaRequestProducer mediaProducer, CurrentUserProvider currentUser) {
        super(producer, objectMapper, mediaProducer, currentUser);
    }

    @Operation(summary = "Create voiceover", description = "Exactly one of movieId / episodeId is required")
    @PostMapping
    public ResponseEntity<? extends VideoResponse> create(@RequestBody CreateVoiceoverRequestDto dto) {
        var req = VoiceoverRequest.Create.builder()
                .movieId(dto.getMovieId())
                .episodeId(dto.getEpisodeId())
                .name(dto.getName())
                .language(dto.getLanguage())
                .videoKey(dto.getVideoKey())
                .audioKey(dto.getAudioKey())
                .subtitleKey(dto.getSubtitleKey())
                .build();
        return execute("createVoiceover", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Get voiceover by ID")
    @GetMapping("/{id}")
    public ResponseEntity<? extends VideoResponse> getById(@PathVariable Long id) {
        return execute("getVoiceover(" + id + ")",
                () -> producer.sendAndReceive(VoiceoverRequest.GetById.builder().id(id).build()));
    }

    @Operation(summary = "List voiceovers of a movie or an episode")
    @GetMapping({"", "/"})
    public ResponseEntity<? extends VideoResponse> getAll(@RequestParam(required = false) Long movieId,
                                                          @RequestParam(required = false) Long episodeId) {
        var req = VoiceoverRequest.GetAll.builder().movieId(movieId).episodeId(episodeId).build();
        return execute("getVoiceovers", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Update voiceover (partial)")
    @PutMapping("/{id}")
    public ResponseEntity<? extends VideoResponse> update(@PathVariable Long id,
                                                          @RequestBody Map<String, Object> updates) {
        var req = VoiceoverRequest.Update.builder().id(id).updates(updates).build();
        return execute("updateVoiceover(" + id + ")", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Delete voiceover", description = "Deletes the voiceover and its media from S3")
    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable Long id) {
        try {
            var current = producer.sendAndReceive(VoiceoverRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(current instanceof VideoResponse.VoiceoverSingle voiceover)) {
                return toResponse(current);
            }
            var deleted = producer.sendAndReceive(VoiceoverRequest.Delete.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (deleted.isSuccess()) {
                String targetId = targetId(voiceover);
                if (targetId != null) {
                    deleteAudioTrack(targetId, String.valueOf(id));
                }
                deleteMedia(primaryKey(voiceover), voiceover.subtitleKey());
            }
            return toResponse(deleted);
        } catch (Exception e) {
            return mediaFailure("deleteVoiceover(" + id + ")", e);
        }
    }

    @Operation(summary = "Issue presigned S3 URLs to upload dub media and subtitles",
            description = "contentType=video/* issues a video upload, audio/* issues an audio-only upload")
    @PostMapping("/{id}/upload-url")
    public ResponseEntity<?> getUploadUrls(
            @PathVariable Long id,
            @Parameter(description = "Media MIME type", example = "audio/mpeg")
            @RequestParam(defaultValue = "audio/mpeg") String contentType,
            @RequestParam(defaultValue = "false") boolean withSubtitles) {
        String normalized = contentType == null ? "" : contentType.split(";")[0].trim().toLowerCase();
        if (!normalized.startsWith("video/") && !normalized.startsWith("audio/")) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "contentType must be audio/* or video/*"));
        }
        try {
            var current = producer.sendAndReceive(VoiceoverRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(current instanceof VideoResponse.VoiceoverSingle voiceover)) {
                return toResponse(current);
            }

            var media = mediaProducer.createVoiceoverUploadUrls(id, normalized, withSubtitles)
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!media.isSuccess()) {
                return ResponseEntity.status(media.responseCode().getCode()).body(media);
            }

            var primary = primary(media);
            var subtitles = find(media, MediaResponse.MediaUrlType.SUBTITLE);
            return ResponseEntity.ok(new VoiceoverUploadUrls(primary.type().name(), primary.key(),
                    primary.url(), normalized,
                    subtitles == null ? null : subtitles.key(),
                    subtitles == null ? null : subtitles.url(),
                    primary.expiresIn()));
        } catch (Exception e) {
            return mediaFailure("voiceoverUploadUrl(" + id + ")", e);
        }
    }

    @Operation(summary = "Attach or replace voiceover media",
            description = "Provide videoKey for a full-video dub or audioKey for an audio-only dub")
    @PutMapping("/{id}/media")
    public ResponseEntity<? extends VideoResponse> setMedia(@PathVariable Long id,
                                                            @RequestBody VoiceoverMediaRequestDto dto) {
        try {
            var current = producer.sendAndReceive(VoiceoverRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(current instanceof VideoResponse.VoiceoverSingle voiceover)) {
                return toResponse(current);
            }
            boolean hasVideo = dto.getVideoKey() != null && !dto.getVideoKey().isBlank();
            boolean hasAudio = dto.getAudioKey() != null && !dto.getAudioKey().isBlank();
            boolean hasSubtitle = dto.getSubtitleKey() != null && !dto.getSubtitleKey().isBlank();
            boolean hasMedia = hasVideo || hasAudio;
            if (!hasMedia && !hasSubtitle) {
                return badRequest(voiceover.requestId(), "videoKey, audioKey or subtitleKey is required");
            }

            Map<String, Object> updates = new HashMap<>();
            // a media replacement switches the storage kind, so the counterpart is cleared;
            // a subtitle-only update leaves the existing audio/video untouched
            if (hasVideo) {
                updates.put("videoKey", dto.getVideoKey());
                updates.put("audioKey", null);
            } else if (hasAudio) {
                updates.put("audioKey", dto.getAudioKey());
                updates.put("videoKey", null);
            }
            if (hasSubtitle || !hasMedia) {
                updates.put("subtitleKey", dto.getSubtitleKey());
            }

            var updated = producer.sendAndReceive(VoiceoverRequest.Update.builder().id(id).updates(updates).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (updated.isSuccess()) {
                String oldPrimary = primaryKey(voiceover);
                if (hasMedia) {
                    String newPrimary = hasVideo ? dto.getVideoKey() : dto.getAudioKey();
                    String targetId = targetId(voiceover);
                    if (targetId != null) {
                        // the dub is remuxed into an HLS audio rendition and selectable in the player
                        packageAudio(targetId, newPrimary, String.valueOf(id),
                                voiceover.language(), voiceover.name());
                    }
                    deleteMedia(Objects.equals(oldPrimary, newPrimary) ? null : oldPrimary,
                            Objects.equals(voiceover.subtitleKey(), dto.getSubtitleKey())
                                    ? null : voiceover.subtitleKey());
                } else if (!Objects.equals(voiceover.subtitleKey(), dto.getSubtitleKey())) {
                    deleteMedia(null, voiceover.subtitleKey());
                }
            }
            return toResponse(updated);
        } catch (TimeoutException e) {
            LOGGER.error("Timeout for setVoiceoverMedia(" + id + ")", e);
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).build();
        } catch (Exception e) {
            LOGGER.error("Error for setVoiceoverMedia(" + id + ")", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    @Operation(summary = "Issue presigned S3 URLs to stream voiceover media and subtitles")
    @GetMapping("/{id}/stream-url")
    public ResponseEntity<?> getStreamUrls(@PathVariable Long id) {
        try {
            var current = producer.sendAndReceive(VoiceoverRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(current instanceof VideoResponse.VoiceoverSingle voiceover)) {
                return toResponse(current);
            }
            String primaryKey = primaryKey(voiceover);
            if (primaryKey == null) {
                return notFound(voiceover.requestId(), "Voiceover " + id + " has no uploaded media");
            }

            var media = mediaProducer.createDownloadUrls(primaryKey, voiceover.subtitleKey())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!media.isSuccess()) {
                return ResponseEntity.status(media.responseCode().getCode()).body(media);
            }

            var primary = primary(media);
            var subtitles = find(media, MediaResponse.MediaUrlType.SUBTITLE);
            return ResponseEntity.ok(new StreamUrls(
                    primary == null ? null : primary.url(),
                    subtitles == null ? null : subtitles.url(),
                    primary == null ? 0 : primary.expiresIn()));
        } catch (Exception e) {
            return mediaFailure("voiceoverStreamUrl(" + id + ")", e);
        }
    }

    private static String primaryKey(VideoResponse.VoiceoverSingle voiceover) {
        if (voiceover.videoKey() != null && !voiceover.videoKey().isBlank()) {
            return voiceover.videoKey();
        }
        return voiceover.audioKey() == null || voiceover.audioKey().isBlank() ? null : voiceover.audioKey();
    }

    /** Movie/episode the voiceover belongs to, namespaced the same way as HLS folders. */
    private static String targetId(VideoResponse.VoiceoverSingle voiceover) {
        if (voiceover.movieId() != null) {
            return "movie-" + voiceover.movieId();
        }
        return voiceover.episodeId() != null ? "episode-" + voiceover.episodeId() : null;
    }

    public record VoiceoverUploadUrls(String mediaType, String key, String uploadUrl,
                                      String contentType, String subtitlesKey, String subtitlesUploadUrl,
                                      long expiresIn) {
    }

    public record StreamUrls(String mediaUrl, String subtitlesUrl, long expiresIn) {
    }
}

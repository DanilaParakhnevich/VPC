package by.parakhnevich.gateway.controller.video;

import by.parakhnevich.common.dto.request.video.EpisodeRequest;
import by.parakhnevich.common.dto.response.media.MediaResponse;
import by.parakhnevich.common.dto.response.video.VideoResponse;
import by.parakhnevich.gateway.domain.dto.request.video.CreateEpisodeRequestDto;
import by.parakhnevich.gateway.domain.dto.request.video.RatingRequestDto;
import by.parakhnevich.gateway.domain.dto.request.video.VideoMediaRequestDto;
import by.parakhnevich.gateway.kafka.producer.MediaRequestProducer;
import by.parakhnevich.gateway.kafka.producer.VideoRequestProducer;
import by.parakhnevich.gateway.security.CurrentUserProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Created by agallochum on 2026-12-10
 */
@Tag(name = "Episodes", description = "Episodes, media uploads and per-episode ratings")
@RestController
@RequestMapping("/api/video/episodes")
public class EpisodeController extends BaseVideoController {

    public EpisodeController(VideoRequestProducer producer, ObjectMapper objectMapper,
                             MediaRequestProducer mediaProducer, CurrentUserProvider currentUser) {
        super(producer, objectMapper, mediaProducer, currentUser);
    }

    @Operation(summary = "Create episode")
    @PostMapping
    public ResponseEntity<? extends VideoResponse> create(@RequestBody CreateEpisodeRequestDto dto) {
        var req = EpisodeRequest.Create.builder()
                .seasonId(dto.getSeasonId())
                .number(dto.getNumber())
                .title(dto.getTitle())
                .description(dto.getDescription())
                .videoKey(dto.getVideoKey())
                .subtitleKey(dto.getSubtitleKey())
                .durationSeconds(dto.getDurationSeconds())
                .build();
        return execute("createEpisode", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Get episode by ID")
    @GetMapping("/{id}")
    public ResponseEntity<? extends VideoResponse> getById(@PathVariable Long id) {
        return execute("getEpisode(" + id + ")",
                () -> producer.sendAndReceive(EpisodeRequest.GetById.builder().id(id).build()));
    }

    @Operation(summary = "Get episodes page")
    @GetMapping({"", "/"})
    public ResponseEntity<? extends VideoResponse> getAll(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) Long seasonId,
            @RequestParam(required = false) Long seriesId,
            @RequestParam(required = false) String titleLike) {
        var req = EpisodeRequest.GetAll.builder()
                .page(page).size(size).seasonId(seasonId).seriesId(seriesId).titleLike(titleLike)
                .build();
        return execute("getAllEpisodes", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Update episode (partial)")
    @PutMapping("/{id}")
    public ResponseEntity<? extends VideoResponse> update(@PathVariable Long id,
                                                          @RequestBody Map<String, Object> updates) {
        var req = EpisodeRequest.Update.builder().id(id).updates(updates).build();
        return execute("updateEpisode(" + id + ")", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Delete episode", description = "Deletes the episode and its video/subtitles from S3")
    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable Long id) {
        try {
            var current = producer.sendAndReceive(EpisodeRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(current instanceof VideoResponse.EpisodeSingle episode)) {
                return toResponse(current);
            }
            var deleted = producer.sendAndReceive(EpisodeRequest.Delete.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (deleted.isSuccess()) {
                deleteMedia(episode.videoKey(), episode.subtitleKey());
            }
            return toResponse(deleted);
        } catch (Exception e) {
            return mediaFailure("deleteEpisode(" + id + ")", e);
        }
    }

    @Operation(summary = "Issue presigned S3 URLs to upload episode video and subtitles")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Upload URLs issued"),
            @ApiResponse(responseCode = "400", description = "contentType is not video/*", content = @Content),
            @ApiResponse(responseCode = "404", description = "Episode not found", content = @Content),
            @ApiResponse(responseCode = "504", description = "Service timeout", content = @Content)
    })
    @PostMapping("/{id}/upload-url")
    public ResponseEntity<?> getUploadUrls(
            @PathVariable Long id,
            @Parameter(description = "Video MIME type", example = "video/mp4")
            @RequestParam(defaultValue = "video/mp4") String contentType,
            @RequestParam(defaultValue = "false") boolean withSubtitles) {
        String normalized = contentType == null ? "" : contentType.split(";")[0].trim().toLowerCase();
        if (!normalized.startsWith("video/")) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "contentType must be a video/* MIME type"));
        }
        try {
            var current = producer.sendAndReceive(EpisodeRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(current instanceof VideoResponse.EpisodeSingle episode)) {
                return toResponse(current);
            }

            var media = mediaProducer.createVideoUploadUrls(id, normalized, withSubtitles)
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!media.isSuccess()) {
                return ResponseEntity.status(media.responseCode().getCode()).body(media);
            }

            var primary = primary(media);
            var subtitles = find(media, MediaResponse.MediaUrlType.SUBTITLE);
            return ResponseEntity.ok(new VideoUploadUrls(primary.key(), primary.url(), normalized,
                    subtitles == null ? null : subtitles.key(),
                    subtitles == null ? null : subtitles.url(),
                    primary.expiresIn()));
        } catch (Exception e) {
            return mediaFailure("episodeUploadUrl(" + id + ")", e);
        }
    }

    @Operation(summary = "Attach or replace episode media")
    @PutMapping("/{id}/media")
    public ResponseEntity<? extends VideoResponse> setMedia(@PathVariable Long id,
                                                            @RequestBody VideoMediaRequestDto dto) {
        try {
            var current = producer.sendAndReceive(EpisodeRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(current instanceof VideoResponse.EpisodeSingle episode)) {
                return toResponse(current);
            }
            if (dto.getVideoKey() == null || dto.getVideoKey().isBlank()) {
                return badRequest(episode.requestId(), "videoKey is required");
            }

            Map<String, Object> updates = new HashMap<>();
            updates.put("videoKey", dto.getVideoKey());
            updates.put("subtitleKey", dto.getSubtitleKey());
            Integer duration = dto.getDuration() != null
                    ? dto.getDuration()
                    : probeDuration(dto.getVideoKey());
            if (duration != null) {
                updates.put("durationSeconds", duration);
            }

            var updated = producer.sendAndReceive(EpisodeRequest.Update.builder().id(id).updates(updates).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (updated.isSuccess()) {
                deleteReplaced(episode.videoKey(), dto.getVideoKey(),
                        episode.subtitleKey(), dto.getSubtitleKey());
            }
            return toResponse(updated);
        } catch (TimeoutException e) {
            LOGGER.error("Timeout for setEpisodeMedia(" + id + ")", e);
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).build();
        } catch (Exception e) {
            LOGGER.error("Error for setEpisodeMedia(" + id + ")", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    @Operation(summary = "Issue presigned S3 URLs to stream episode video and subtitles")
    @GetMapping("/{id}/stream-url")
    public ResponseEntity<?> getStreamUrls(@PathVariable Long id) {
        try {
            var current = producer.sendAndReceive(EpisodeRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(current instanceof VideoResponse.EpisodeSingle episode)) {
                return toResponse(current);
            }
            if (episode.videoKey() == null || episode.videoKey().isBlank()) {
                return notFound(episode.requestId(), "Episode " + id + " has no uploaded video");
            }

            var media = mediaProducer.createDownloadUrls(episode.videoKey(), episode.subtitleKey())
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
            return mediaFailure("episodeStreamUrl(" + id + ")", e);
        }
    }

    @Operation(summary = "Rate an episode (1..10), upserts the caller's score")
    @PutMapping("/{id}/rating")
    public ResponseEntity<? extends VideoResponse> rate(@PathVariable Long id,
                                                        @RequestBody RatingRequestDto dto) {
        Long userId = currentUserIdOrNull();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        var req = EpisodeRequest.Rate.builder().episodeId(id).userId(userId).score(dto.getScore()).build();
        return execute("rateEpisode(" + id + ")", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Get the caller's rating and the episode average")
    @GetMapping("/{id}/rating")
    public ResponseEntity<? extends VideoResponse> getRating(@PathVariable Long id) {
        Long userId = currentUserIdOrNull();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        var req = EpisodeRequest.GetRating.builder().episodeId(id).userId(userId).build();
        return execute("getEpisodeRating(" + id + ")", () -> producer.sendAndReceive(req));
    }

    public record VideoUploadUrls(String videoKey, String videoUploadUrl, String videoContentType,
                                  String subtitlesKey, String subtitlesUploadUrl, long expiresIn) {
    }

    public record StreamUrls(String videoUrl, String subtitlesUrl, long expiresIn) {
    }
}

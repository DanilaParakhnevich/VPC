package by.parakhnevich.gateway.controller.video;

import by.parakhnevich.common.dto.request.video.SubtitleRequest;
import by.parakhnevich.common.dto.response.media.MediaResponse;
import by.parakhnevich.common.dto.response.video.VideoResponse;
import by.parakhnevich.gateway.domain.dto.request.video.CreateSubtitleRequestDto;
import by.parakhnevich.gateway.kafka.producer.MediaRequestProducer;
import by.parakhnevich.gateway.kafka.producer.VideoRequestProducer;
import by.parakhnevich.gateway.security.CurrentUserProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * Created by agallochum on 2026-12-10
 */
@Tag(name = "Subtitles", description = "Subtitle translations of a movie or an episode, independent of voiceovers")
@RestController
@RequestMapping("/api/video/subtitles")
public class SubtitleController extends BaseVideoController {

    public SubtitleController(VideoRequestProducer producer, ObjectMapper objectMapper,
                              MediaRequestProducer mediaProducer, CurrentUserProvider currentUser) {
        super(producer, objectMapper, mediaProducer, currentUser);
    }

    @Operation(summary = "Create subtitle", description = "Exactly one of movieId / episodeId is required")
    @PostMapping
    public ResponseEntity<? extends VideoResponse> create(@RequestBody CreateSubtitleRequestDto dto) {
        var req = SubtitleRequest.Create.builder()
                .movieId(dto.getMovieId())
                .episodeId(dto.getEpisodeId())
                .name(dto.getName())
                .language(dto.getLanguage())
                .subtitleKey(dto.getSubtitleKey())
                .build();
        return execute("createSubtitle", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Get subtitle by ID")
    @GetMapping("/{id}")
    public ResponseEntity<? extends VideoResponse> getById(@PathVariable Long id) {
        return execute("getSubtitle(" + id + ")",
                () -> producer.sendAndReceive(SubtitleRequest.GetById.builder().id(id).build()));
    }

    @Operation(summary = "List subtitles of a movie or an episode")
    @GetMapping({"", "/"})
    public ResponseEntity<? extends VideoResponse> getAll(@RequestParam(required = false) Long movieId,
                                                          @RequestParam(required = false) Long episodeId) {
        var req = SubtitleRequest.GetAll.builder().movieId(movieId).episodeId(episodeId).build();
        return execute("getSubtitles", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Update subtitle (partial)")
    @PutMapping("/{id}")
    public ResponseEntity<? extends VideoResponse> update(@PathVariable Long id,
                                                          @RequestBody Map<String, Object> updates) {
        var req = SubtitleRequest.Update.builder().id(id).updates(updates).build();
        return execute("updateSubtitle(" + id + ")", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Delete subtitle", description = "Deletes the subtitle record and its .vtt file from S3")
    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable Long id) {
        try {
            var current = producer.sendAndReceive(SubtitleRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(current instanceof VideoResponse.SubtitleSingle subtitle)) {
                return toResponse(current);
            }
            var deleted = producer.sendAndReceive(SubtitleRequest.Delete.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (deleted.isSuccess()) {
                deleteMedia(null, subtitle.subtitleKey());
            }
            return toResponse(deleted);
        } catch (Exception e) {
            return mediaFailure("deleteSubtitle(" + id + ")", e);
        }
    }

    @Operation(summary = "Issue a presigned S3 URL to upload a WebVTT file",
            description = "PUT the file to uploadUrl, then attach the returned key via PUT /{id}/media")
    @PostMapping("/{id}/upload-url")
    public ResponseEntity<?> getUploadUrl(@PathVariable Long id) {
        try {
            var current = producer.sendAndReceive(SubtitleRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(current instanceof VideoResponse.SubtitleSingle)) {
                return toResponse(current);
            }

            var media = mediaProducer.createSubtitleUploadUrl(id).get(brokerTimeout, TimeUnit.SECONDS);
            if (!media.isSuccess()) {
                return ResponseEntity.status(media.responseCode().getCode()).body(media);
            }
            var upload = find(media, MediaResponse.MediaUrlType.SUBTITLE);
            if (upload == null) {
                return ResponseEntity.internalServerError().build();
            }
            return ResponseEntity.ok(new SubtitleUploadUrl(upload.key(), upload.url(), upload.expiresIn()));
        } catch (Exception e) {
            return mediaFailure("subtitleUploadUrl(" + id + ")", e);
        }
    }

    @Operation(summary = "Attach or replace the subtitle .vtt file")
    @PutMapping("/{id}/media")
    public ResponseEntity<?> setMedia(@PathVariable Long id,
                                      @RequestBody Map<String, Object> body) {
        try {
            var current = producer.sendAndReceive(SubtitleRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(current instanceof VideoResponse.SubtitleSingle subtitle)) {
                return toResponse(current);
            }
            var key = body == null ? null : body.get("subtitleKey");
            if (key == null || String.valueOf(key).isBlank()) {
                return badRequest(subtitle.requestId(), "subtitleKey is required");
            }
            var newKey = String.valueOf(key);

            var updated = producer.sendAndReceive(SubtitleRequest.Update.builder().id(id)
                            .updates(Map.of("subtitleKey", newKey))
                            .build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (updated.isSuccess()) {
                deleteMedia(null, Objects.equals(subtitle.subtitleKey(), newKey) ? null : subtitle.subtitleKey());
            }
            return toResponse(updated);
        } catch (Exception e) {
            return mediaFailure("setSubtitleMedia(" + id + ")", e);
        }
    }

    public record SubtitleUploadUrl(String key, String uploadUrl, long expiresIn) {
    }
}

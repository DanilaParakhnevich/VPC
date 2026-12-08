package by.parakhnevich.gateway.controller.music;

import by.parakhnevich.common.dto.request.music.TrackRequest;
import by.parakhnevich.common.dto.response.media.MediaResponse;
import by.parakhnevich.common.dto.response.music.MusicResponse;
import by.parakhnevich.gateway.domain.dto.request.music.track.CreateTrackRequestDto;
import by.parakhnevich.gateway.domain.dto.request.music.track.UpdateTrackRequestDto;
import by.parakhnevich.gateway.kafka.producer.MediaRequestProducer;
import by.parakhnevich.gateway.kafka.producer.MusicRequestProducer;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Created by agallochum on 2026-09-25
 */
@Tag(name = "Tracks", description = "Track management operations")
@RestController
@RequestMapping("/api/tracks")
public class TrackController extends BaseMusicController {

    private final MediaRequestProducer mediaProducer;

    public TrackController(MusicRequestProducer producer, ObjectMapper objectMapper,
                           MediaRequestProducer mediaProducer) {
        super(producer, objectMapper);
        this.mediaProducer = mediaProducer;
    }

    @Operation(summary = "Create track")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Created",
                    content = @Content(schema = @Schema(implementation = MusicResponse.TrackSingle.class))),
            @ApiResponse(responseCode = "504", description = "Music-service timeout", content = @Content),
            @ApiResponse(responseCode = "500", description = "Internal error", content = @Content)
    })
    @PostMapping
    public ResponseEntity<? extends MusicResponse> create(@RequestBody CreateTrackRequestDto dto) {
        var req = TrackRequest.Create.builder()
                .title(dto.getTitle())
                .trackPathId(dto.getTrackPathId())
                .duration(dto.getDuration())
                .bandIds(dto.getBandIds())
                .collectionIds(dto.getCollectionIds())
                .genreIds(dto.getGenreIds())
                .build();
        return execute("createTrack", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Get track by ID")
    @GetMapping("/{id}")
    public ResponseEntity<? extends MusicResponse> getById(@PathVariable Long id) {
        var req = TrackRequest.GetById.builder().id(id).build();
        return execute("getTrack(" + id + ")", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Get tracks page")
    @GetMapping({"", "/"})
    public ResponseEntity<? extends MusicResponse> getAll(
            @Parameter(example = "0") @RequestParam(defaultValue = "0") int page,
            @Parameter(example = "20") @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String titleLike,
            @RequestParam(required = false) Long bandId,
            @RequestParam(required = false) Long genreId,
            @RequestParam(required = false) Long musicianId) {
        var req = TrackRequest.GetAll.builder()
                .page(page).size(size)
                .titleLike(titleLike)
                .bandId(bandId).genreId(genreId).musicianId(musicianId)
                .build();
        return execute("getAllTracks", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Update track (partial)")
    @PutMapping("/{id}")
    @SuppressWarnings("unchecked")
    public ResponseEntity<? extends MusicResponse> update(
            @PathVariable Long id,
            @RequestBody UpdateTrackRequestDto dto) {
        Map<String, Object> updates = objectMapper.convertValue(dto, Map.class);
        var req = TrackRequest.Update.builder().id(id).updates(updates).build();
        return execute("updateTrack(" + id + ")", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Issue presigned S3 URL to upload track audio and its subtitles")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Upload URLs issued"),
            @ApiResponse(responseCode = "404", description = "Track not found", content = @Content),
            @ApiResponse(responseCode = "504", description = "Service timeout", content = @Content),
            @ApiResponse(responseCode = "500", description = "Internal error", content = @Content)
    })
    @PostMapping("/{id}/upload-url")
    public ResponseEntity<?> getUploadUrls(
            @PathVariable Long id,
            @Parameter(description = "Audio MIME type", example = "audio/mpeg")
            @RequestParam(defaultValue = "audio/mpeg") String contentType) {
        try {
            var trackResponse = producer.sendAndReceive(TrackRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(trackResponse instanceof MusicResponse.TrackSingle)) {
                return toResponse(trackResponse);
            }

            var media = mediaProducer.createUploadUrls(id, contentType)
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!media.isSuccess()) {
                return ResponseEntity.status(media.responseCode().getCode()).body(media);
            }

            var audio = find(media, MediaResponse.MediaUrlType.AUDIO);
            var subtitles = find(media, MediaResponse.MediaUrlType.SUBTITLE);
            return ResponseEntity.ok(new UploadUrls(audio.key(), audio.url(), contentType,
                    subtitles.key(), subtitles.url(), audio.expiresIn()));
        } catch (Exception e) {
            return mediaFailure("uploadUrl(" + id + ")", e);
        }
    }

    @Operation(summary = "Issue presigned S3 URLs to stream track audio and subtitles",
            description = "S3 supports HTTP Range requests, so seeking/streaming works "
                    + "without proxying media through the gateway.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Stream URLs issued"),
            @ApiResponse(responseCode = "404", description = "Track or audio not found", content = @Content),
            @ApiResponse(responseCode = "504", description = "Service timeout", content = @Content),
            @ApiResponse(responseCode = "500", description = "Internal error", content = @Content)
    })
    @GetMapping("/{id}/stream-url")
    public ResponseEntity<?> getStreamUrls(@PathVariable Long id) {
        try {
            var trackResponse = producer.sendAndReceive(TrackRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(trackResponse instanceof MusicResponse.TrackSingle track)) {
                return toResponse(trackResponse);
            }
            if (track.trackPathId() == null || track.trackPathId().isBlank()) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(MusicResponse.ErrorResponse.builder()
                                .requestId(track.requestId())
                                .responseCode(MusicResponse.ResponseCode.NOT_FOUND)
                                .message("Track " + id + " has no uploaded audio")
                                .build());
            }

            var media = mediaProducer.createDownloadUrls(track.trackPathId(), track.subtitlePathId())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!media.isSuccess()) {
                return ResponseEntity.status(media.responseCode().getCode()).body(media);
            }

            var audio = find(media, MediaResponse.MediaUrlType.AUDIO);
            var subtitles = find(media, MediaResponse.MediaUrlType.SUBTITLE);
            return ResponseEntity.ok(new StreamUrls(
                    audio == null ? null : audio.url(),
                    subtitles == null ? null : subtitles.url(),
                    audio == null ? 0 : audio.expiresIn()));
        } catch (Exception e) {
            return mediaFailure("streamUrl(" + id + ")", e);
        }
    }

    private static MediaResponse.MediaUrl find(MediaResponse response, MediaResponse.MediaUrlType type) {
        return response.urls().stream()
                .filter(url -> url.type() == type)
                .findFirst()
                .orElse(null);
    }

    private ResponseEntity<?> mediaFailure(String operation, Exception e) {
        if (e instanceof TimeoutException) {
            LOGGER.error("Timeout for {}", operation, e);
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).build();
        }
        LOGGER.error("Error for {}", operation, e);
        return ResponseEntity.internalServerError().build();
    }

    public record UploadUrls(String audioKey, String audioUploadUrl, String audioContentType,
                             String subtitlesKey, String subtitlesUploadUrl, long expiresIn) {
    }

    public record StreamUrls(String audioUrl, String subtitlesUrl, long expiresIn) {
    }

    @Operation(summary = "Delete track", description = "Deletes the track and its audio/subtitles from S3")
    @DeleteMapping("/{id}")
    public ResponseEntity<? extends MusicResponse> delete(@PathVariable Long id) {
        try {
            var trackResponse = producer.sendAndReceive(TrackRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(trackResponse instanceof MusicResponse.TrackSingle track)) {
                return toResponse(trackResponse);
            }

            var deleted = producer.sendAndReceive(TrackRequest.Delete.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (deleted.isSuccess()) {
                deleteMedia(track.trackPathId(), track.subtitlePathId());
            }
            return toResponse(deleted);
        } catch (TimeoutException e) {
            LOGGER.error("Timeout for deleteTrack(" + id + ")", e);
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).build();
        } catch (Exception e) {
            LOGGER.error("Error for deleteTrack(" + id + ")", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    private void deleteMedia(String audioKey, String subtitleKey) {
        if ((audioKey == null || audioKey.isBlank()) && (subtitleKey == null || subtitleKey.isBlank())) {
            return;
        }
        try {
            mediaProducer.delete(audioKey, subtitleKey).get(brokerTimeout, TimeUnit.SECONDS);
        } catch (Exception e) {
            LOGGER.error("Failed to delete S3 objects audio=" + audioKey + ", subtitles=" + subtitleKey, e);
        }
    }
}

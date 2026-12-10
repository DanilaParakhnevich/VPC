package by.parakhnevich.gateway.controller.video;

import by.parakhnevich.common.dto.request.video.MovieRequest;
import by.parakhnevich.common.dto.response.media.MediaResponse;
import by.parakhnevich.common.dto.response.video.VideoResponse;
import by.parakhnevich.gateway.domain.dto.request.video.CreateMovieRequestDto;
import by.parakhnevich.gateway.domain.dto.request.video.RatingRequestDto;
import by.parakhnevich.gateway.domain.dto.request.video.VideoMediaRequestDto;
import by.parakhnevich.gateway.kafka.producer.MediaRequestProducer;
import by.parakhnevich.gateway.kafka.producer.VideoRequestProducer;
import by.parakhnevich.gateway.security.CurrentUserProvider;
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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Created by agallochum on 2026-12-10
 */
@Tag(name = "Movies", description = "Movie catalog, media uploads, poster generation and ratings")
@RestController
@RequestMapping("/api/video/movies")
public class MovieController extends BaseVideoController {

    public MovieController(VideoRequestProducer producer, ObjectMapper objectMapper,
                           MediaRequestProducer mediaProducer, CurrentUserProvider currentUser) {
        super(producer, objectMapper, mediaProducer, currentUser);
    }

    @Operation(summary = "Create movie")
    @PostMapping
    public ResponseEntity<? extends VideoResponse> create(@RequestBody CreateMovieRequestDto dto) {
        var req = MovieRequest.Create.builder()
                .title(dto.getTitle())
                .description(dto.getDescription())
                .releaseYear(dto.getReleaseYear())
                .posterUrl(dto.getPosterUrl())
                .backdropUrl(dto.getBackdropUrl())
                .videoKey(dto.getVideoKey())
                .subtitleKey(dto.getSubtitleKey())
                .durationSeconds(dto.getDurationSeconds())
                .build();
        return execute("createMovie", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Get movie by ID")
    @GetMapping("/{id}")
    public ResponseEntity<? extends VideoResponse> getById(@PathVariable Long id) {
        return execute("getMovie(" + id + ")",
                () -> producer.sendAndReceive(MovieRequest.GetById.builder().id(id).build()));
    }

    @Operation(summary = "Get movies page")
    @GetMapping({"", "/"})
    public ResponseEntity<? extends VideoResponse> getAll(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String titleLike,
            @RequestParam(required = false) Integer releaseYear) {
        var req = MovieRequest.GetAll.builder()
                .page(page).size(size).titleLike(titleLike).releaseYear(releaseYear)
                .build();
        return execute("getAllMovies", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Update movie (partial)")
    @PutMapping("/{id}")
    @SuppressWarnings("unchecked")
    public ResponseEntity<? extends VideoResponse> update(@PathVariable Long id,
                                                          @RequestBody Map<String, Object> updates) {
        var req = MovieRequest.Update.builder().id(id).updates(updates).build();
        return execute("updateMovie(" + id + ")", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Delete movie", description = "Deletes the movie and its video/subtitles from S3")
    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable Long id) {
        try {
            var current = producer.sendAndReceive(MovieRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(current instanceof VideoResponse.MovieSingle movie)) {
                return toResponse(current);
            }
            // rows cascade in the database, their S3 files must be collected beforehand
            List<String> subtitleKeys = subtitleKeys("movie", id);
            var deleted = producer.sendAndReceive(MovieRequest.Delete.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (deleted.isSuccess()) {
                deleteMedia(movie.videoKey(), movie.subtitleKey());
                subtitleKeys.forEach(key -> deleteMedia(null, key));
                deleteHls(hlsObjectId("movie", id));
            }
            return toResponse(deleted);
        } catch (Exception e) {
            return mediaFailure("deleteMovie(" + id + ")", e);
        }
    }

    @Operation(summary = "Issue presigned S3 URLs to upload movie video and subtitles")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Upload URLs issued"),
            @ApiResponse(responseCode = "400", description = "contentType is not video/*", content = @Content),
            @ApiResponse(responseCode = "404", description = "Movie not found", content = @Content),
            @ApiResponse(responseCode = "504", description = "Service timeout", content = @Content)
    })
    @PostMapping("/{id}/upload-url")
    public ResponseEntity<?> getUploadUrls(
            @PathVariable Long id,
            @Parameter(description = "Video MIME type", example = "video/mp4")
            @RequestParam(defaultValue = "video/mp4") String contentType,
            @Parameter(description = "Also issue a subtitle (.vtt) upload URL")
            @RequestParam(defaultValue = "false") boolean withSubtitles) {
        String normalized = contentType == null ? "" : contentType.split(";")[0].trim().toLowerCase();
        if (!normalized.startsWith("video/")) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "contentType must be a video/* MIME type"));
        }
        try {
            var current = producer.sendAndReceive(MovieRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(current instanceof VideoResponse.MovieSingle movie)) {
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
            return mediaFailure("movieUploadUrl(" + id + ")", e);
        }
    }

    @Operation(summary = "Attach or replace movie media")
    @PutMapping("/{id}/media")
    public ResponseEntity<? extends VideoResponse> setMedia(@PathVariable Long id,
                                                            @RequestBody VideoMediaRequestDto dto) {
        try {
            var current = producer.sendAndReceive(MovieRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(current instanceof VideoResponse.MovieSingle movie)) {
                return toResponse(current);
            }
            if (dto.getVideoKey() == null || dto.getVideoKey().isBlank()) {
                return badRequest(movie.requestId(), "videoKey is required");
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

            var updated = producer.sendAndReceive(MovieRequest.Update.builder().id(id).updates(updates).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (updated.isSuccess()) {
                packageVideo(hlsObjectId("movie", id), dto.getVideoKey());
                deleteReplaced(movie.videoKey(), dto.getVideoKey(),
                        movie.subtitleKey(), dto.getSubtitleKey());
            }
            return toResponse(updated);
        } catch (TimeoutException e) {
            LOGGER.error("Timeout for setMovieMedia(" + id + ")", e);
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).build();
        } catch (Exception e) {
            LOGGER.error("Error for setMovieMedia(" + id + ")", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    @Operation(summary = "Stream a movie",
            description = "Returns the HLS master playlist once packaging is READY, "
                    + "with the full list of voiceover subtitles. While packaging is still "
                    + "running it falls back to the originally uploaded file.")
    @GetMapping("/{id}/stream-url")
    public ResponseEntity<?> getStreamUrls(@PathVariable Long id) {
        try {
            var current = producer.sendAndReceive(MovieRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(current instanceof VideoResponse.MovieSingle movie)) {
                return toResponse(current);
            }

            var hls = hlsStatus(hlsObjectId("movie", id));
            String master = masterUrl(hls);
            List<SubtitleTrack> subtitles = subtitleTracks("movie", id);

            if (master != null) {
                return ResponseEntity.ok(new StreamUrls(null, null, master,
                        hls.hlsState(), subtitles, 0));
            }
            if (movie.videoKey() == null || movie.videoKey().isBlank()) {
                return notFound(movie.requestId(), "Movie " + id + " has no playable media yet");
            }

            var media = mediaProducer.createDownloadUrls(movie.videoKey(), movie.subtitleKey())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!media.isSuccess()) {
                return ResponseEntity.status(media.responseCode().getCode()).body(media);
            }

            var primary = primary(media);
            var subtitlesUrl = find(media, MediaResponse.MediaUrlType.SUBTITLE);
            return ResponseEntity.ok(new StreamUrls(
                    primary == null ? null : primary.url(),
                    subtitlesUrl == null ? null : subtitlesUrl.url(),
                    null,
                    hls.hlsState(),
                    subtitles,
                    primary == null ? 0 : primary.expiresIn()));
        } catch (Exception e) {
            return mediaFailure("movieStreamUrl(" + id + ")", e);
        }
    }

    @Operation(summary = "HLS packaging state",
            description = "NONE / PROCESSING / READY / FAILED, plus the public master playlist URL")
    @GetMapping("/{id}/hls-status")
    public ResponseEntity<?> getHlsStatus(@PathVariable Long id) {
        try {
            return ResponseEntity.ok(hlsStatusBody(hlsStatus(hlsObjectId("movie", id))));
        } catch (Exception e) {
            return mediaFailure("movieHlsStatus(" + id + ")", e);
        }
    }

    @Operation(summary = "Generate a poster from the uploaded video",
            description = "Extracts a frame with ffmpeg, stores a public JPEG and sets it as posterUrl")
    @PostMapping("/{id}/poster")
    public ResponseEntity<?> generatePoster(@PathVariable Long id) {
        try {
            var current = producer.sendAndReceive(MovieRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(current instanceof VideoResponse.MovieSingle movie)) {
                return toResponse(current);
            }

            // packaging extracts a poster before deleting the source, reuse it when present
            var storedPoster = find(hlsStatus(hlsObjectId("movie", id)),
                    MediaResponse.MediaUrlType.PHOTO);
            if (storedPoster != null) {
                String storedUrl = storedPoster.publicUrl() != null
                        ? storedPoster.publicUrl() : storedPoster.url();
                var updated = producer.sendAndReceive(MovieRequest.Update.builder()
                                .id(id)
                                .updates(Map.of("posterUrl", storedUrl))
                                .build())
                        .get(brokerTimeout, TimeUnit.SECONDS);
                return toResponse(updated);
            }
            if (movie.videoKey() == null || movie.videoKey().isBlank()) {
                return badRequest(movie.requestId(), "Movie " + id + " has no uploaded video");
            }

            var media = mediaProducer.processVideo(movie.videoKey()).get(mediaTimeout, TimeUnit.SECONDS);
            if (!media.isSuccess()) {
                return ResponseEntity.status(media.responseCode().getCode()).body(media);
            }
            var poster = find(media, MediaResponse.MediaUrlType.PHOTO);
            if (poster == null) {
                return ResponseEntity.internalServerError()
                        .body(Map.of("message", "media-service returned no poster"));
            }

            String posterUrl = poster.publicUrl() != null ? poster.publicUrl() : poster.url();
            var updated = producer.sendAndReceive(MovieRequest.Update.builder()
                            .id(id)
                            .updates(Map.of("posterUrl", posterUrl))
                            .build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            return toResponse(updated);
        } catch (Exception e) {
            return mediaFailure("moviePoster(" + id + ")", e);
        }
    }

    @Operation(summary = "Rate a movie (1..10), upserts the caller's score")
    @PutMapping("/{id}/rating")
    public ResponseEntity<? extends VideoResponse> rate(@PathVariable Long id,
                                                        @RequestBody RatingRequestDto dto) {
        Long userId = currentUserIdOrNull();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        var req = MovieRequest.Rate.builder().movieId(id).userId(userId).score(dto.getScore()).build();
        return execute("rateMovie(" + id + ")", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Get the caller's rating and the movie average")
    @GetMapping("/{id}/rating")
    public ResponseEntity<? extends VideoResponse> getRating(@PathVariable Long id) {
        Long userId = currentUserIdOrNull();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        var req = MovieRequest.GetRating.builder().movieId(id).userId(userId).build();
        return execute("getMovieRating(" + id + ")", () -> producer.sendAndReceive(req));
    }

    public record VideoUploadUrls(String videoKey, String videoUploadUrl, String videoContentType,
                                  String subtitlesKey, String subtitlesUploadUrl, long expiresIn) {
    }

    /**
     * masterUrl is null until HLS packaging finishes; then videoUrl/subtitlesUrl are null
     * and the player should use the HLS master (audio tracks are switched inside hls.js).
     */
    public record StreamUrls(String videoUrl, String subtitlesUrl, String masterUrl,
                             String hlsState, List<SubtitleTrack> subtitles, long expiresIn) {
    }
}

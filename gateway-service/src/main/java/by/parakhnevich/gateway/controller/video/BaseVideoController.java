package by.parakhnevich.gateway.controller.video;

import by.parakhnevich.common.dto.response.media.MediaResponse;
import by.parakhnevich.common.dto.response.video.VideoResponse;
import by.parakhnevich.gateway.kafka.producer.MediaRequestProducer;
import by.parakhnevich.gateway.kafka.producer.VideoRequestProducer;
import by.parakhnevich.gateway.security.CurrentUserProvider;
import by.parakhnevich.gateway.security.UserNotResolvedException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Created by agallochum on 2026-12-10
 */
public abstract class BaseVideoController {

    protected static final Logger LOGGER = LoggerFactory.getLogger(BaseVideoController.class);

    protected final VideoRequestProducer producer;
    protected final ObjectMapper objectMapper;
    protected final MediaRequestProducer mediaProducer;
    protected final CurrentUserProvider currentUser;

    @Value("${kafka.timeout:6}")
    protected long brokerTimeout = 6;

    /** Longer budget for ffprobe/ffmpeg work in media-service. */
    @Value("${kafka.media-timeout:45}")
    protected long mediaTimeout = 45;

    protected BaseVideoController(VideoRequestProducer producer, ObjectMapper objectMapper,
                                  MediaRequestProducer mediaProducer, CurrentUserProvider currentUser) {
        this.producer = producer;
        this.objectMapper = objectMapper;
        this.mediaProducer = mediaProducer;
        this.currentUser = currentUser;
    }

    protected ResponseEntity<? extends VideoResponse> execute(
            String operation, Callable<CompletableFuture<VideoResponse>> action) {
        try {
            return toResponse(action.call().get(brokerTimeout, TimeUnit.SECONDS));
        } catch (TimeoutException e) {
            LOGGER.error("Timeout for {}", operation, e);
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).build();
        } catch (Exception e) {
            LOGGER.error("Error for {}", operation, e);
            return ResponseEntity.internalServerError().build();
        }
    }

    protected ResponseEntity<? extends VideoResponse> toResponse(VideoResponse response) {
        return switch (response) {
            case VideoResponse.MovieSingle r -> ResponseEntity.status(r.responseCode().getCode()).body(r);
            case VideoResponse.SeriesSingle r -> ResponseEntity.status(r.responseCode().getCode()).body(r);
            case VideoResponse.SeasonSingle r -> ResponseEntity.status(r.responseCode().getCode()).body(r);
            case VideoResponse.EpisodeSingle r -> ResponseEntity.status(r.responseCode().getCode()).body(r);
            case VideoResponse.VoiceoverSingle r -> ResponseEntity.status(r.responseCode().getCode()).body(r);
            case VideoResponse.RatingSingle r -> ResponseEntity.status(r.responseCode().getCode()).body(r);
            case VideoResponse.Page r -> ResponseEntity.status(r.responseCode().getCode()).body(r);
            case VideoResponse.Deleted r -> ResponseEntity.status(r.responseCode().getCode()).body(r);
            case VideoResponse.ErrorResponse r -> ResponseEntity.status(r.responseCode().getCode()).body(r);
        };
    }

    protected ResponseEntity<? extends VideoResponse> notFound(String requestId, String message) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(VideoResponse.ErrorResponse.builder()
                        .requestId(requestId)
                        .responseCode(VideoResponse.ResponseCode.NOT_FOUND)
                        .message(message)
                        .build());
    }

    protected ResponseEntity<? extends VideoResponse> badRequest(String requestId, String message) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(VideoResponse.ErrorResponse.builder()
                        .requestId(requestId)
                        .responseCode(VideoResponse.ResponseCode.BAD_REQUEST)
                        .message(message)
                        .build());
    }

    protected Long currentUserIdOrNull() {
        try {
            return currentUser.getUserId();
        } catch (UserNotResolvedException e) {
            return null;
        }
    }

    protected static MediaResponse.MediaUrl find(MediaResponse response, MediaResponse.MediaUrlType type) {
        return response.urls().stream()
                .filter(url -> url.type() == type)
                .findFirst()
                .orElse(null);
    }

    protected static MediaResponse.MediaUrl primary(MediaResponse response) {
        var video = find(response, MediaResponse.MediaUrlType.VIDEO);
        return video != null ? video : find(response, MediaResponse.MediaUrlType.AUDIO);
    }

    protected Integer probeDuration(String key) {
        try {
            var media = mediaProducer.probeDuration(key).get(mediaTimeout, TimeUnit.SECONDS);
            return media.durationSeconds() == null ? null : media.durationSeconds().intValue();
        } catch (Exception e) {
            LOGGER.warn("Cannot detect duration for " + key, e);
            return null;
        }
    }

    protected void deleteMedia(String primaryKey, String subtitleKey) {
        if ((primaryKey == null || primaryKey.isBlank()) && (subtitleKey == null || subtitleKey.isBlank())) {
            return;
        }
        try {
            mediaProducer.delete(primaryKey, subtitleKey).get(brokerTimeout, TimeUnit.SECONDS);
        } catch (Exception e) {
            LOGGER.error("Failed to delete S3 objects primary=" + primaryKey
                    + ", subtitles=" + subtitleKey, e);
        }
    }

    protected void deleteReplaced(String oldKey, String newKey, String oldSubtitle, String newSubtitle) {
        deleteMedia(Objects.equals(oldKey, newKey) ? null : oldKey,
                Objects.equals(oldSubtitle, newSubtitle) ? null : oldSubtitle);
    }

    protected ResponseEntity<?> mediaFailure(String operation, Exception e) {
        if (e instanceof TimeoutException) {
            LOGGER.error("Timeout for {}", operation, e);
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).build();
        }
        LOGGER.error("Error for {}", operation, e);
        return ResponseEntity.internalServerError().build();
    }
}

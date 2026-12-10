package by.parakhnevich.gateway.controller.video;

import by.parakhnevich.common.dto.request.video.SubtitleRequest;
import by.parakhnevich.common.dto.request.video.VoiceoverRequest;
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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;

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
            case VideoResponse.SubtitleSingle r -> ResponseEntity.status(r.responseCode().getCode()).body(r);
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

    /** HLS folders are shared by movies and episodes, so ids are namespaced. */
    protected static String hlsObjectId(String kind, Long id) {
        return kind + "-" + id;
    }

    /** Fire-and-forget: media-service acknowledges immediately and transcodes in the background. */
    protected void packageVideo(String objectId, String sourceKey) {
        try {
            mediaProducer.packageVideo(objectId, sourceKey).get(brokerTimeout, TimeUnit.SECONDS);
        } catch (Exception e) {
            LOGGER.warn("Cannot start HLS packaging for " + objectId, e);
        }
    }

    /** Fire-and-forget dub extraction into an HLS audio rendition. */
    protected void packageAudio(String objectId, String sourceKey, String variantId,
                                String language, String title) {
        try {
            mediaProducer.packageAudio(objectId, sourceKey, variantId, language, title)
                    .get(brokerTimeout, TimeUnit.SECONDS);
        } catch (Exception e) {
            LOGGER.warn("Cannot start HLS dub packaging for " + objectId + "/" + variantId, e);
        }
    }

    protected void deleteHls(String objectId) {
        try {
            mediaProducer.deleteHls(objectId).get(brokerTimeout, TimeUnit.SECONDS);
        } catch (Exception e) {
            LOGGER.warn("Cannot delete HLS folder " + objectId, e);
        }
    }

    protected void deleteAudioTrack(String objectId, String variantId) {
        try {
            mediaProducer.deleteAudioTrack(objectId, variantId).get(brokerTimeout, TimeUnit.SECONDS);
        } catch (Exception e) {
            LOGGER.warn("Cannot delete HLS dub " + objectId + "/" + variantId, e);
        }
    }

    protected MediaResponse hlsStatus(String objectId) {
        try {
            return mediaProducer.hlsStatus(objectId).get(brokerTimeout, TimeUnit.SECONDS);
        } catch (Exception e) {
            LOGGER.warn("Cannot read HLS status for " + objectId, e);
            return MediaResponse.builder().urls(List.of()).hlsState("NONE").build();
        }
    }

    protected static String masterUrl(MediaResponse status) {
        var master = find(status, MediaResponse.MediaUrlType.HLS);
        if (master == null) {
            return null;
        }
        return master.publicUrl() != null ? master.publicUrl() : master.url();
    }

    /**
     * Signs every subtitle of a movie/episode so the player can offer translations:
     * dedicated subtitle records first, then legacy per-voiceover subtitles.
     */
    protected List<SubtitleTrack> subtitleTracks(String kind, Long id) {
        try {
            var subtitleQuery = "movie".equals(kind)
                    ? SubtitleRequest.GetAll.builder().movieId(id).build()
                    : SubtitleRequest.GetAll.builder().episodeId(id).build();
            var voiceoverQuery = "movie".equals(kind)
                    ? VoiceoverRequest.GetAll.builder().movieId(id).build()
                    : VoiceoverRequest.GetAll.builder().episodeId(id).build();

            var subtitleFuture = producer.sendAndReceive(subtitleQuery);
            var voiceoverFuture = producer.sendAndReceive(voiceoverQuery);
            var subtitlePage = awaitPage(subtitleFuture);
            var voiceoverPage = awaitPage(voiceoverFuture);

            Map<String, SubtitleTrack> seeds = new LinkedHashMap<>();
            if (subtitlePage != null) {
                for (var content : subtitlePage.content()) {
                    if (content instanceof VideoResponse.SubtitleSingle s
                            && s.subtitleKey() != null && !s.subtitleKey().isBlank()) {
                        seeds.putIfAbsent(s.subtitleKey(),
                                new SubtitleTrack(s.id(), s.name(), s.language(), null));
                    }
                }
            }
            if (voiceoverPage != null) {
                for (var content : voiceoverPage.content()) {
                    if (content instanceof VideoResponse.VoiceoverSingle v
                            && v.subtitleKey() != null && !v.subtitleKey().isBlank()) {
                        seeds.putIfAbsent(v.subtitleKey(),
                                new SubtitleTrack(v.id(), v.name(), v.language(), null));
                    }
                }
            }
            if (seeds.isEmpty()) {
                return List.of();
            }

            var media = mediaProducer.createDownloadUrls(null, List.copyOf(seeds.keySet()))
                    .get(mediaTimeout, TimeUnit.SECONDS);
            if (!media.isSuccess()) {
                return List.of();
            }
            Map<String, String> urlsByKey = media.urls().stream()
                    .filter(url -> url.type() == MediaResponse.MediaUrlType.SUBTITLE)
                    .collect(Collectors.toMap(MediaResponse.MediaUrl::key,
                            MediaResponse.MediaUrl::url, (first, second) -> first));

            List<SubtitleTrack> tracks = new ArrayList<>();
            seeds.forEach((key, seed) -> {
                String url = urlsByKey.get(key);
                if (url != null) {
                    tracks.add(new SubtitleTrack(seed.id(), seed.name(), seed.language(), url));
                }
            });
            return tracks;
        } catch (Exception e) {
            LOGGER.warn("Cannot collect subtitles for " + kind + " " + id, e);
            return List.of();
        }
    }

    /** Standalone subtitle .vtt keys of a movie/episode; collect them before deleting the parent. */
    protected List<String> subtitleKeys(String kind, Long id) {
        try {
            var query = "movie".equals(kind)
                    ? SubtitleRequest.GetAll.builder().movieId(id).build()
                    : SubtitleRequest.GetAll.builder().episodeId(id).build();
            var page = awaitPage(producer.sendAndReceive(query));
            if (page == null) {
                return List.of();
            }
            return page.content().stream()
                    .filter(VideoResponse.SubtitleSingle.class::isInstance)
                    .map(VideoResponse.SubtitleSingle.class::cast)
                    .map(VideoResponse.SubtitleSingle::subtitleKey)
                    .filter(key -> key != null && !key.isBlank())
                    .toList();
        } catch (Exception e) {
            LOGGER.warn("Cannot load subtitles for " + kind + " " + id, e);
            return List.of();
        }
    }

    private VideoResponse.Page awaitPage(CompletableFuture<VideoResponse> future) {
        try {
            return future.get(brokerTimeout, TimeUnit.SECONDS) instanceof VideoResponse.Page page ? page : null;
        } catch (Exception e) {
            LOGGER.warn("Cannot load subtitle/voiceover list", e);
            return null;
        }
    }

    protected static Map<String, Object> hlsStatusBody(MediaResponse status) {
        return Map.of(
                "state", status.hlsState() == null ? "NONE" : status.hlsState(),
                "masterUrl", masterUrl(status) == null ? "" : masterUrl(status),
                "message", status.message() == null ? "" : status.message());
    }

    /** {@code id} is the subtitle record id, or the voiceover id for legacy per-dub subtitles. */
    public record SubtitleTrack(Long id, String name, String language, String url) {
    }
}

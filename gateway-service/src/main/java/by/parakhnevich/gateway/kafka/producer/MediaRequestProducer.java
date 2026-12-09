package by.parakhnevich.gateway.kafka.producer;

import by.parakhnevich.common.dto.request.media.MediaRequest;
import by.parakhnevich.common.dto.response.media.MediaResponse;
import by.parakhnevich.gateway.kafka.RequestReplyClient;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;

/**
 * Created by agallochum on 2026-12-08
 */
@Service
public class MediaRequestProducer extends RequestReplyClient<MediaResponse> {

    /** Image/video processing and ffprobe can outlive the default request/reply timeout. */
    private static final long MEDIA_TIMEOUT_SECONDS = 60;

    public MediaRequestProducer(KafkaTemplate<String, String> kafkaTemplate, ObjectMapper objectMapper) {
        super(kafkaTemplate, objectMapper, "media-request", MediaResponse.class,
                MediaResponse::requestId,
                id -> MediaResponse.builder()
                        .requestId(id)
                        .responseCode(MediaResponse.ResponseCode.TIMEOUT)
                        .message("media-service did not respond")
                        .build(),
                MEDIA_TIMEOUT_SECONDS);
    }

    @KafkaListener(topics = "media-response")
    public void handleResponse(String payload) {
        complete(payload);
    }

    public CompletableFuture<MediaResponse> createUploadUrls(Long objectId, String contentType,
                                                             boolean withSubtitles)
            throws JsonProcessingException {
        return send(MediaRequest.builder()
                .operation(MediaRequest.Operation.CREATE_UPLOAD)
                .kind(contentType != null && contentType.toLowerCase().startsWith("video/")
                        ? MediaRequest.MediaKind.VIDEO
                        : MediaRequest.MediaKind.MUSIC)
                .objectId(String.valueOf(objectId))
                .contentType(contentType)
                .withSubtitles(withSubtitles)
                .build());
    }

    public CompletableFuture<MediaResponse> createPhotoUploadUrl(Long objectId, String contentType)
            throws JsonProcessingException {
        return send(MediaRequest.builder()
                .operation(MediaRequest.Operation.CREATE_UPLOAD)
                .kind(MediaRequest.MediaKind.PHOTO)
                .objectId(String.valueOf(objectId))
                .contentType(contentType)
                .build());
    }

    /** Video upload for movies/episodes: always uses the video/ key prefix. */
    public CompletableFuture<MediaResponse> createVideoUploadUrls(Long objectId, String contentType,
                                                                 boolean withSubtitles)
            throws JsonProcessingException {
        return send(MediaRequest.builder()
                .operation(MediaRequest.Operation.CREATE_UPLOAD)
                .kind(MediaRequest.MediaKind.VIDEO)
                .objectId(String.valueOf(objectId))
                .contentType(contentType)
                .withSubtitles(withSubtitles)
                .build());
    }

    /** Voiceovers may be a full video or an audio-only dub; audio uses the music/ prefix. */
    public CompletableFuture<MediaResponse> createVoiceoverUploadUrls(Long objectId, String contentType,
                                                                     boolean withSubtitles)
            throws JsonProcessingException {
        boolean video = contentType != null && contentType.toLowerCase().startsWith("video/");
        return send(MediaRequest.builder()
                .operation(MediaRequest.Operation.CREATE_UPLOAD)
                .kind(video ? MediaRequest.MediaKind.VIDEO : MediaRequest.MediaKind.MUSIC)
                .objectId(String.valueOf(objectId))
                .contentType(contentType)
                .withSubtitles(withSubtitles)
                .build());
    }

    public CompletableFuture<MediaResponse> processImage(String key) throws JsonProcessingException {
        return send(MediaRequest.builder()
                .operation(MediaRequest.Operation.PROCESS_IMAGE)
                .audioKey(key)
                .build());
    }

    public CompletableFuture<MediaResponse> processVideo(String key) throws JsonProcessingException {
        return send(MediaRequest.builder()
                .operation(MediaRequest.Operation.PROCESS_VIDEO)
                .audioKey(key)
                .build());
    }

    public CompletableFuture<MediaResponse> createDownloadUrls(String audioKey, String subtitleKey)
            throws JsonProcessingException {
        return send(MediaRequest.builder()
                .operation(MediaRequest.Operation.CREATE_DOWNLOAD)
                .audioKey(audioKey)
                .subtitleKey(subtitleKey)
                .build());
    }

    public CompletableFuture<MediaResponse> probeDuration(String audioKey)
            throws JsonProcessingException {
        return send(MediaRequest.builder()
                .operation(MediaRequest.Operation.PROBE)
                .audioKey(audioKey)
                .build());
    }

    public CompletableFuture<MediaResponse> delete(String audioKey, String subtitleKey)
            throws JsonProcessingException {
        return send(MediaRequest.builder()
                .operation(MediaRequest.Operation.DELETE)
                .audioKey(audioKey)
                .subtitleKey(subtitleKey)
                .build());
    }

    private CompletableFuture<MediaResponse> send(MediaRequest request) throws JsonProcessingException {
        return super.send(request.requestId(), request);
    }
}

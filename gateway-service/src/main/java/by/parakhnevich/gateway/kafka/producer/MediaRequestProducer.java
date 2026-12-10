package by.parakhnevich.gateway.kafka.producer;

import by.parakhnevich.common.dto.request.media.MediaRequest;
import by.parakhnevich.common.dto.response.media.MediaResponse;
import by.parakhnevich.gateway.kafka.RequestReplyClient;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Created by agallochum on 2026-12-08
 */
@Service
public class MediaRequestProducer extends RequestReplyClient<MediaResponse> {

    /** Image/video processing and ffprobe can outlive the default request/reply timeout. */
    private static final long MEDIA_TIMEOUT_SECONDS = 60;

    /** Copying a downloaded torrent (up to tens of GB) into S3 runs on the media request too. */
    private static final long IMPORT_TIMEOUT_SECONDS = 900;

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

    /** Presigns a .vtt upload for a standalone subtitle record. */
    public CompletableFuture<MediaResponse> createSubtitleUploadUrl(Long subtitleId)
            throws JsonProcessingException {
        return send(MediaRequest.builder()
                .operation(MediaRequest.Operation.CREATE_SUBTITLE_UPLOAD)
                .objectId(String.valueOf(subtitleId))
                .build());
    }

    public CompletableFuture<MediaResponse> processImage(String key, String preset)
            throws JsonProcessingException {
        return send(MediaRequest.builder()
                .operation(MediaRequest.Operation.PROCESS_IMAGE)
                .audioKey(key)
                .preset(preset)
                .build());
    }

    public CompletableFuture<MediaResponse> processVideo(String key) throws JsonProcessingException {
        return send(MediaRequest.builder()
                .operation(MediaRequest.Operation.PROCESS_VIDEO)
                .audioKey(key)
                .build());
    }

    /**
     * Copies a local torrent download into S3 and returns the new video/ key, so it can be
     * attached to a movie/episode like a normally uploaded file.
     */
    public CompletableFuture<MediaResponse> importVideoFile(String sourcePath) throws JsonProcessingException {
        var request = MediaRequest.builder()
                .operation(MediaRequest.Operation.IMPORT_VIDEO)
                .kind(MediaRequest.MediaKind.VIDEO)
                .sourcePath(sourcePath)
                .build();
        return super.send(request.requestId(), request, IMPORT_TIMEOUT_SECONDS);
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

    /** Asks media-service to convert the attached WAV/AIFF to FLAC and swap the track's key. */
    public CompletableFuture<MediaResponse> compressAudio(Long trackId, String audioKey)
            throws JsonProcessingException {
        return send(MediaRequest.builder()
                .operation(MediaRequest.Operation.COMPRESS_AUDIO)
                .objectId(String.valueOf(trackId))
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

    /** Starts background HLS packaging of the uploaded movie/episode video. */
    public CompletableFuture<MediaResponse> packageVideo(String objectId, String sourceKey)
            throws JsonProcessingException {
        return send(MediaRequest.builder()
                .operation(MediaRequest.Operation.PACKAGE_VIDEO)
                .objectId(objectId)
                .audioKey(sourceKey)
                .build());
    }

    /** Starts background ZIP packaging of a release with tagged audio files. */
    public CompletableFuture<MediaResponse> exportCollection(Long collectionId, String archiveName,
                                                             List<MediaRequest.ExportEntry> entries)
            throws JsonProcessingException {
        return send(MediaRequest.builder()
                .operation(MediaRequest.Operation.EXPORT_COLLECTION)
                .objectId(String.valueOf(collectionId))
                .archiveName(archiveName)
                .exportEntries(entries)
                .build());
    }

    public CompletableFuture<MediaResponse> exportStatus(Long collectionId) throws JsonProcessingException {
        return send(MediaRequest.builder()
                .operation(MediaRequest.Operation.EXPORT_STATUS)
                .objectId(String.valueOf(collectionId))
                .build());
    }

    /** Extracts a dub audio track into an HLS rendition of the given movie/episode. */
    public CompletableFuture<MediaResponse> packageAudio(String objectId, String sourceKey,
                                                         String variantId, String language, String title)
            throws JsonProcessingException {
        return send(MediaRequest.builder()
                .operation(MediaRequest.Operation.PACKAGE_AUDIO)
                .objectId(objectId)
                .audioKey(sourceKey)
                .variantId(variantId)
                .language(language)
                .title(title)
                .build());
    }

    public CompletableFuture<MediaResponse> hlsStatus(String objectId) throws JsonProcessingException {
        return send(MediaRequest.builder()
                .operation(MediaRequest.Operation.HLS_STATUS)
                .objectId(objectId)
                .build());
    }

    public CompletableFuture<MediaResponse> deleteHls(String objectId) throws JsonProcessingException {
        return send(MediaRequest.builder()
                .operation(MediaRequest.Operation.DELETE_HLS)
                .objectId(objectId)
                .build());
    }

    public CompletableFuture<MediaResponse> deleteAudioTrack(String objectId, String variantId)
            throws JsonProcessingException {
        return send(MediaRequest.builder()
                .operation(MediaRequest.Operation.DELETE_AUDIO)
                .objectId(objectId)
                .variantId(variantId)
                .build());
    }

    /** Signs the primary object (optional) plus every given subtitle key in one call. */
    public CompletableFuture<MediaResponse> createDownloadUrls(String audioKey, List<String> subtitleKeys)
            throws JsonProcessingException {
        return send(MediaRequest.builder()
                .operation(MediaRequest.Operation.CREATE_DOWNLOAD)
                .audioKey(audioKey)
                .subtitleKeys(subtitleKeys)
                .build());
    }

    private CompletableFuture<MediaResponse> send(MediaRequest request) throws JsonProcessingException {
        return super.send(request.requestId(), request);
    }
}

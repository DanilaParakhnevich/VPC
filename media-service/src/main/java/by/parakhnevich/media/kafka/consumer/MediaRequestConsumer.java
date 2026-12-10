package by.parakhnevich.media.kafka.consumer;

import by.parakhnevich.common.dto.request.media.MediaRequest;
import by.parakhnevich.common.dto.response.media.MediaResponse;
import by.parakhnevich.media.service.MediaStorageService;
import by.parakhnevich.media.service.exception.BadRequestException;
import by.parakhnevich.media.utils.CustomObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.reactive.messaging.Channel;
import org.eclipse.microprofile.reactive.messaging.Emitter;
import org.eclipse.microprofile.reactive.messaging.Incoming;
import org.jboss.logging.Logger;

import java.util.List;

/**
 * Created by agallochum on 2026-12-08
 */
@ApplicationScoped
public class MediaRequestConsumer {

    private static final Logger LOGGER = Logger.getLogger(MediaRequestConsumer.class);

    @Inject
    @Channel("media-response")
    Emitter<String> emitter;
    @Inject
    MediaStorageService storageService;
    @Inject
    CustomObjectMapper objectMapper;

    @Incoming("media-request")
    public void consume(String requestStr) {
        MediaRequest request = null;
        try {
            request = objectMapper.readValue(requestStr, MediaRequest.class);
            MediaResponse response = handle(request);

            LOGGER.infof("Sending response for request: %s", request.requestId());
            emitter.send(objectMapper.writeValueAsString(response.withRequestId(request.requestId())));
        } catch (BadRequestException e) {
            LOGGER.warn(e.getMessage());
            sendError(MediaResponse.ResponseCode.BAD_REQUEST, requestIdOf(request, requestStr), e.getMessage());
        } catch (JsonProcessingException e) {
            LOGGER.error("Failed to parse media request", e);
            sendError(MediaResponse.ResponseCode.BAD_REQUEST, requestIdOf(request, requestStr), e.getMessage());
        } catch (Exception e) {
            LOGGER.error("Unexpected error", e);
            sendError(MediaResponse.ResponseCode.BAD_REQUEST, requestIdOf(request, requestStr), e.getMessage());
        }
    }

    private MediaResponse handle(MediaRequest request) {
        return switch (request.operation()) {
            case CREATE_UPLOAD -> base().urls(storageService.createUploadUrls(request)).build();
            case CREATE_SUBTITLE_UPLOAD -> base().urls(storageService.createSubtitleUploadUrl(request)).build();
            case CREATE_DOWNLOAD -> base().urls(storageService.createDownloadUrls(request)).build();
            case DELETE -> {
                storageService.delete(request);
                yield base().build();
            }
            case PROBE -> base().durationSeconds(storageService.probeDuration(request.audioKey())).build();
            case PROCESS_IMAGE -> base()
                    .urls(storageService.processImage(request.audioKey(), request.preset())).build();
            case PROCESS_VIDEO -> base().urls(storageService.processVideo(request.audioKey())).build();
            case IMPORT_VIDEO -> storageService.importVideoFile(request);
            case COMPRESS_AUDIO -> storageService.compressAudio(request);
            case PACKAGE_VIDEO -> storageService.packageVideo(request);
            case PACKAGE_AUDIO -> storageService.packageAudio(request);
            case HLS_STATUS -> storageService.hlsStatus(request);
            case EXPORT_COLLECTION -> storageService.exportCollection(request);
            case EXPORT_STATUS -> storageService.exportStatus(request);
            case DELETE_HLS -> {
                storageService.deleteHls(request.objectId());
                yield base().build();
            }
            case DELETE_AUDIO -> {
                storageService.deleteAudioTrack(request.objectId(), request.variantId());
                yield base().build();
            }
        };
    }

    private static MediaResponse.MediaResponseBuilder base() {
        return MediaResponse.builder().urls(List.of());
    }

    private String requestIdOf(MediaRequest request, String raw) {
        return request != null ? request.requestId() : extractRequestId(raw);
    }

    private String extractRequestId(String raw) {
        try {
            var node = objectMapper.readTree(raw);
            var id = node == null ? null : node.get("requestId");
            return id != null && id.isTextual() ? id.asText() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private void sendError(MediaResponse.ResponseCode code, String requestId, String message) {
        if (requestId == null) {
            LOGGER.warnf("Cannot send error %s - no requestId in message", code);
            return;
        }
        try {
            emitter.send(objectMapper.writeValueAsString(MediaResponse.builder()
                    .requestId(requestId)
                    .responseCode(code)
                    .message(message)
                    .build()));
        } catch (JsonProcessingException e) {
            LOGGER.error("Failed to serialize error response", e);
        }
    }
}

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

            Long durationSeconds = null;
            var urls = switch (request.operation()) {
                case CREATE_UPLOAD -> storageService.createUploadUrls(request);
                case CREATE_DOWNLOAD -> storageService.createDownloadUrls(request);
                case DELETE -> {
                    storageService.delete(request);
                    yield java.util.List.<MediaResponse.MediaUrl>of();
                }
                case PROBE -> {
                    durationSeconds = storageService.probeDuration(request.audioKey());
                    yield java.util.List.<MediaResponse.MediaUrl>of();
                }
                case PROCESS_IMAGE -> storageService.processImage(request.audioKey());
                case PROCESS_VIDEO -> storageService.processVideo(request.audioKey());
            };

            LOGGER.infof("Sending response for request: %s", request.requestId());
            emitter.send(objectMapper.writeValueAsString(MediaResponse.builder()
                    .requestId(request.requestId())
                    .urls(urls)
                    .durationSeconds(durationSeconds)
                    .build()));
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

package by.parakhnevich.photo.kafka.consumer;

import by.parakhnevich.common.dto.request.photo.AlbumRequest;
import by.parakhnevich.common.dto.request.photo.PhotoItemRequest;
import by.parakhnevich.common.dto.request.photo.PhotoRequest;
import by.parakhnevich.common.dto.response.photo.PhotoResponse;
import by.parakhnevich.photo.service.AlbumService;
import by.parakhnevich.photo.service.PhotoLibraryService;
import by.parakhnevich.photo.service.exception.BadRequestException;
import by.parakhnevich.photo.service.exception.NotFoundException;
import by.parakhnevich.photo.utils.CustomObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.reactive.messaging.Channel;
import org.eclipse.microprofile.reactive.messaging.Emitter;
import org.eclipse.microprofile.reactive.messaging.Incoming;
import org.jboss.logging.Logger;

/**
 * Created by agallochum on 2026-12-10
 */
@ApplicationScoped
public class PhotoRequestConsumer {

    private static final Logger LOGGER = Logger.getLogger(PhotoRequestConsumer.class);

    @Inject
    @Channel("photo-response")
    Emitter<String> emitter;
    @Inject
    AlbumService albumService;
    @Inject
    PhotoLibraryService photoService;
    @Inject
    CustomObjectMapper objectMapper;

    @Incoming("photo-request")
    @Transactional
    public void consume(String requestStr) {
        PhotoRequest request = null;
        try {
            request = objectMapper.readValue(requestStr, PhotoRequest.class);

            PhotoResponse response = switch (request) {
                case AlbumRequest r -> switch (r) {
                    case AlbumRequest.Create c -> albumService.create(c);
                    case AlbumRequest.GetById g -> albumService.getById(g);
                    case AlbumRequest.GetAll g -> albumService.getAll(g);
                    case AlbumRequest.Update u -> albumService.update(u);
                    case AlbumRequest.Delete d -> albumService.delete(d);
                };
                case PhotoItemRequest r -> switch (r) {
                    case PhotoItemRequest.Create c -> photoService.create(c);
                    case PhotoItemRequest.GetById g -> photoService.getById(g);
                    case PhotoItemRequest.GetAll g -> photoService.getAll(g);
                    case PhotoItemRequest.Update u -> photoService.update(u);
                    case PhotoItemRequest.Delete d -> photoService.delete(d);
                };
            };

            LOGGER.infof("Sending response for request: %s", request.requestId());
            emitter.send(objectMapper.writeValueAsString(response));
        } catch (NotFoundException e) {
            LOGGER.warn(e.getMessage());
            sendError(PhotoResponse.ResponseCode.NOT_FOUND, requestIdOf(request, requestStr));
        } catch (BadRequestException e) {
            LOGGER.warn(e.getMessage());
            sendError(PhotoResponse.ResponseCode.BAD_REQUEST, requestIdOf(request, requestStr));
        } catch (JsonProcessingException e) {
            LOGGER.error("Failed to parse photo request", e);
            sendError(PhotoResponse.ResponseCode.BAD_REQUEST, requestIdOf(request, requestStr));
        } catch (Exception e) {
            LOGGER.error("Unexpected error", e);
            sendError(PhotoResponse.ResponseCode.BAD_REQUEST, requestIdOf(request, requestStr));
        }
    }

    private String requestIdOf(PhotoRequest request, String raw) {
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

    private void sendError(PhotoResponse.ResponseCode responseCode, String requestId) {
        if (requestId == null) {
            LOGGER.warnf("Cannot send error %s - no requestId in message", responseCode);
            return;
        }
        try {
            emitter.send(objectMapper.writeValueAsString(
                    PhotoResponse.ErrorResponse.builder()
                            .requestId(requestId)
                            .responseCode(responseCode)
                            .build()));
        } catch (JsonProcessingException e) {
            LOGGER.error("Failed to serialize error response", e);
        }
    }
}

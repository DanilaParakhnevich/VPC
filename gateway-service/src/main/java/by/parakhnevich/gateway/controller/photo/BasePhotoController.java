package by.parakhnevich.gateway.controller.photo;

import by.parakhnevich.common.dto.response.photo.PhotoResponse;
import by.parakhnevich.gateway.kafka.producer.PhotoRequestProducer;
import by.parakhnevich.gateway.security.CurrentUserProvider;
import by.parakhnevich.gateway.security.UserNotResolvedException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Created by agallochum on 2026-12-10
 */
public abstract class BasePhotoController {

    protected static final Logger LOGGER = LoggerFactory.getLogger(BasePhotoController.class);

    protected final PhotoRequestProducer producer;
    protected final ObjectMapper objectMapper;
    protected final CurrentUserProvider currentUser;

    @Value("${kafka.timeout:6}")
    protected long brokerTimeout = 6;

    /** Longer budget for ImageIO thumbnail work in media-service. */
    @Value("${kafka.media-timeout:45}")
    protected long mediaTimeout = 45;

    protected BasePhotoController(PhotoRequestProducer producer, ObjectMapper objectMapper,
                                  CurrentUserProvider currentUser) {
        this.producer = producer;
        this.objectMapper = objectMapper;
        this.currentUser = currentUser;
    }

    protected ResponseEntity<? extends PhotoResponse> execute(
            String operation, Callable<CompletableFuture<PhotoResponse>> action) {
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

    protected ResponseEntity<? extends PhotoResponse> toResponse(PhotoResponse response) {
        return switch (response) {
            case PhotoResponse.AlbumSingle r -> ResponseEntity.status(r.responseCode().getCode()).body(r);
            case PhotoResponse.PhotoSingle r -> ResponseEntity.status(r.responseCode().getCode()).body(r);
            case PhotoResponse.Page r -> ResponseEntity.status(r.responseCode().getCode()).body(r);
            case PhotoResponse.Deleted r -> ResponseEntity.status(r.responseCode().getCode()).body(r);
            case PhotoResponse.ErrorResponse r -> ResponseEntity.status(r.responseCode().getCode()).body(r);
        };
    }

    protected Long currentUserIdOrNull() {
        try {
            return currentUser.getUserId();
        } catch (UserNotResolvedException e) {
            return null;
        }
    }

    protected ResponseEntity<? extends PhotoResponse> notFound(String message) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(PhotoResponse.ErrorResponse.builder()
                        .responseCode(PhotoResponse.ResponseCode.NOT_FOUND)
                        .message(message)
                        .build());
    }

    protected ResponseEntity<? extends PhotoResponse> badRequest(String message) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(PhotoResponse.ErrorResponse.builder()
                        .responseCode(PhotoResponse.ResponseCode.BAD_REQUEST)
                        .message(message)
                        .build());
    }
}

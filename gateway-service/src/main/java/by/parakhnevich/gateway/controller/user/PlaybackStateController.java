package by.parakhnevich.gateway.controller.user;

import by.parakhnevich.common.dto.response.user.UserResponse;
import by.parakhnevich.gateway.domain.dto.request.user.SavePlaybackStateRequestDto;
import by.parakhnevich.gateway.kafka.producer.UserRequestProducer;
import by.parakhnevich.gateway.security.CurrentUserProvider;
import by.parakhnevich.gateway.security.UserNotResolvedException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Created by agallochum on 2026-12-09
 */
@Tag(name = "Playback state", description = "Cross-device playback sync")
@RestController
@RequestMapping("/api/me/playback-state")
public class PlaybackStateController {

    private static final Logger LOGGER = LoggerFactory.getLogger(PlaybackStateController.class);

    private final UserRequestProducer producer;
    private final CurrentUserProvider currentUser;

    @Value("${kafka.timeout:6}")
    private long brokerTimeout = 6;

    public PlaybackStateController(UserRequestProducer producer, CurrentUserProvider currentUser) {
        this.producer = producer;
        this.currentUser = currentUser;
    }

    @Operation(summary = "Get my playback state",
            description = "Empty state (trackId = null) when nothing was saved yet. "
                    + "Clients should restore queue/position from here on startup.")
    @GetMapping
    public ResponseEntity<? extends UserResponse> get() {
        return execute("getPlaybackState", userId ->
                producer.getPlaybackState(String.valueOf(userId)));
    }

    @Operation(summary = "Save my playback state",
            description = "Call periodically while playing and on pause/stop. Last write wins across devices.")
    @PutMapping
    public ResponseEntity<? extends UserResponse> save(@RequestBody SavePlaybackStateRequestDto dto) {
        return execute("savePlaybackState", userId -> producer.savePlaybackState(
                String.valueOf(userId),
                dto.getTrackId(),
                dto.getPositionMs(),
                dto.getQueue(),
                dto.getQueueIndex(),
                dto.getRepeatMode(),
                dto.getShuffle()));
    }

    private ResponseEntity<? extends UserResponse> execute(
            String operation, UserAction action) {
        try {
            Long userId = currentUser.getUserId();
            return toResponse(action.apply(userId).get(brokerTimeout, TimeUnit.SECONDS));
        } catch (UserNotResolvedException e) {
            LOGGER.warn("Cannot resolve current user for {}", operation, e);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        } catch (TimeoutException e) {
            LOGGER.error("Timeout for {}", operation, e);
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).build();
        } catch (Exception e) {
            LOGGER.error("Error for {}", operation, e);
            return ResponseEntity.internalServerError().build();
        }
    }

    @FunctionalInterface
    private interface UserAction {
        CompletableFuture<UserResponse> apply(Long userId) throws Exception;
    }

    private ResponseEntity<? extends UserResponse> toResponse(UserResponse response) {
        return switch (response) {
            case UserResponse.Single s -> ResponseEntity.status(s.responseCode().getCode()).body(s);
            case UserResponse.Page p -> ResponseEntity.status(p.responseCode().getCode()).body(p);
            case UserResponse.PlaybackStateSingle ps -> ResponseEntity.status(ps.responseCode().getCode()).body(ps);
            case UserResponse.ErrorResponse e -> ResponseEntity.status(e.responseCode().getCode()).body(e);
        };
    }
}

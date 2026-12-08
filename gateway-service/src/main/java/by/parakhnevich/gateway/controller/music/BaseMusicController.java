package by.parakhnevich.gateway.controller.music;

import by.parakhnevich.common.dto.response.music.MusicResponse;
import by.parakhnevich.gateway.kafka.producer.MusicRequestProducer;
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
 * Created by agallochum on 2026-09-25
 */
public abstract class BaseMusicController {

    protected static final Logger LOGGER = LoggerFactory.getLogger(BaseMusicController.class);

    protected final MusicRequestProducer producer;
    protected final ObjectMapper objectMapper;

    @Value("${kafka.timeout:6}")
    protected long brokerTimeout = 6;

    protected BaseMusicController(MusicRequestProducer producer, ObjectMapper objectMapper) {
        this.producer = producer;
        this.objectMapper = objectMapper;
    }

    protected ResponseEntity<? extends MusicResponse> execute(
            String operation, Callable<CompletableFuture<MusicResponse>> action) {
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

    protected ResponseEntity<? extends MusicResponse> toResponse(MusicResponse response) {
        return switch (response) {
            case MusicResponse.Deleted d -> ResponseEntity.status(d.responseCode().getCode()).body(d);
            case MusicResponse.Single s -> ResponseEntity.status(s.responseCode().getCode()).body(s);
            case MusicResponse.Page p -> ResponseEntity.status(p.responseCode().getCode()).body(p);
            case MusicResponse.ErrorResponse e -> ResponseEntity.status(e.responseCode().getCode()).body(e);
        };
    }
}

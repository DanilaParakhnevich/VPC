package by.parakhnevich.gateway.kafka.producer;

import by.parakhnevich.common.dto.request.photo.PhotoRequest;
import by.parakhnevich.common.dto.response.photo.PhotoResponse;
import by.parakhnevich.gateway.kafka.RequestReplyClient;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;

/**
 * Created by agallochum on 2026-12-10
 */
@Service
public class PhotoRequestProducer extends RequestReplyClient<PhotoResponse> {

    public PhotoRequestProducer(KafkaTemplate<String, String> kafkaTemplate, ObjectMapper objectMapper) {
        super(kafkaTemplate, objectMapper, "photo-request", PhotoResponse.class,
                PhotoResponse::requestId,
                id -> PhotoResponse.ErrorResponse.builder()
                        .requestId(id)
                        .responseCode(PhotoResponse.ResponseCode.TIMEOUT)
                        .message("photo-service did not respond")
                        .build());
    }

    @KafkaListener(topics = "photo-response")
    public void handleResponse(String payload) {
        complete(payload);
    }

    public CompletableFuture<PhotoResponse> sendAndReceive(PhotoRequest request)
            throws JsonProcessingException {
        return send(request.requestId(), request);
    }
}

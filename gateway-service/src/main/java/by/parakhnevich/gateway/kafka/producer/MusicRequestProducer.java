package by.parakhnevich.gateway.kafka.producer;

import by.parakhnevich.common.dto.request.music.MusicRequest;
import by.parakhnevich.common.dto.response.music.MusicResponse;
import by.parakhnevich.gateway.kafka.RequestReplyClient;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;

/**
 * Created by agallochum on 2026-09-25
 */
@Service
public class MusicRequestProducer extends RequestReplyClient<MusicResponse> {

    public MusicRequestProducer(KafkaTemplate<String, String> kafkaTemplate, ObjectMapper objectMapper) {
        super(kafkaTemplate, objectMapper, "music-request", MusicResponse.class,
                MusicResponse::requestId,
                id -> MusicResponse.ErrorResponse.builder()
                        .requestId(id)
                        .responseCode(MusicResponse.ResponseCode.TIMEOUT)
                        .message("music-service did not respond")
                        .build());
    }

    @KafkaListener(topics = "music-response")
    public void handleResponse(String payload) {
        complete(payload);
    }

    public CompletableFuture<MusicResponse> sendAndReceive(MusicRequest request)
            throws JsonProcessingException {
        return send(request.requestId(), request);
    }
}

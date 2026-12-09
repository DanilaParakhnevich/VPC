package by.parakhnevich.gateway.kafka.producer;

import by.parakhnevich.common.dto.request.video.VideoRequest;
import by.parakhnevich.common.dto.response.video.VideoResponse;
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
public class VideoRequestProducer extends RequestReplyClient<VideoResponse> {

    public VideoRequestProducer(KafkaTemplate<String, String> kafkaTemplate, ObjectMapper objectMapper) {
        super(kafkaTemplate, objectMapper, "video-request", VideoResponse.class,
                VideoResponse::requestId,
                id -> VideoResponse.ErrorResponse.builder()
                        .requestId(id)
                        .responseCode(VideoResponse.ResponseCode.TIMEOUT)
                        .message("video-service did not respond")
                        .build());
    }

    @KafkaListener(topics = "video-response")
    public void handleResponse(String payload) {
        complete(payload);
    }

    public CompletableFuture<VideoResponse> sendAndReceive(VideoRequest request)
            throws JsonProcessingException {
        return send(request.requestId(), request);
    }
}

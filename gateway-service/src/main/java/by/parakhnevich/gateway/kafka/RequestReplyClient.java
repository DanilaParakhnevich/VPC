package by.parakhnevich.gateway.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/**
 * Request/reply over Kafka: sends a JSON request and completes the returned future
 * when a response with the same requestId arrives (or a timeout error is generated).
 */
public abstract class RequestReplyClient<T> {

    private static final Logger LOGGER = LoggerFactory.getLogger(RequestReplyClient.class);
    private static final long DEFAULT_TIMEOUT_SECONDS = 5;

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final String topic;
    private final Class<T> responseType;
    private final Function<T, String> requestIdExtractor;
    private final Function<String, T> timeoutResponse;
    private final long timeoutSeconds;
    private final Map<String, CompletableFuture<T>> pendingRequests = new ConcurrentHashMap<>();
    private final ScheduledExecutorService timeoutScheduler = Executors.newSingleThreadScheduledExecutor();

    protected RequestReplyClient(KafkaTemplate<String, String> kafkaTemplate,
                                 ObjectMapper objectMapper,
                                 String topic,
                                 Class<T> responseType,
                                 Function<T, String> requestIdExtractor,
                                 Function<String, T> timeoutResponse) {
        this(kafkaTemplate, objectMapper, topic, responseType, requestIdExtractor, timeoutResponse,
                DEFAULT_TIMEOUT_SECONDS);
    }

    protected RequestReplyClient(KafkaTemplate<String, String> kafkaTemplate,
                                 ObjectMapper objectMapper,
                                 String topic,
                                 Class<T> responseType,
                                 Function<T, String> requestIdExtractor,
                                 Function<String, T> timeoutResponse,
                                 long timeoutSeconds) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.topic = topic;
        this.responseType = responseType;
        this.requestIdExtractor = requestIdExtractor;
        this.timeoutResponse = timeoutResponse;
        this.timeoutSeconds = timeoutSeconds;
    }

    protected CompletableFuture<T> send(String requestId, Object request) throws JsonProcessingException {
        return send(requestId, request, timeoutSeconds);
    }

    /** Per-request override for work that can outlive the client default (e.g. large copies). */
    protected CompletableFuture<T> send(String requestId, Object request, long timeoutSeconds)
            throws JsonProcessingException {
        var future = new CompletableFuture<T>();
        pendingRequests.put(requestId, future);

        timeoutScheduler.schedule(() -> {
            var pending = pendingRequests.remove(requestId);
            if (pending != null) {
                LOGGER.warn("Request timeout: {}", requestId);
                pending.complete(timeoutResponse.apply(requestId));
            }
        }, timeoutSeconds, TimeUnit.SECONDS);

        kafkaTemplate.send(topic, requestId, objectMapper.writeValueAsString(request))
                .whenComplete((result, e) -> {
                    if (e != null) {
                        LOGGER.error("Failed to send Kafka message: {}", requestId, e);
                        var pending = pendingRequests.remove(requestId);
                        if (pending != null) {
                            pending.completeExceptionally(e);
                        }
                    }
                });

        return future;
    }

    public void complete(String payload) {
        try {
            var response = objectMapper.readValue(payload, responseType);
            var requestId = requestIdExtractor.apply(response);
            var future = pendingRequests.remove(requestId);
            if (future != null) {
                future.complete(response);
            } else {
                LOGGER.warn("No pending request found for response: {}", requestId);
            }
        } catch (JsonProcessingException e) {
            LOGGER.error("Failed to parse response: {}", e.getMessage(), e);
        }
    }
}

package by.parakhnevich.gateway.kafka.producer;

import by.parakhnevich.common.dto.request.user.UserRequest;
import by.parakhnevich.common.dto.response.user.UserResponse;
import by.parakhnevich.gateway.kafka.RequestReplyClient;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Created by agallochum on 2026-05-15
 */
@Service
public class UserRequestProducer extends RequestReplyClient<UserResponse> {

    public UserRequestProducer(KafkaTemplate<String, String> kafkaTemplate, ObjectMapper objectMapper) {
        super(kafkaTemplate, objectMapper, "users-request", UserResponse.class,
                UserResponse::requestId,
                id -> UserResponse.ErrorResponse.builder()
                        .requestId(id)
                        .responseCode(UserResponse.ResponseCode.TIMEOUT)
                        .message("user-service did not respond")
                        .build());
    }

    @KafkaListener(topics = "users-response")
    public void handleResponse(String payload) {
        complete(payload);
    }

    public CompletableFuture<UserResponse> register(String email, String username, String password)
            throws JsonProcessingException {
        return send(UserRequest.Register.builder()
                .email(email)
                .username(username)
                .password(password)
                .build());
    }

    public CompletableFuture<UserResponse> authenticate(String username, String password)
            throws JsonProcessingException {
        return send(UserRequest.Authenticate.builder()
                .username(username)
                .password(password)
                .build());
    }

    public CompletableFuture<UserResponse> getUserById(Long id) throws JsonProcessingException {
        return send(UserRequest.GetById.builder()
                .userId(String.valueOf(id))
                .build());
    }

    public CompletableFuture<UserResponse> getUserByUsername(String username)
            throws JsonProcessingException {
        return send(UserRequest.GetByUsername.builder()
                .username(username)
                .build());
    }

    public CompletableFuture<UserResponse> getAllUsers(int page, int size,
                                                       String emailLike, String usernameLike)
            throws JsonProcessingException {
        return send(UserRequest.GetAll.builder()
                .page(page)
                .size(size)
                .emailLike(emailLike)
                .usernameLike(usernameLike)
                .build());
    }

    public CompletableFuture<UserResponse> updateUser(Long userId, Map<String, Object> updates)
            throws JsonProcessingException {
        return send(UserRequest.Update.builder()
                .userId(String.valueOf(userId))
                .updates(updates)
                .build());
    }

    private CompletableFuture<UserResponse> send(UserRequest request) throws JsonProcessingException {
        return super.send(request.requestId(), request);
    }
}

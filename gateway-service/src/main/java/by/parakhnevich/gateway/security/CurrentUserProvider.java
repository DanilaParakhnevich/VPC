package by.parakhnevich.gateway.security;

import by.parakhnevich.common.dto.response.user.UserResponse;
import by.parakhnevich.gateway.kafka.producer.UserRequestProducer;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * Resolves the numeric user id of the JWT-authenticated caller.
 * JWT subject is the username, so the gateway asks user-service for the id.
 */
@Component
@RequiredArgsConstructor
public class CurrentUserProvider {

    private final UserRequestProducer userRequestProducer;

    @Value("${kafka.timeout:6}")
    private long brokerTimeout = 6;

    public Long getUserId() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication.getName() == null) {
            throw new UserNotResolvedException();
        }
        try {
            UserResponse response = userRequestProducer.getUserByUsername(authentication.getName())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (response instanceof UserResponse.Single single && single.userId() != null) {
                return Long.parseLong(single.userId());
            }
            throw new UserNotResolvedException();
        } catch (UserNotResolvedException e) {
            throw e;
        } catch (Exception e) {
            throw new UserNotResolvedException(e);
        }
    }
}

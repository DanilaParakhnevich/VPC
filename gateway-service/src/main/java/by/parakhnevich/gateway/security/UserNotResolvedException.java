package by.parakhnevich.gateway.security;

/**
 * Created by agallochum on 2026-12-09
 */
public class UserNotResolvedException extends RuntimeException {

    public UserNotResolvedException() {
        super("Authenticated user could not be resolved");
    }

    public UserNotResolvedException(Throwable cause) {
        super("Authenticated user could not be resolved", cause);
    }
}

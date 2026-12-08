package by.parakhnevich.media.service.exception;

/**
 * Created by agallochum on 2026-12-08
 */
public class BadRequestException extends RuntimeException {
    public BadRequestException(String message) {
        super(message);
    }
}

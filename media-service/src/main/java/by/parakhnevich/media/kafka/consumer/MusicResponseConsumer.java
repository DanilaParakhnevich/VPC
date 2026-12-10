package by.parakhnevich.media.kafka.consumer;

import by.parakhnevich.media.service.MediaStorageService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.reactive.messaging.Incoming;

/**
 * Correlates replies to the track updates media-service sends after a FLAC conversion.
 */
@ApplicationScoped
public class MusicResponseConsumer {

    @Inject
    MediaStorageService storageService;

    @Incoming("music-response")
    public void consume(String payload) {
        storageService.onMusicResponse(payload);
    }
}

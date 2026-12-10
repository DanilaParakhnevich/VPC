package by.parakhnevich.gateway.controller.media;

import by.parakhnevich.common.dto.response.media.MediaResponse;
import by.parakhnevich.gateway.kafka.producer.MediaRequestProducer;
import by.parakhnevich.gateway.security.CurrentUserProvider;
import by.parakhnevich.gateway.security.UserNotResolvedException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Created by agallochum on 2026-12-09
 */
@Tag(name = "Media", description = "Image uploads for avatars, bands, musicians, playlists and collections")
@RestController
@RequestMapping("/api/media")
public class MediaController {

    private static final Logger LOGGER = LoggerFactory.getLogger(MediaController.class);

    private final MediaRequestProducer mediaProducer;
    private final CurrentUserProvider currentUser;

    @Value("${kafka.timeout:6}")
    private long brokerTimeout = 6;

    /** Longer budget for ImageIO/ffmpeg processing in media-service. */
    @Value("${kafka.media-timeout:45}")
    private long mediaTimeout = 45;

    public MediaController(MediaRequestProducer mediaProducer, CurrentUserProvider currentUser) {
        this.mediaProducer = mediaProducer;
        this.currentUser = currentUser;
    }

    @Operation(summary = "Issue presigned S3 URL to upload an image",
            description = "PUT the file to uploadUrl with the same Content-Type, then store publicUrl "
                    + "in avatarUrl/imageUrl of the target entity. publicUrl is permanent and anonymously readable.")
    @PostMapping("/photos/upload-url")
    public ResponseEntity<?> photoUploadUrl(
            @Parameter(description = "Image MIME type", example = "image/jpeg")
            @RequestParam(defaultValue = "image/jpeg") String contentType) {
        String normalized = contentType == null ? "" : contentType.split(";")[0].trim().toLowerCase();
        if (!normalized.startsWith("image/")) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "contentType must be an image/* MIME type"));
        }

        Long userId;
        try {
            userId = currentUser.getUserId();
        } catch (UserNotResolvedException e) {
            LOGGER.warn("Cannot resolve current user for photoUploadUrl", e);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        try {
            var media = mediaProducer.createPhotoUploadUrl(userId, normalized)
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!media.isSuccess()) {
                return ResponseEntity.status(media.responseCode().getCode()).body(media);
            }
            var photo = media.urls().stream()
                    .filter(url -> url.type() == MediaResponse.MediaUrlType.PHOTO)
                    .findFirst()
                    .orElse(null);
            if (photo == null) {
                LOGGER.error("media-service returned no photo URL for user {}", userId);
                return ResponseEntity.internalServerError()
                        .body(Map.of("message", "media-service returned no upload URL"));
            }
            return ResponseEntity.ok(new PhotoUploadUrl(photo.key(), photo.url(), photo.publicUrl(),
                    normalized, photo.expiresIn()));
        } catch (TimeoutException e) {
            LOGGER.error("Timeout for photoUploadUrl", e);
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).build();
        } catch (Exception e) {
            LOGGER.error("Error for photoUploadUrl", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    @Operation(summary = "Build a square 640px JPEG preview from an uploaded image",
            description = "Shortcut for preset=thumb. Stores the preview as a public object "
                    + "and returns its permanent publicUrl")
    @PostMapping("/thumbnails")
    public ResponseEntity<?> thumbnail(@RequestParam String key) {
        return processImage(key, "thumb", false);
    }

    @Operation(summary = "Resize and compress an uploaded image to a preset",
            description = "Presets: avatar 512x512, cover 1024x1024, poster 600x900, "
                    + "backdrop 1600x900, thumb 640x640 (center-cropped) and photo max 2048px "
                    + "(full frame). Set deleteSource=true to remove the upload after processing.")
    @PostMapping("/images/process")
    public ResponseEntity<?> processImage(
            @Parameter(description = "S3 key returned by the upload-url endpoint") @RequestParam String key,
            @Parameter(description = "avatar, cover, poster, backdrop, thumb or photo")
            @RequestParam(defaultValue = "photo") String preset,
            @Parameter(description = "Delete the uploaded original once processing succeeds")
            @RequestParam(defaultValue = "false") boolean deleteSource) {
        if (key == null || key.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("message", "key is required"));
        }
        try {
            var media = mediaProducer.processImage(key, preset)
                    .get(mediaTimeout, TimeUnit.SECONDS);
            if (!media.isSuccess()) {
                return ResponseEntity.status(media.responseCode().getCode()).body(media);
            }
            var processed = media.urls().stream()
                    .filter(url -> url.type() == MediaResponse.MediaUrlType.PHOTO)
                    .findFirst()
                    .orElse(null);
            if (processed == null) {
                LOGGER.error("media-service returned no URL for image preset {}", preset);
                return ResponseEntity.internalServerError()
                        .body(Map.of("message", "media-service returned no processed image"));
            }
            if (deleteSource && !key.equals(processed.key())) {
                mediaProducer.delete(key, null).whenComplete((deleted, error) -> {
                    if (error != null) {
                        LOGGER.warn("Cannot delete source image {}", key, error);
                    }
                });
            }
            return ResponseEntity.ok(new ProcessedImage(processed.key(), processed.url(),
                    processed.publicUrl(), processed.expiresIn(),
                    processed.width(), processed.height()));
        } catch (TimeoutException e) {
            LOGGER.error("Timeout for image preset {}", preset, e);
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).build();
        } catch (Exception e) {
            LOGGER.error("Error for image preset {}", preset, e);
            return ResponseEntity.internalServerError().build();
        }
    }

    @Operation(summary = "Extract a JPEG poster frame from an uploaded video",
            description = "Uses ffmpeg, stores the poster as a public object and returns its permanent publicUrl")
    @PostMapping("/posters")
    public ResponseEntity<?> poster(@RequestParam String key) {
        if (key == null || key.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("message", "key is required"));
        }
        try {
            var media = mediaProducer.processVideo(key).get(mediaTimeout, TimeUnit.SECONDS);
            if (!media.isSuccess()) {
                return ResponseEntity.status(media.responseCode().getCode()).body(media);
            }
            var processed = media.urls().stream()
                    .filter(url -> url.type() == MediaResponse.MediaUrlType.PHOTO)
                    .findFirst()
                    .orElse(null);
            if (processed == null) {
                LOGGER.error("media-service returned no URL for poster");
                return ResponseEntity.internalServerError()
                        .body(Map.of("message", "media-service returned no poster"));
            }
            return ResponseEntity.ok(new ProcessedImage(processed.key(), processed.url(),
                    processed.publicUrl(), processed.expiresIn(),
                    processed.width(), processed.height()));
        } catch (TimeoutException e) {
            LOGGER.error("Timeout for poster", e);
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).build();
        } catch (Exception e) {
            LOGGER.error("Error for poster", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    public record PhotoUploadUrl(String key, String uploadUrl, String publicUrl,
                                 String contentType, long expiresIn) {
    }

    public record ProcessedImage(String key, String url, String publicUrl, long expiresIn,
                                 Integer width, Integer height) {
    }
}

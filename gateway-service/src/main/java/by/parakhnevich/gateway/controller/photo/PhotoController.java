package by.parakhnevich.gateway.controller.photo;

import by.parakhnevich.common.dto.request.photo.PhotoItemRequest;
import by.parakhnevich.common.dto.response.media.MediaResponse;
import by.parakhnevich.common.dto.response.photo.PhotoResponse;
import by.parakhnevich.gateway.domain.dto.request.photo.CreatePhotoRequestDto;
import by.parakhnevich.gateway.kafka.producer.MediaRequestProducer;
import by.parakhnevich.gateway.kafka.producer.PhotoRequestProducer;
import by.parakhnevich.gateway.security.CurrentUserProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * Created by agallochum on 2026-12-10
 */
@Tag(name = "Photos", description = "User-owned photos with automatic thumbnail generation")
@RestController
@RequestMapping("/api/photo/photos")
public class PhotoController extends BasePhotoController {

    private final MediaRequestProducer mediaProducer;

    public PhotoController(PhotoRequestProducer producer, ObjectMapper objectMapper,
                           CurrentUserProvider currentUser, MediaRequestProducer mediaProducer) {
        super(producer, objectMapper, currentUser);
        this.mediaProducer = mediaProducer;
    }

    @Operation(summary = "Issue presigned S3 URL to upload a photo image",
            description = "PUT the file to uploadUrl with the same Content-Type, then create the photo "
                    + "with the returned key and publicUrl")
    @PostMapping("/upload-url")
    public ResponseEntity<?> uploadUrl(
            @Parameter(description = "Image MIME type", example = "image/jpeg")
            @RequestParam(defaultValue = "image/jpeg") String contentType) {
        String normalized = contentType == null ? "" : contentType.split(";")[0].trim().toLowerCase();
        if (!normalized.startsWith("image/")) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "contentType must be an image/* MIME type"));
        }
        Long userId = currentUserIdOrNull();
        if (userId == null) {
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
                return ResponseEntity.internalServerError()
                        .body(Map.of("message", "media-service returned no upload URL"));
            }
            return ResponseEntity.ok(new PhotoUploadUrl(photo.key(), photo.url(), photo.publicUrl(),
                    normalized, photo.expiresIn()));
        } catch (Exception e) {
            LOGGER.error("Error for photoUploadUrl", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    @Operation(summary = "Create photo for the current user",
            description = "When imageKey is provided, the image is recompressed to max 2048px, the "
                    + "original upload is deleted, and a square 640px preview is generated unless "
                    + "thumbnailUrl is supplied")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Created"),
            @ApiResponse(responseCode = "400", description = "imageUrl is missing", content = @Content),
            @ApiResponse(responseCode = "401", description = "Unauthenticated", content = @Content)
    })
    @PostMapping
    public ResponseEntity<? extends PhotoResponse> create(@RequestBody CreatePhotoRequestDto dto) {
        Long ownerId = currentUserIdOrNull();
        if (ownerId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (dto.getImageUrl() == null || dto.getImageUrl().isBlank()) {
            return badRequest("imageUrl is required");
        }

        String imageKey = dto.getImageKey();
        String imageUrl = dto.getImageUrl();
        Integer width = dto.getWidth();
        Integer height = dto.getHeight();
        String thumbnailUrl = dto.getThumbnailUrl();

        // Gallery uploads are re-encoded server-side, so huge originals never reach the
        // lightbox and the stored key always points at the compressed copy.
        String originalKey = imageKey;
        var main = processImage(imageKey, "photo");
        if (main != null) {
            imageKey = main.key();
            imageUrl = main.publicUrl() != null ? main.publicUrl() : main.url();
            width = main.width() != null ? main.width() : width;
            height = main.height() != null ? main.height() : height;
        }

        if ((thumbnailUrl == null || thumbnailUrl.isBlank())
                && imageKey != null && !imageKey.isBlank()) {
            thumbnailUrl = generateThumbnail(imageKey);
        }
        if (main != null && originalKey != null && !originalKey.equals(imageKey)) {
            deleteMedia(originalKey);
        }

        var req = PhotoItemRequest.Create.builder()
                .ownerId(ownerId)
                .albumId(dto.getAlbumId())
                .title(dto.getTitle())
                .description(dto.getDescription())
                .imageKey(imageKey)
                .imageUrl(imageUrl)
                .thumbnailUrl(thumbnailUrl)
                .width(width)
                .height(height)
                .takenAt(dto.getTakenAt())
                .build();
        return execute("createPhoto", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Get photo by ID")
    @GetMapping("/{id}")
    public ResponseEntity<? extends PhotoResponse> getById(@PathVariable Long id) {
        return execute("getPhoto(" + id + ")",
                () -> producer.sendAndReceive(PhotoItemRequest.GetById.builder().id(id).build()));
    }

    @Operation(summary = "List photos", description = "Defaults to photos of the current user")
    @GetMapping({"", "/"})
    public ResponseEntity<? extends PhotoResponse> getAll(
            @RequestParam(required = false) Long ownerId,
            @RequestParam(required = false) Long albumId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String titleLike) {
        Long resolved = ownerId != null ? ownerId : currentUserIdOrNull();
        if (resolved == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        var req = PhotoItemRequest.GetAll.builder()
                .ownerId(resolved).albumId(albumId).page(page).size(size).titleLike(titleLike)
                .build();
        return execute("getPhotos", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Update photo (partial); replaced image files are deleted from S3")
    @PutMapping("/{id}")
    public ResponseEntity<? extends PhotoResponse> update(@PathVariable Long id,
                                                          @RequestBody Map<String, Object> updates) {
        Long userId = currentUserIdOrNull();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        try {
            var current = producer.sendAndReceive(PhotoItemRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(current instanceof PhotoResponse.PhotoSingle photo)) {
                return toResponse(current);
            }
            if (!Objects.equals(photo.ownerId(), userId)) {
                return notFound("Photo " + id + " not found");
            }

            var updated = producer.sendAndReceive(
                            PhotoItemRequest.Update.builder().id(id).updates(updates).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (updated.isSuccess() && updates.containsKey("imageKey")) {
                Object newKey = updates.get("imageKey");
                if (!Objects.equals(photo.imageKey(), newKey == null ? null : String.valueOf(newKey))) {
                    deleteMedia(photo.imageKey());
                }
            }
            return toResponse(updated);
        } catch (Exception e) {
            LOGGER.error("Error for updatePhoto(" + id + ")", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    @Operation(summary = "Delete photo; the uploaded image is removed from S3")
    @DeleteMapping("/{id}")
    public ResponseEntity<? extends PhotoResponse> delete(@PathVariable Long id) {
        Long userId = currentUserIdOrNull();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        try {
            var current = producer.sendAndReceive(PhotoItemRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(current instanceof PhotoResponse.PhotoSingle photo)) {
                return toResponse(current);
            }
            if (!Objects.equals(photo.ownerId(), userId)) {
                return notFound("Photo " + id + " not found");
            }

            var deleted = producer.sendAndReceive(PhotoItemRequest.Delete.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (deleted.isSuccess()) {
                deleteMedia(photo.imageKey());
            }
            return toResponse(deleted);
        } catch (Exception e) {
            LOGGER.error("Error for deletePhoto(" + id + ")", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    @Operation(summary = "Regenerate the photo thumbnail from its uploaded image")
    @PostMapping("/{id}/thumbnail")
    public ResponseEntity<? extends PhotoResponse> regenerateThumbnail(@PathVariable Long id) {
        Long userId = currentUserIdOrNull();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        try {
            var current = producer.sendAndReceive(PhotoItemRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(current instanceof PhotoResponse.PhotoSingle photo)) {
                return toResponse(current);
            }
            if (!Objects.equals(photo.ownerId(), userId)) {
                return notFound("Photo " + id + " not found");
            }
            if (photo.imageKey() == null || photo.imageKey().isBlank()) {
                return badRequest("Photo " + id + " has no uploaded image");
            }

            String thumbnailUrl = generateThumbnail(photo.imageKey());
            if (thumbnailUrl == null) {
                return ResponseEntity.internalServerError()
                        .body(PhotoResponse.ErrorResponse.builder()
                                .responseCode(PhotoResponse.ResponseCode.BAD_REQUEST)
                                .message("Thumbnail generation failed")
                                .build());
            }
            var updated = producer.sendAndReceive(PhotoItemRequest.Update.builder()
                            .id(id)
                            .updates(Map.of("thumbnailUrl", thumbnailUrl))
                            .build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            return toResponse(updated);
        } catch (Exception e) {
            LOGGER.error("Error for regenerateThumbnail(" + id + ")", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    private MediaResponse.MediaUrl processImage(String imageKey, String preset) {
        if (imageKey == null || imageKey.isBlank()) {
            return null;
        }
        try {
            var media = mediaProducer.processImage(imageKey, preset)
                    .get(mediaTimeout, TimeUnit.SECONDS);
            if (!media.isSuccess()) {
                LOGGER.warn("Image processing ({}) failed for {}: {}", preset, imageKey, media.message());
                return null;
            }
            return media.urls().stream()
                    .filter(url -> url.type() == MediaResponse.MediaUrlType.PHOTO)
                    .findFirst()
                    .orElse(null);
        } catch (Exception e) {
            LOGGER.warn("Cannot process image " + imageKey + " as " + preset, e);
            return null;
        }
    }

    private String generateThumbnail(String imageKey) {
        var thumbnail = processImage(imageKey, "thumb");
        if (thumbnail == null) {
            return null;
        }
        return thumbnail.publicUrl() != null ? thumbnail.publicUrl() : thumbnail.url();
    }

    private void deleteMedia(String key) {
        if (key == null || key.isBlank()) {
            return;
        }
        try {
            mediaProducer.delete(key, null).get(brokerTimeout, TimeUnit.SECONDS);
        } catch (Exception e) {
            LOGGER.error("Failed to delete S3 object " + key, e);
        }
    }

    public record PhotoUploadUrl(String key, String uploadUrl, String publicUrl,
                                 String contentType, long expiresIn) {
    }
}

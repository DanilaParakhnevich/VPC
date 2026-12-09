package by.parakhnevich.gateway.controller.photo;

import by.parakhnevich.common.dto.request.photo.AlbumRequest;
import by.parakhnevich.common.dto.response.photo.PhotoResponse;
import by.parakhnevich.gateway.domain.dto.request.photo.CreateAlbumRequestDto;
import by.parakhnevich.gateway.kafka.producer.PhotoRequestProducer;
import by.parakhnevich.gateway.security.CurrentUserProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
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
@Tag(name = "Photo albums", description = "User-owned photo albums")
@RestController
@RequestMapping("/api/photo/albums")
public class AlbumController extends BasePhotoController {

    public AlbumController(PhotoRequestProducer producer, ObjectMapper objectMapper,
                           CurrentUserProvider currentUser) {
        super(producer, objectMapper, currentUser);
    }

    @Operation(summary = "Create album for the current user")
    @PostMapping
    public ResponseEntity<? extends PhotoResponse> create(@RequestBody CreateAlbumRequestDto dto) {
        Long ownerId = currentUserIdOrNull();
        if (ownerId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        var req = AlbumRequest.Create.builder()
                .ownerId(ownerId)
                .title(dto.getTitle())
                .description(dto.getDescription())
                .coverUrl(dto.getCoverUrl())
                .build();
        return execute("createAlbum", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Get album by ID")
    @GetMapping("/{id}")
    public ResponseEntity<? extends PhotoResponse> getById(@PathVariable Long id) {
        return execute("getAlbum(" + id + ")",
                () -> producer.sendAndReceive(AlbumRequest.GetById.builder().id(id).build()));
    }

    @Operation(summary = "List albums", description = "Defaults to albums of the current user")
    @GetMapping({"", "/"})
    public ResponseEntity<? extends PhotoResponse> getAll(
            @RequestParam(required = false) Long ownerId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String titleLike) {
        Long resolved = ownerId != null ? ownerId : currentUserIdOrNull();
        if (resolved == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        var req = AlbumRequest.GetAll.builder()
                .ownerId(resolved).page(page).size(size).titleLike(titleLike)
                .build();
        return execute("getAlbums", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Update album (partial)")
    @PutMapping("/{id}")
    public ResponseEntity<? extends PhotoResponse> update(@PathVariable Long id,
                                                          @RequestBody Map<String, Object> updates) {
        Long userId = currentUserIdOrNull();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        try {
            var current = producer.sendAndReceive(AlbumRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(current instanceof PhotoResponse.AlbumSingle album)) {
                return toResponse(current);
            }
            if (!Objects.equals(album.ownerId(), userId)) {
                return notFound("Album " + id + " not found");
            }
            var req = AlbumRequest.Update.builder().id(id).updates(updates).build();
            return execute("updateAlbum(" + id + ")", () -> producer.sendAndReceive(req));
        } catch (Exception e) {
            LOGGER.error("Error for updateAlbum(" + id + ")", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    @Operation(summary = "Delete album of the current user", description = "Photos stay, albumId becomes null")
    @DeleteMapping("/{id}")
    public ResponseEntity<? extends PhotoResponse> delete(@PathVariable Long id) {
        Long userId = currentUserIdOrNull();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        try {
            var current = producer.sendAndReceive(AlbumRequest.GetById.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(current instanceof PhotoResponse.AlbumSingle album)) {
                return toResponse(current);
            }
            if (!Objects.equals(album.ownerId(), userId)) {
                return notFound("Album " + id + " not found");
            }
            return execute("deleteAlbum(" + id + ")",
                    () -> producer.sendAndReceive(AlbumRequest.Delete.builder().id(id).build()));
        } catch (Exception e) {
            LOGGER.error("Error for deleteAlbum(" + id + ")", e);
            return ResponseEntity.internalServerError().build();
        }
    }
}

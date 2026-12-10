package by.parakhnevich.gateway.controller.music;

import by.parakhnevich.common.dto.request.media.MediaRequest;
import by.parakhnevich.common.dto.request.music.CollectionRequest;
import by.parakhnevich.common.dto.response.media.MediaResponse;
import by.parakhnevich.common.dto.response.music.MusicResponse;
import by.parakhnevich.gateway.domain.dto.request.music.collection.CreateCollectionRequestDto;
import by.parakhnevich.gateway.domain.dto.request.music.collection.UpdateCollectionRequestDto;
import by.parakhnevich.gateway.kafka.producer.MediaRequestProducer;
import by.parakhnevich.gateway.kafka.producer.MusicRequestProducer;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Created by agallochum on 2026-09-25
 */
@Tag(name = "Collections", description = "Collection (album / EP / demo) management operations")
@RestController
@RequestMapping("/api/collections")
public class CollectionController extends BaseMusicController {

    private final MediaRequestProducer mediaProducer;

    public CollectionController(MusicRequestProducer producer, ObjectMapper objectMapper,
                                MediaRequestProducer mediaProducer) {
        super(producer, objectMapper);
        this.mediaProducer = mediaProducer;
    }

    @Operation(summary = "Create collection")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Created",
                    content = @Content(schema = @Schema(implementation = MusicResponse.CollectionSingle.class))),
            @ApiResponse(responseCode = "400", description = "Unknown collection type", content = @Content),
            @ApiResponse(responseCode = "504", description = "music-service timeout", content = @Content),
            @ApiResponse(responseCode = "500", description = "Internal error", content = @Content)
    })
    @PostMapping
    public ResponseEntity<? extends MusicResponse> create(@RequestBody CreateCollectionRequestDto dto) {
        var req = CollectionRequest.Create.builder()
                .title(dto.getTitle())
                .description(dto.getDescription())
                .imageUrl(dto.getImageUrl())
                .collectionType(dto.getCollectionType())
                .trackIds(dto.getTrackIds())
                .build();
        return execute("createCollection", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Get collection by ID")
    @GetMapping("/{id}")
    public ResponseEntity<? extends MusicResponse> getById(@PathVariable Long id) {
        var req = CollectionRequest.GetById.builder().id(id).build();
        return execute("getCollection(" + id + ")", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Get collections page")
    @GetMapping({"", "/"})
    public ResponseEntity<? extends MusicResponse> getAll(
            @Parameter(example = "0") @RequestParam(defaultValue = "0") int page,
            @Parameter(example = "20") @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String titleLike,
            @RequestParam(required = false) String collectionType) {
        var req = CollectionRequest.GetAll.builder()
                .page(page).size(size)
                .titleLike(titleLike)
                .collectionType(collectionType)
                .build();
        return execute("getAllCollections", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Update collection (partial)")
    @PutMapping("/{id}")
    @SuppressWarnings("unchecked")
    public ResponseEntity<? extends MusicResponse> update(
            @PathVariable Long id,
            @RequestBody UpdateCollectionRequestDto dto) {
        Map<String, Object> updates = objectMapper.convertValue(dto, Map.class);
        var req = CollectionRequest.Update.builder().id(id).updates(updates).build();
        return execute("updateCollection(" + id + ")", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Delete collection")
    @DeleteMapping("/{id}")
    public ResponseEntity<? extends MusicResponse> delete(@PathVariable Long id) {
        var req = CollectionRequest.Delete.builder().id(id).build();
        return execute("deleteCollection(" + id + ")", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Start building a ZIP archive of the release",
            description = "Every track with audio is remuxed into the original format with title/artist/"
                    + "album/track tags and packed into '<release title>.zip'. The job runs in the "
                    + "background: poll GET /api/collections/{id}/export for READY and the archive URL.")
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "Export started"),
            @ApiResponse(responseCode = "400", description = "Collection has no audio tracks"),
            @ApiResponse(responseCode = "404", description = "Collection not found", content = @Content),
            @ApiResponse(responseCode = "504", description = "Service timeout", content = @Content),
            @ApiResponse(responseCode = "500", description = "Internal error", content = @Content)
    })
    @PostMapping("/{id}/export")
    public ResponseEntity<?> startExport(@PathVariable Long id) {
        try {
            var manifest = producer.sendAndReceive(CollectionRequest.Export.builder().id(id).build())
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!(manifest instanceof MusicResponse.CollectionExport export)) {
                return toResponse(manifest);
            }

            String year = export.createdAt() == null ? null : String.valueOf(export.createdAt().getYear());
            List<MediaRequest.ExportEntry> entries = new ArrayList<>();
            for (var track : export.tracks()) {
                if (track.trackPathId() == null || track.trackPathId().isBlank()) {
                    continue;
                }
                int number = entries.size() + 1;
                String title = fallback(track.title(), "Track " + number);
                String artist = track.artists().isEmpty()
                        ? "Unknown Artist" : String.join(", ", track.artists());
                String primaryArtist = track.artists().isEmpty()
                        ? "Unknown Artist" : track.artists().get(0);
                entries.add(new MediaRequest.ExportEntry(
                        track.trackPathId(),
                        sanitize(primaryArtist + " - " + title),
                        title,
                        artist,
                        export.title(),
                        primaryArtist,
                        track.genres().isEmpty() ? null : String.join(", ", track.genres()),
                        number,
                        year));
            }
            if (entries.isEmpty()) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(MusicResponse.ErrorResponse.builder()
                                .requestId(export.requestId())
                                .responseCode(MusicResponse.ResponseCode.BAD_REQUEST)
                                .message("Collection " + id + " has no audio tracks")
                                .build());
            }

            var media = mediaProducer.exportCollection(id, sanitize(fallback(export.title(), "release-" + id)), entries)
                    .get(brokerTimeout, TimeUnit.SECONDS);
            if (!media.isSuccess()) {
                return ResponseEntity.status(media.responseCode().getCode()).body(media);
            }
            return ResponseEntity.status(HttpStatus.ACCEPTED)
                    .body(new ExportStatus(media.exportState(), null, media.exportProgress(), media.message()));
        } catch (TimeoutException e) {
            LOGGER.error("Timeout for exportCollection(" + id + ")", e);
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).build();
        } catch (Exception e) {
            LOGGER.error("Error for exportCollection(" + id + ")", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    @Operation(summary = "Get release archive status",
            description = "Returns state NONE/PROCESSING/READY/FAILED; once READY, archiveUrl is a "
                    + "presigned S3 link valid for about 30 minutes.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Export state"),
            @ApiResponse(responseCode = "504", description = "Service timeout", content = @Content),
            @ApiResponse(responseCode = "500", description = "Internal error", content = @Content)
    })
    @GetMapping("/{id}/export")
    public ResponseEntity<?> getExportStatus(@PathVariable Long id) {
        try {
            var media = mediaProducer.exportStatus(id).get(brokerTimeout, TimeUnit.SECONDS);
            if (!media.isSuccess()) {
                return ResponseEntity.status(media.responseCode().getCode()).body(media);
            }
            var archive = media.urls().stream()
                    .filter(url -> url.type() == MediaResponse.MediaUrlType.ARCHIVE)
                    .findFirst()
                    .orElse(null);
            return ResponseEntity.ok(new ExportStatus(
                    media.exportState(),
                    archive == null ? null : archive.url(),
                    media.exportProgress(),
                    media.message()));
        } catch (TimeoutException e) {
            LOGGER.error("Timeout for exportStatus(" + id + ")", e);
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).build();
        } catch (Exception e) {
            LOGGER.error("Error for exportStatus(" + id + ")", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    private static String fallback(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    /** Keeps archive/file names extractable on Windows and POSIX at once. */
    private static String sanitize(String value) {
        String cleaned = value
                .replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_")
                .replaceAll("\\s+", " ")
                .trim()
                .replaceAll("[. ]+$", "");
        if (cleaned.isEmpty()) {
            cleaned = "release";
        }
        return cleaned.length() > 120 ? cleaned.substring(0, 120).trim() : cleaned;
    }

    public record ExportStatus(String state, String archiveUrl, Integer progress, String message) {
    }
}

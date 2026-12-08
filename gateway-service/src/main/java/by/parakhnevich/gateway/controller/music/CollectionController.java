package by.parakhnevich.gateway.controller.music;

import by.parakhnevich.common.dto.request.music.CollectionRequest;
import by.parakhnevich.common.dto.response.music.MusicResponse;
import by.parakhnevich.gateway.domain.dto.request.music.collection.CreateCollectionRequestDto;
import by.parakhnevich.gateway.domain.dto.request.music.collection.UpdateCollectionRequestDto;
import by.parakhnevich.gateway.kafka.producer.MusicRequestProducer;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Created by agallochum on 2026-09-25
 */
@Tag(name = "Collections", description = "Collection (album / EP / demo) management operations")
@RestController
@RequestMapping("/api/collections")
public class CollectionController extends BaseMusicController {

    public CollectionController(MusicRequestProducer producer, ObjectMapper objectMapper) {
        super(producer, objectMapper);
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
}

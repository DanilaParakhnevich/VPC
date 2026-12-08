package by.parakhnevich.gateway.controller.music;

import by.parakhnevich.common.dto.request.music.GenreRequest;
import by.parakhnevich.common.dto.response.music.MusicResponse;
import by.parakhnevich.gateway.domain.dto.request.music.genre.CreateGenreRequestDto;
import by.parakhnevich.gateway.domain.dto.request.music.genre.UpdateGenreRequestDto;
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
@Tag(name = "Genres", description = "Genre management operations")
@RestController
@RequestMapping("/api/genres")
public class GenreController extends BaseMusicController {

    public GenreController(MusicRequestProducer producer, ObjectMapper objectMapper) {
        super(producer, objectMapper);
    }

    @Operation(summary = "Create genre")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Created",
                    content = @Content(schema = @Schema(implementation = MusicResponse.GenreSingle.class))),
            @ApiResponse(responseCode = "409", description = "Already exists", content = @Content),
            @ApiResponse(responseCode = "504", description = "music-service timeout", content = @Content),
            @ApiResponse(responseCode = "500", description = "Internal error", content = @Content)
    })
    @PostMapping
    public ResponseEntity<? extends MusicResponse> create(@RequestBody CreateGenreRequestDto dto) {
        var req = GenreRequest.Create.builder()
                .title(dto.getTitle())
                .description(dto.getDescription())
                .build();
        return execute("createGenre", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Get genre by ID")
    @GetMapping("/{id}")
    public ResponseEntity<? extends MusicResponse> getById(@PathVariable Long id) {
        var req = GenreRequest.GetById.builder().id(id).build();
        return execute("getGenre(" + id + ")", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Get genres page")
    @GetMapping({"", "/"})
    public ResponseEntity<? extends MusicResponse> getAll(
            @Parameter(example = "0") @RequestParam(defaultValue = "0") int page,
            @Parameter(example = "20") @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String titleLike) {
        var req = GenreRequest.GetAll.builder()
                .page(page).size(size).titleLike(titleLike)
                .build();
        return execute("getAllGenres", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Update genre (partial)")
    @PutMapping("/{id}")
    @SuppressWarnings("unchecked")
    public ResponseEntity<? extends MusicResponse> update(
            @PathVariable Long id,
            @RequestBody UpdateGenreRequestDto dto) {
        Map<String, Object> updates = objectMapper.convertValue(dto, Map.class);
        var req = GenreRequest.Update.builder().id(id).updates(updates).build();
        return execute("updateGenre(" + id + ")", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Delete genre")
    @DeleteMapping("/{id}")
    public ResponseEntity<? extends MusicResponse> delete(@PathVariable Long id) {
        var req = GenreRequest.Delete.builder().id(id).build();
        return execute("deleteGenre(" + id + ")", () -> producer.sendAndReceive(req));
    }
}

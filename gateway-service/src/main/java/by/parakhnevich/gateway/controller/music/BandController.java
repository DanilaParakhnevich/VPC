package by.parakhnevich.gateway.controller.music;

import by.parakhnevich.common.dto.request.music.BandRequest;
import by.parakhnevich.common.dto.response.music.MusicResponse;
import by.parakhnevich.gateway.domain.dto.request.music.band.CreateBandRequestDto;
import by.parakhnevich.gateway.domain.dto.request.music.band.UpdateBandRequestDto;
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
@Tag(name = "Bands", description = "Band management operations")
@RestController
@RequestMapping("/api/bands")
public class BandController extends BaseMusicController {

    public BandController(MusicRequestProducer producer, ObjectMapper objectMapper) {
        super(producer, objectMapper);
    }

    @Operation(summary = "Create band")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Created",
                    content = @Content(schema = @Schema(implementation = MusicResponse.BandSingle.class))),
            @ApiResponse(responseCode = "409", description = "Already exists", content = @Content),
            @ApiResponse(responseCode = "504", description = "music-service timeout", content = @Content),
            @ApiResponse(responseCode = "500", description = "Internal error", content = @Content)
    })
    @PostMapping
    public ResponseEntity<? extends MusicResponse> create(@RequestBody CreateBandRequestDto dto) {
        var req = BandRequest.Create.builder()
                .name(dto.getName())
                .description(dto.getDescription())
                .geo(dto.getGeo())
                .imageUrl(dto.getImageUrl())
                .musicianIds(dto.getMusicianIds())
                .genreIds(dto.getGenreIds())
                .build();
        return execute("createBand", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Get band by ID")
    @GetMapping("/{id}")
    public ResponseEntity<? extends MusicResponse> getById(@PathVariable Long id) {
        var req = BandRequest.GetById.builder().id(id).build();
        return execute("getBand(" + id + ")", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Get bands page")
    @GetMapping({"", "/"})
    public ResponseEntity<? extends MusicResponse> getAll(
            @Parameter(example = "0") @RequestParam(defaultValue = "0") int page,
            @Parameter(example = "20") @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String nameLike,
            @RequestParam(required = false) String geo) {
        var req = BandRequest.GetAll.builder()
                .page(page).size(size).nameLike(nameLike).geo(geo).build();
        return execute("getAllBands", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Update band (partial)")
    @PutMapping("/{id}")
    @SuppressWarnings("unchecked")
    public ResponseEntity<? extends MusicResponse> update(
            @PathVariable Long id,
            @RequestBody UpdateBandRequestDto dto) {
        Map<String, Object> updates = objectMapper.convertValue(dto, Map.class);
        var req = BandRequest.Update.builder().id(id).updates(updates).build();
        return execute("updateBand(" + id + ")", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Delete band")
    @DeleteMapping("/{id}")
    public ResponseEntity<? extends MusicResponse> delete(@PathVariable Long id) {
        var req = BandRequest.Delete.builder().id(id).build();
        return execute("deleteBand(" + id + ")", () -> producer.sendAndReceive(req));
    }
}

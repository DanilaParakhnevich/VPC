package by.parakhnevich.gateway.controller.video;

import by.parakhnevich.common.dto.request.video.SeasonRequest;
import by.parakhnevich.common.dto.response.video.VideoResponse;
import by.parakhnevich.gateway.domain.dto.request.video.CreateSeasonRequestDto;
import by.parakhnevich.gateway.kafka.producer.MediaRequestProducer;
import by.parakhnevich.gateway.kafka.producer.VideoRequestProducer;
import by.parakhnevich.gateway.security.CurrentUserProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Created by agallochum on 2026-12-10
 */
@Tag(name = "Seasons", description = "Seasons of a series")
@RestController
@RequestMapping("/api/video/seasons")
public class SeasonController extends BaseVideoController {

    public SeasonController(VideoRequestProducer producer, ObjectMapper objectMapper,
                            MediaRequestProducer mediaProducer, CurrentUserProvider currentUser) {
        super(producer, objectMapper, mediaProducer, currentUser);
    }

    @Operation(summary = "Create season")
    @PostMapping
    public ResponseEntity<? extends VideoResponse> create(@RequestBody CreateSeasonRequestDto dto) {
        var req = SeasonRequest.Create.builder()
                .seriesId(dto.getSeriesId())
                .number(dto.getNumber())
                .title(dto.getTitle())
                .posterUrl(dto.getPosterUrl())
                .build();
        return execute("createSeason", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Get season by ID")
    @GetMapping("/{id}")
    public ResponseEntity<? extends VideoResponse> getById(@PathVariable Long id) {
        return execute("getSeason(" + id + ")",
                () -> producer.sendAndReceive(SeasonRequest.GetById.builder().id(id).build()));
    }

    @Operation(summary = "List seasons by series")
    @GetMapping({"", "/"})
    public ResponseEntity<? extends VideoResponse> getAll(@RequestParam Long seriesId) {
        return execute("getSeasons(" + seriesId + ")",
                () -> producer.sendAndReceive(SeasonRequest.GetAll.builder().seriesId(seriesId).build()));
    }

    @Operation(summary = "Update season (partial)")
    @PutMapping("/{id}")
    public ResponseEntity<? extends VideoResponse> update(@PathVariable Long id,
                                                          @RequestBody Map<String, Object> updates) {
        var req = SeasonRequest.Update.builder().id(id).updates(updates).build();
        return execute("updateSeason(" + id + ")", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Delete season", description = "Cascades to its episodes")
    @DeleteMapping("/{id}")
    public ResponseEntity<? extends VideoResponse> delete(@PathVariable Long id) {
        return execute("deleteSeason(" + id + ")",
                () -> producer.sendAndReceive(SeasonRequest.Delete.builder().id(id).build()));
    }
}

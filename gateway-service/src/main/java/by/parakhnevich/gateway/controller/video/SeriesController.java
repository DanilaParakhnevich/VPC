package by.parakhnevich.gateway.controller.video;

import by.parakhnevich.common.dto.request.video.SeasonRequest;
import by.parakhnevich.common.dto.request.video.SeriesRequest;
import by.parakhnevich.common.dto.response.video.VideoResponse;
import by.parakhnevich.gateway.domain.dto.request.video.CreateSeriesRequestDto;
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
@Tag(name = "Series", description = "Series catalog and seasons")
@RestController
@RequestMapping("/api/video/series")
public class SeriesController extends BaseVideoController {

    public SeriesController(VideoRequestProducer producer, ObjectMapper objectMapper,
                            MediaRequestProducer mediaProducer, CurrentUserProvider currentUser) {
        super(producer, objectMapper, mediaProducer, currentUser);
    }

    @Operation(summary = "Create series")
    @PostMapping
    public ResponseEntity<? extends VideoResponse> create(@RequestBody CreateSeriesRequestDto dto) {
        var req = SeriesRequest.Create.builder()
                .title(dto.getTitle())
                .description(dto.getDescription())
                .startYear(dto.getStartYear())
                .endYear(dto.getEndYear())
                .posterUrl(dto.getPosterUrl())
                .backdropUrl(dto.getBackdropUrl())
                .build();
        return execute("createSeries", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Get series by ID (includes seasons summary)")
    @GetMapping("/{id}")
    public ResponseEntity<? extends VideoResponse> getById(@PathVariable Long id) {
        return execute("getSeries(" + id + ")",
                () -> producer.sendAndReceive(SeriesRequest.GetById.builder().id(id).build()));
    }

    @Operation(summary = "Get series page")
    @GetMapping({"", "/"})
    public ResponseEntity<? extends VideoResponse> getAll(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String titleLike) {
        var req = SeriesRequest.GetAll.builder().page(page).size(size).titleLike(titleLike).build();
        return execute("getAllSeries", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Update series (partial)")
    @PutMapping("/{id}")
    public ResponseEntity<? extends VideoResponse> update(@PathVariable Long id,
                                                          @RequestBody Map<String, Object> updates) {
        var req = SeriesRequest.Update.builder().id(id).updates(updates).build();
        return execute("updateSeries(" + id + ")", () -> producer.sendAndReceive(req));
    }

    @Operation(summary = "Delete series", description = "Deletes the series with its seasons and episodes")
    @DeleteMapping("/{id}")
    public ResponseEntity<? extends VideoResponse> delete(@PathVariable Long id) {
        return execute("deleteSeries(" + id + ")",
                () -> producer.sendAndReceive(SeriesRequest.Delete.builder().id(id).build()));
    }

    @Operation(summary = "List seasons of a series")
    @GetMapping("/{id}/seasons")
    public ResponseEntity<? extends VideoResponse> getSeasons(@PathVariable Long id) {
        return execute("getSeriesSeasons(" + id + ")",
                () -> producer.sendAndReceive(SeasonRequest.GetAll.builder().seriesId(id).build()));
    }
}

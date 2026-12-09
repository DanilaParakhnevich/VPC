package by.parakhnevich.gateway.controller.asr;

import by.parakhnevich.gateway.domain.dto.response.asr.AsrJobResponseDto;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/**
 * Created by agallochum on 2026-12-10
 */
@Tag(name = "ASR", description = "Speech-to-text for lyrics; jobs run on asr-service")
@RestController
@RequestMapping("/api/asr")
public class AsrController {

    private static final Logger LOGGER = LoggerFactory.getLogger(AsrController.class);

    private final RestClient asrClient;
    private final ObjectMapper objectMapper;

    @Value("${asr.max-file-mb:200}")
    private long maxFileMb = 200;

    public AsrController(RestClient asrRestClient, ObjectMapper objectMapper) {
        this.asrClient = asrRestClient;
        this.objectMapper = objectMapper;
    }

    @Operation(summary = "Queue an audio file for transcription",
            description = "Uploads the file to asr-service and returns a job immediately. "
                    + "Poll GET /api/asr/jobs/{jobId} until status is DONE (vtt/lrc) or FAILED.")
    @PostMapping(value = "/jobs", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> createJob(
            @Parameter(description = "Audio or video file to transcribe") @RequestParam("file") MultipartFile file,
            @Parameter(description = "Force a language, e.g. ru or en; omit to auto-detect")
            @RequestParam(required = false) String language,
            @Parameter(description = "Client-probed duration in seconds, improves progress reporting")
            @RequestParam(required = false) Double duration) {
        if (file == null || file.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("message", "Attach an audio file"));
        }
        if (file.getSize() > maxFileMb * 1024 * 1024) {
            return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE)
                    .body(Map.of("message", "File is larger than " + maxFileMb + " MB"));
        }

        MultipartBodyBuilder body = new MultipartBodyBuilder();
        var part = body.part("file", file.getResource());
        part.filename(file.getOriginalFilename() == null ? "audio" : file.getOriginalFilename());
        if (file.getContentType() != null) {
            part.contentType(MediaType.parseMediaType(file.getContentType()));
        }
        if (language != null && !language.isBlank()) {
            body.part("language", language);
        }
        if (duration != null && duration > 0) {
            body.part("duration", duration.toString());
        }

        try {
            AsrJobResponseDto job = asrClient.post()
                    .uri("/jobs")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body.build())
                    .retrieve()
                    .body(AsrJobResponseDto.class);
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(job);
        } catch (RestClientResponseException e) {
            LOGGER.warn("asr-service rejected job: {} {}", e.getStatusCode(), e.getResponseBodyAsString());
            return ResponseEntity.status(e.getStatusCode()).body(Map.of("message", detailOf(e)));
        } catch (ResourceAccessException e) {
            LOGGER.error("asr-service is not reachable", e);
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT)
                    .body(Map.of("message", "asr-service is not reachable"));
        }
    }

    @Operation(summary = "Get a transcription job")
    @GetMapping("/jobs/{jobId}")
    public ResponseEntity<?> getJob(@PathVariable String jobId) {
        try {
            AsrJobResponseDto job = asrClient.get()
                    .uri("/jobs/{jobId}", jobId)
                    .retrieve()
                    .body(AsrJobResponseDto.class);
            return ResponseEntity.ok(job);
        } catch (RestClientResponseException e) {
            return ResponseEntity.status(e.getStatusCode()).body(Map.of("message", detailOf(e)));
        } catch (ResourceAccessException e) {
            LOGGER.error("asr-service is not reachable", e);
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT)
                    .body(Map.of("message", "asr-service is not reachable"));
        }
    }

    @Operation(summary = "Cancel and forget a job")
    @DeleteMapping("/jobs/{jobId}")
    public ResponseEntity<?> deleteJob(@PathVariable String jobId) {
        try {
            asrClient.delete()
                    .uri("/jobs/{jobId}", jobId)
                    .retrieve()
                    .toBodilessEntity();
            return ResponseEntity.noContent().build();
        } catch (RestClientResponseException e) {
            return ResponseEntity.status(e.getStatusCode()).body(Map.of("message", detailOf(e)));
        } catch (ResourceAccessException e) {
            LOGGER.error("asr-service is not reachable", e);
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT)
                    .body(Map.of("message", "asr-service is not reachable"));
        }
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<?> uploadTooLarge() {
        return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE)
                .body(Map.of("message", "File is larger than " + maxFileMb + " MB"));
    }

    private String detailOf(RestClientResponseException e) {
        String body = e.getResponseBodyAsString();
        if (body != null && !body.isBlank()) {
            try {
                JsonNode node = objectMapper.readTree(body);
                if (node.hasNonNull("detail")) return node.get("detail").asText();
                if (node.hasNonNull("message")) return node.get("message").asText();
            } catch (Exception ignored) {
                // fall through to the status text
            }
        }
        return e.getStatusText() == null ? "asr-service error" : e.getStatusText();
    }
}

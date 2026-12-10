package by.parakhnevich.gateway.controller.download;

import by.parakhnevich.common.dto.response.media.MediaResponse;
import by.parakhnevich.gateway.domain.dto.request.download.AddTorrentRequestDto;
import by.parakhnevich.gateway.domain.dto.response.download.TorrentDto;
import by.parakhnevich.gateway.kafka.producer.MediaRequestProducer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Torrent downloads through the qBittorrent Web API. The gateway only proxies
 * magnet links and .torrent files; search/discovery is out of scope.
 */
@Tag(name = "Downloads", description = "Torrent downloads via qBittorrent (magnet link or .torrent file)")
@RestController
@RequestMapping("/api/downloads")
public class DownloadController {

    private static final Logger LOGGER = LoggerFactory.getLogger(DownloadController.class);
    private static final Pattern TORRENT_HASH = Pattern.compile("[A-Fa-f0-9]{40}(?:[A-Fa-f0-9]{24})?");
    private static final ParameterizedTypeReference<List<TorrentDto>> TORRENT_LIST =
            new ParameterizedTypeReference<>() {
            };

    private final RestClient qbittorrent;
    private final MediaRequestProducer mediaProducer;

    @Value("${downloads.default-save-path:/downloads}")
    private String defaultSavePath = "/downloads";

    @Value("${downloads.save-path-root:/downloads}")
    private String savePathRoot = "/downloads";

    @Value("${downloads.max-torrent-mb:10}")
    private long maxTorrentMb = 10;

    @Value("${downloads.import-timeout-seconds:900}")
    private long importTimeoutSeconds = 900;

    public DownloadController(RestClient qbittorrentRestClient, MediaRequestProducer mediaProducer) {
        this.qbittorrent = qbittorrentRestClient;
        this.mediaProducer = mediaProducer;
    }

    @Operation(summary = "Add a torrent (magnet or .torrent file)",
            description = "Multipart upload: pass either `file` with a .torrent or `magnet`. "
                    + "Returns 202 as soon as qBittorrent accepts the torrent; poll GET /api/downloads.")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> addMultipart(
            @Parameter(description = "Magnet link") @RequestParam(required = false) String magnet,
            @Parameter(description = ".torrent file") @RequestParam(required = false) MultipartFile file,
            @Parameter(description = "Save path inside the qBittorrent container") @RequestParam(required = false) String savePath,
            @Parameter(description = "Add paused") @RequestParam(required = false, defaultValue = "false") boolean paused,
            @Parameter(description = "qBittorrent category") @RequestParam(required = false) String category) {
        return add(magnet, file, savePath, paused, category);
    }

    @Operation(summary = "Add a torrent by magnet link (JSON body)")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> addJson(@RequestBody AddTorrentRequestDto dto) {
        return add(dto.getMagnet(), null, dto.getSavePath(),
                Boolean.TRUE.equals(dto.getPaused()), dto.getCategory());
    }

    @Operation(summary = "List torrents",
            description = "filter: all | downloading | completed | paused | active | inactive | stalled | errored")
    @GetMapping
    public ResponseEntity<?> list(
            @RequestParam(required = false, defaultValue = "all") String filter) {
        try {
            var torrents = qbittorrent.get()
                    .uri(uriBuilder -> uriBuilder.path("/api/v2/torrents/info")
                            .queryParam("filter", filter)
                            .build())
                    .retrieve()
                    .body(TORRENT_LIST);
            return ResponseEntity.ok(torrents == null ? List.of() : torrents);
        } catch (RestClientResponseException e) {
            return upstreamError(e);
        } catch (ResourceAccessException e) {
            return unavailable(e);
        }
    }

    @Operation(summary = "Get a torrent by hash")
    @GetMapping("/{hash}")
    public ResponseEntity<?> get(@PathVariable String hash) {
        if (!TORRENT_HASH.matcher(hash).matches()) {
            return badHash(hash);
        }
        try {
            var torrents = qbittorrent.get()
                    .uri(uriBuilder -> uriBuilder.path("/api/v2/torrents/info")
                            .queryParam("hashes", hash)
                            .build())
                    .retrieve()
                    .body(TORRENT_LIST);
            if (torrents == null || torrents.isEmpty()) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Map.of("message", "Torrent not found: " + hash));
            }
            return ResponseEntity.ok(torrents.get(0));
        } catch (RestClientResponseException e) {
            return upstreamError(e);
        } catch (ResourceAccessException e) {
            return unavailable(e);
        }
    }

    @Operation(summary = "Import a completed download into the library",
            description = "Copies the downloaded video into S3 and returns its videoKey. "
                    + "Attach it with PUT /api/video/{movies|episodes}/{id}/media afterwards — "
                    + "probing, poster generation and HLS packaging run exactly as for a normal upload.")
    @PostMapping("/{hash}/import")
    public ResponseEntity<?> importTorrent(@PathVariable String hash) {
        if (!TORRENT_HASH.matcher(hash).matches()) {
            return badHash(hash);
        }
        TorrentDto torrent;
        try {
            var torrents = qbittorrent.get()
                    .uri(uriBuilder -> uriBuilder.path("/api/v2/torrents/info")
                            .queryParam("hashes", hash)
                            .build())
                    .retrieve()
                    .body(TORRENT_LIST);
            if (torrents == null || torrents.isEmpty()) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Map.of("message", "Torrent not found: " + hash));
            }
            torrent = torrents.get(0);
        } catch (RestClientResponseException e) {
            return upstreamError(e);
        } catch (ResourceAccessException e) {
            return unavailable(e);
        }

        if (torrent.progress() == null || torrent.progress() < 0.999) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "The torrent is not complete yet"));
        }
        String contentPath = torrent.contentPath();
        if (contentPath == null || contentPath.isBlank()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "qBittorrent did not report a content path"));
        }
        if (!isInsideDownloads(contentPath)) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "Downloaded path is outside " + savePathRoot));
        }

        try {
            var media = mediaProducer.importVideoFile(contentPath)
                    .get(importTimeoutSeconds, TimeUnit.SECONDS);
            if (!media.isSuccess()) {
                return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                        .body(Map.of("message", media.message() == null ? "Import failed" : media.message()));
            }
            String videoKey = media.urls().stream()
                    .filter(url -> url.type() == MediaResponse.MediaUrlType.VIDEO)
                    .map(MediaResponse.MediaUrl::key)
                    .findFirst()
                    .orElse(null);
            if (videoKey == null) {
                return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                        .body(Map.of("message", "media-service returned no video key"));
            }
            var body = new LinkedHashMap<String, Object>();
            body.put("videoKey", videoKey);
            body.put("durationSeconds", media.durationSeconds());
            body.put("contentPath", contentPath);
            body.put("name", torrent.name());
            LOGGER.info("Imported torrent " + hash + " -> " + videoKey);
            return ResponseEntity.ok(body);
        } catch (java.util.concurrent.TimeoutException e) {
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT)
                    .body(Map.of("message", "Import did not finish in time"));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("message", "Import was interrupted"));
        } catch (Exception e) {
            LOGGER.error("Cannot import torrent " + hash, e);
            return ResponseEntity.internalServerError()
                    .body(Map.of("message", "Import failed: " + e.getMessage()));
        }
    }

    /** The media-service mounts the same host directory at the same container path. */
    private boolean isInsideDownloads(String path) {
        try {
            return Path.of(path).toAbsolutePath().normalize()
                    .startsWith(Path.of(savePathRoot).toAbsolutePath().normalize());
        } catch (InvalidPathException e) {
            return false;
        }
    }

    @Operation(summary = "Pause a torrent")
    @PostMapping("/{hash}/pause")
    public ResponseEntity<?> pause(@PathVariable String hash) {
        return control(hash, true);
    }

    @Operation(summary = "Resume a torrent")
    @PostMapping("/{hash}/resume")
    public ResponseEntity<?> resume(@PathVariable String hash) {
        return control(hash, false);
    }

    @Operation(summary = "Delete a torrent", description = "deleteFiles=true also removes the downloaded data")
    @DeleteMapping("/{hash}")
    public ResponseEntity<?> delete(@PathVariable String hash,
                                    @RequestParam(defaultValue = "false") boolean deleteFiles) {
        if (!TORRENT_HASH.matcher(hash).matches()) {
            return badHash(hash);
        }
        try {
            postForm("/api/v2/torrents/delete", "hashes=" + hash + "&deleteFiles=" + deleteFiles);
            return ResponseEntity.noContent().build();
        } catch (RestClientResponseException e) {
            return upstreamError(e);
        } catch (ResourceAccessException e) {
            return unavailable(e);
        }
    }

    private ResponseEntity<?> add(String magnet, MultipartFile file, String savePath,
                                  boolean paused, String category) {
        boolean hasMagnet = magnet != null && !magnet.isBlank();
        boolean hasFile = file != null && !file.isEmpty();
        if (!hasMagnet && !hasFile) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "Attach a .torrent file or pass a magnet link"));
        }
        if (hasMagnet && !magnet.trim().toLowerCase(Locale.ROOT).startsWith("magnet:?")) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "magnet must start with magnet:?"));
        }
        if (hasFile && file.getSize() > maxTorrentMb * 1024 * 1024) {
            return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE)
                    .body(Map.of("message", "Torrent file is larger than " + maxTorrentMb + " MB"));
        }

        MultipartBodyBuilder body = new MultipartBodyBuilder();
        if (hasMagnet) {
            body.part("urls", magnet.trim());
        }
        if (hasFile) {
            var part = body.part("torrents", file.getResource());
            part.filename(file.getOriginalFilename() == null ? "upload.torrent" : file.getOriginalFilename());
            part.contentType(MediaType.APPLICATION_OCTET_STREAM);
        }
        String targetPath;
        try {
            targetPath = resolveSavePath(savePath).toString();
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
        body.part("savepath", targetPath);
        // qBittorrent 5.x renamed "paused" to "stopped"; the unknown field is ignored by the other version
        body.part("paused", Boolean.toString(paused));
        body.part("stopped", Boolean.toString(paused));
        if (category != null && !category.isBlank()) {
            body.part("category", category);
        }

        try {
            String result = qbittorrent.post()
                    .uri("/api/v2/torrents/add")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body.build())
                    .retrieve()
                    .body(String.class);
            if (result == null || !result.trim().toLowerCase(Locale.ROOT).startsWith("ok")) {
                LOGGER.warn("qBittorrent rejected the torrent: {}", result);
                return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                        .body(Map.of("message", "qBittorrent rejected the torrent"
                                + (result == null || result.isBlank() ? "" : ": " + result.trim())));
            }
            return ResponseEntity.accepted()
                    .body(Map.of("status", "ADDED", "savePath", targetPath));
        } catch (RestClientResponseException e) {
            return upstreamError(e);
        } catch (ResourceAccessException e) {
            return unavailable(e);
        }
    }

    private ResponseEntity<?> control(String hash, boolean pause) {
        if (!TORRENT_HASH.matcher(hash).matches()) {
            return badHash(hash);
        }
        String action = pause ? "stop" : "start";
        String legacyAction = pause ? "pause" : "resume";
        try {
            postForm("/api/v2/torrents/" + action, "hashes=" + hash);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() != HttpStatus.NOT_FOUND.value()) {
                return upstreamError(e);
            }
            // qBittorrent < 5.0 exposes pause/resume instead of stop/start
            try {
                postForm("/api/v2/torrents/" + legacyAction, "hashes=" + hash);
            } catch (RestClientResponseException legacy) {
                return upstreamError(legacy);
            } catch (ResourceAccessException legacy) {
                return unavailable(legacy);
            }
        } catch (ResourceAccessException e) {
            return unavailable(e);
        }
        return ResponseEntity.ok(Map.of("hash", hash, "paused", pause));
    }

    private void postForm(String path, String form) {
        qbittorrent.post()
                .uri(path)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .toBodilessEntity();
    }

    /** Restricts savePath to the mounted downloads directory so the API cannot write into /config. */
    private Path resolveSavePath(String requested) {
        Path root = Path.of(savePathRoot).toAbsolutePath().normalize();
        Path target;
        try {
            String value = requested == null || requested.isBlank() ? defaultSavePath : requested.trim();
            target = Path.of(value).toAbsolutePath().normalize();
        } catch (InvalidPathException e) {
            throw new IllegalArgumentException("Invalid savePath");
        }
        if (!target.startsWith(root)) {
            throw new IllegalArgumentException("savePath must be inside " + root);
        }
        return target;
    }

    private ResponseEntity<?> badHash(String hash) {
        return ResponseEntity.badRequest()
                .body(Map.of("message", "Invalid torrent hash: " + hash));
    }

    private ResponseEntity<?> upstreamError(RestClientResponseException e) {
        LOGGER.warn("qBittorrent returned {}: {}", e.getStatusCode(), e.getResponseBodyAsString());
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(Map.of("message", "qBittorrent error " + e.getStatusCode().value()));
    }

    private ResponseEntity<?> unavailable(Exception e) {
        LOGGER.error("qBittorrent is not reachable", e);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("message", "qBittorrent is not reachable"));
    }
}

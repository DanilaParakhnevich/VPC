package by.parakhnevich.media.service;

import by.parakhnevich.common.dto.request.media.MediaRequest;
import by.parakhnevich.common.dto.response.media.MediaResponse;
import by.parakhnevich.common.dto.response.media.MediaResponse.MediaUrlType;
import by.parakhnevich.media.service.exception.BadRequestException;
import by.parakhnevich.media.utils.CustomObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Created by agallochum on 2026-12-08
 */
@ApplicationScoped
public class MediaStorageService {

    private static final Logger LOGGER = Logger.getLogger(MediaStorageService.class);

    private static final String MASTER_FILE = "master.m3u8";
    private static final String MANIFEST_FILE = "manifest.json";
    private static final String STATUS_FILE = "status.json";
    private static final Pattern OBJECT_ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private static final Map<String, String> EXTENSIONS = Map.ofEntries(
            Map.entry("audio/mpeg", "mp3"),
            Map.entry("audio/mp4", "m4a"),
            Map.entry("audio/flac", "flac"),
            Map.entry("audio/x-flac", "flac"),
            Map.entry("audio/wav", "wav"),
            Map.entry("audio/ogg", "ogg"),
            Map.entry("video/mp4", "mp4"),
            Map.entry("video/webm", "webm"),
            Map.entry("image/jpeg", "jpg"),
            Map.entry("image/png", "png"),
            Map.entry("image/webp", "webp")
    );

    @Inject
    S3Client s3Client;

    @ConfigProperty(name = "media.s3.bucket", defaultValue = "media")
    String bucket;
    @ConfigProperty(name = "media.s3.presign-ttl-minutes", defaultValue = "30")
    long ttlMinutes;
    @ConfigProperty(name = "media.s3.internal-endpoint", defaultValue = "http://seaweedfs:8333")
    String internalEndpoint;
    @ConfigProperty(name = "media.probe.ffprobe-path", defaultValue = "ffprobe")
    String ffprobePath;
    @ConfigProperty(name = "media.probe.ffmpeg-path", defaultValue = "ffmpeg")
    String ffmpegPath;
    @ConfigProperty(name = "media.s3.public-endpoint", defaultValue = "http://localhost:8333")
    String publicEndpoint;
    // Quarkus treats an empty config value as absent, so overrides are Optional.
    @ConfigProperty(name = "media.s3.public-endpoint.audio")
    Optional<String> audioPublicEndpoint;
    @ConfigProperty(name = "media.s3.public-endpoint.video")
    Optional<String> videoPublicEndpoint;
    @ConfigProperty(name = "media.s3.public-endpoint.image")
    Optional<String> imagePublicEndpoint;
    @ConfigProperty(name = "media.s3.region", defaultValue = "us-east-1")
    String region;
    @ConfigProperty(name = "media.s3.access-key", defaultValue = "any")
    String accessKey;
    @ConfigProperty(name = "media.s3.secret-key", defaultValue = "any")
    String secretKey;

    @ConfigProperty(name = "media.hls.enabled", defaultValue = "true")
    boolean hlsEnabled;
    @ConfigProperty(name = "media.hls.height", defaultValue = "1080")
    int hlsHeight;
    @ConfigProperty(name = "media.hls.crf", defaultValue = "28")
    int hlsCrf;
    @ConfigProperty(name = "media.hls.preset", defaultValue = "veryfast")
    String hlsPreset;
    @ConfigProperty(name = "media.hls.video-bitrate", defaultValue = "3000k")
    String hlsVideoBitrate;
    @ConfigProperty(name = "media.hls.maxrate", defaultValue = "3500k")
    String hlsVideoMaxrate;
    @ConfigProperty(name = "media.hls.bufsize", defaultValue = "6000k")
    String hlsVideoBufsize;
    @ConfigProperty(name = "media.hls.audio-bitrate", defaultValue = "96k")
    String hlsAudioBitrate;
    @ConfigProperty(name = "media.hls.segment-seconds", defaultValue = "6")
    int hlsSegmentSeconds;
    @ConfigProperty(name = "media.hls.ffmpeg-threads", defaultValue = "2")
    int hlsFfmpegThreads;
    @ConfigProperty(name = "media.hls.transcode-threads", defaultValue = "1")
    int hlsTranscodeThreads;

    @Inject
    CustomObjectMapper objectMapper;

    private final Map<String, S3Presigner> presigners = new ConcurrentHashMap<>();
    private ExecutorService transcodeExecutor;

    @PostConstruct
    void initPresigners() {
        // presigned URLs are consumed outside the Docker network, so they are signed
        // against public endpoints rather than the internal one used by S3Client
        presignerFor(publicEndpoint);
        presignerFor(internalEndpoint);
        presignerFor(audioEndpoint());
        presignerFor(videoEndpoint());
        presignerFor(imageEndpoint());

        // transcoding is CPU-bound: limit concurrency so a batch of uploads
        // cannot starve the rest of the container
        transcodeExecutor = Executors.newFixedThreadPool(Math.max(1, hlsTranscodeThreads), runnable -> {
            var thread = new Thread(runnable, "hls-transcoder");
            thread.setDaemon(true);
            return thread;
        });
    }

    void shutdown(@Observes ShutdownEvent event) {
        if (transcodeExecutor != null) {
            transcodeExecutor.shutdownNow();
        }
    }

    private String audioEndpoint() {
        return orDefault(audioPublicEndpoint, publicEndpoint);
    }

    private String videoEndpoint() {
        return orDefault(videoPublicEndpoint, publicEndpoint);
    }

    private String imageEndpoint() {
        return orDefault(imagePublicEndpoint, publicEndpoint);
    }

    private String endpointForKey(String key) {
        if (key.startsWith("video/")) {
            return videoEndpoint();
        }
        if (key.startsWith("photo/") || key.startsWith("image/")) {
            return imageEndpoint();
        }
        return audioEndpoint();
    }

    private S3Presigner presignerFor(String endpoint) {
        return presigners.computeIfAbsent(endpoint, e -> S3Presigner.builder()
                .region(Region.of(region))
                .endpointOverride(URI.create(e))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(accessKey, secretKey)))
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(true)
                        .build())
                .build());
    }

    private static String orDefault(Optional<String> value, String fallback) {
        return value.filter(v -> !v.isBlank()).orElse(fallback);
    }

    void ensureBucket(@Observes StartupEvent event) {
        try {
            s3Client.headBucket(r -> r.bucket(bucket));
        } catch (NoSuchBucketException e) {
            s3Client.createBucket(r -> r.bucket(bucket));
            LOGGER.infof("S3 bucket '%s' created", bucket);
        }
    }

    public List<MediaResponse.MediaUrl> createUploadUrls(MediaRequest request) {
        var prefix = prefix(request);
        var contentType = request.contentType() == null || request.contentType().isBlank()
                ? "application/octet-stream"
                : request.contentType();
        var withSubtitles = Boolean.TRUE.equals(request.withSubtitles());

        return switch (request.kind()) {
            case MUSIC -> uploadUrls(prefix, contentType, MediaUrlType.AUDIO, withSubtitles);
            case VIDEO -> uploadUrls(prefix, contentType, MediaUrlType.VIDEO, withSubtitles);
            case PHOTO -> List.of(
                    presignPut(prefix + UUID.randomUUID() + "." + extension(contentType), contentType, MediaUrlType.PHOTO)
            );
        };
    }

    /** Standalone subtitle: keyed by the subtitle record id so it can be cleaned up with it. */
    public List<MediaResponse.MediaUrl> createSubtitleUploadUrl(MediaRequest request) {
        var objectId = request.objectId();
        if (objectId == null || !OBJECT_ID.matcher(objectId).matches()) {
            throw new BadRequestException("objectId is required");
        }
        var key = "video/subtitles/" + objectId + "/" + UUID.randomUUID() + ".vtt";
        return List.of(presignPut(key, "text/vtt", MediaUrlType.SUBTITLE));
    }

    private List<MediaResponse.MediaUrl> uploadUrls(String prefix, String contentType,
                                                    MediaUrlType primaryType, boolean withSubtitles) {
        List<MediaResponse.MediaUrl> urls = new ArrayList<>();
        urls.add(presignPut(prefix + UUID.randomUUID() + "." + extension(contentType), contentType, primaryType));
        if (withSubtitles) {
            urls.add(presignPut(prefix + UUID.randomUUID() + ".vtt", "text/vtt", MediaUrlType.SUBTITLE));
        }
        return urls;
    }

    public List<MediaResponse.MediaUrl> createDownloadUrls(MediaRequest request) {
        List<String> subtitleKeys = new ArrayList<>();
        if (request.subtitleKey() != null && !request.subtitleKey().isBlank()) {
            subtitleKeys.add(request.subtitleKey());
        }
        if (request.subtitleKeys() != null) {
            request.subtitleKeys().stream()
                    .filter(key -> key != null && !key.isBlank())
                    .forEach(subtitleKeys::add);
        }

        boolean hasPrimary = request.audioKey() != null && !request.audioKey().isBlank();
        if (!hasPrimary && subtitleKeys.isEmpty()) {
            throw new BadRequestException("audioKey or subtitle keys are required");
        }

        List<MediaResponse.MediaUrl> urls = new ArrayList<>();
        if (hasPrimary) {
            urls.add(presignGet(request.audioKey(), typeForKey(request.audioKey())));
        }
        subtitleKeys.stream().distinct()
                .forEach(key -> urls.add(presignGet(key, MediaUrlType.SUBTITLE)));
        return urls;
    }

    public void delete(MediaRequest request) {
        for (var key : new String[]{request.audioKey(), request.subtitleKey()}) {
            if (key != null && !key.isBlank()) {
                s3Client.deleteObject(r -> r.bucket(bucket).key(key));
            }
        }
    }

    private MediaResponse.MediaUrl presignPut(String key, String contentType, MediaUrlType type) {
        var objectRequest = PutObjectRequest.builder()
                .bucket(bucket)
                .key(key)
                .contentType(contentType)
                .build();
        var presigned = presignerFor(endpointForKey(key)).presignPutObject(PutObjectPresignRequest.builder()
                .signatureDuration(ttl())
                .putObjectRequest(objectRequest)
                .build());
        return toUrl(key, presigned.url().toString(), type);
    }

    private MediaResponse.MediaUrl presignGet(String key, MediaUrlType type) {
        return toUrl(key, presignGetUrl(key, endpointForKey(key)).toString(), type);
    }

    private URL presignGetUrl(String key, String endpoint) {
        var objectRequest = GetObjectRequest.builder()
                .bucket(bucket)
                .key(key)
                .build();
        // transcoding a 20 GB source can outlive the client-facing TTL; ffmpeg reads
        // the object in one pass, so the internal URL must stay valid for hours
        var signatureDuration = endpoint.equals(internalEndpoint) ? Duration.ofHours(6) : ttl();
        return presignerFor(endpoint).presignGetObject(GetObjectPresignRequest.builder()
                .signatureDuration(signatureDuration)
                .getObjectRequest(objectRequest)
                .build()).url();
    }

    /**
     * Reads the duration of an uploaded S3 object with ffprobe (the file is not downloaded fully,
     * ffprobe streams it over the internal endpoint). Returns null if the object is unreadable
     * or its duration cannot be determined.
     */
    public Long probeDuration(String key) {
        if (key == null || key.isBlank()) {
            throw new BadRequestException("audioKey is required");
        }
        Process process = null;
        try {
            process = new ProcessBuilder(
                    ffprobePath,
                    "-v", "error",
                    "-rw_timeout", "3000000",
                    "-show_entries", "format=duration",
                    "-of", "default=noprint_wrappers=1:nokey=1",
                    presignGetUrl(key, internalEndpoint).toString())
                    .redirectErrorStream(true)
                    .start();
            if (!process.waitFor(4, TimeUnit.SECONDS)) {
                LOGGER.warnf("ffprobe timed out for %s", key);
                return null;
            }
            var output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            if (process.exitValue() != 0 || output.isEmpty()) {
                LOGGER.warnf("ffprobe failed for %s: %s", key, output);
                return null;
            }
            long seconds = Math.round(Double.parseDouble(output));
            return seconds > 0 ? seconds : null;
        } catch (Exception e) {
            LOGGER.warnf(e, "Cannot probe duration for %s", key);
            return null;
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    /**
     * Downloads an uploaded image, scales it down to at most 640px wide and stores the
     * JPEG thumbnail under the anonymous-read photo/ prefix. Only formats supported by
     * ImageIO (JPEG, PNG, GIF, BMP) are understood; WebP needs an extra codec.
     */
    public List<MediaResponse.MediaUrl> processImage(String key) {
        requireKey(key);
        try (var object = s3Client.getObject(r -> r.bucket(bucket).key(key))) {
            var source = ImageIO.read(object);
            if (source == null) {
                throw new BadRequestException("Unsupported image format: " + key);
            }
            int width = Math.min(640, source.getWidth());
            int height = Math.max(1, Math.round(source.getHeight() * (width / (float) source.getWidth())));
            var scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = scaled.createGraphics();
            try {
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                        RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                // JPEG has no alpha; paint transparent areas white instead of black
                graphics.setColor(Color.WHITE);
                graphics.fillRect(0, 0, width, height);
                graphics.drawImage(source, 0, 0, width, height, null);
            } finally {
                graphics.dispose();
            }
            var bytes = new ByteArrayOutputStream();
            if (!ImageIO.write(scaled, "jpg", bytes)) {
                throw new BadRequestException("Cannot encode thumbnail for " + key);
            }
            return List.of(storeProcessed("photo/thumbnails/", bytes.toByteArray()));
        } catch (BadRequestException e) {
            throw e;
        } catch (Exception e) {
            LOGGER.warnf(e, "Cannot process image %s", key);
            throw new BadRequestException("Cannot process image " + key + ": " + e.getMessage());
        }
    }

    /**
     * Extracts a poster frame from an uploaded video with ffmpeg (3s in, falling back
     * to the very first frame) and stores it as an anonymous-read JPEG.
     */
    public List<MediaResponse.MediaUrl> processVideo(String key) {
        requireKey(key);
        Path frame = null;
        try {
            frame = Files.createTempFile("vpc-poster-", ".jpg");
            var url = presignGetUrl(key, internalEndpoint).toString();
            boolean extracted = extractFrame(url, frame, "3");
            if (!extracted || Files.size(frame) == 0) {
                extracted = extractFrame(url, frame, "0");
            }
            if (!extracted || Files.size(frame) == 0) {
                throw new BadRequestException("Cannot extract a poster frame from " + key);
            }
            return List.of(storeProcessed("photo/posters/", Files.readAllBytes(frame)));
        } catch (BadRequestException e) {
            throw e;
        } catch (Exception e) {
            LOGGER.warnf(e, "Cannot process video %s", key);
            throw new BadRequestException("Cannot process video " + key + ": " + e.getMessage());
        } finally {
            if (frame != null) {
                try {
                    Files.deleteIfExists(frame);
                } catch (Exception ignored) {
                    // temp file cleanup is best-effort
                }
            }
        }
    }

    private boolean extractFrame(String url, Path target, String seekSeconds) throws Exception {
        Process process = null;
        try {
            process = new ProcessBuilder(
                    ffmpegPath,
                    "-y",
                    "-loglevel", "error",
                    "-ss", seekSeconds,
                    "-i", url,
                    "-frames:v", "1",
                    "-vf", "scale=640:-2",
                    "-q:v", "3",
                    target.toString())
                    .redirectErrorStream(true)
                    .start();
            if (!process.waitFor(15, TimeUnit.SECONDS)) {
                LOGGER.warnf("ffmpeg timed out for %s", url);
                return false;
            }
            return process.exitValue() == 0;
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    private MediaResponse.MediaUrl storeProcessed(String prefix, byte[] bytes) {
        var key = prefix + UUID.randomUUID() + ".jpg";
        s3Client.putObject(
                r -> r.bucket(bucket).key(key).contentType("image/jpeg").build(),
                RequestBody.fromBytes(bytes));
        return presignGet(key, MediaUrlType.PHOTO);
    }

    // ---------------------------------------------------------------------
    // HLS packaging: one video rendition + one audio rendition per voiceover
    // ---------------------------------------------------------------------

    /**
     * Queues a background transcode of the uploaded source into a video-only HLS
     * playlist plus an HLS rendition of the original audio track. The source object
     * is deleted on success, which is the main space saving (a 20 GB remux turns
     * into roughly 2-3 GB of 1080p segments).
     */
    public MediaResponse packageVideo(MediaRequest request) {
        if (!hlsEnabled) {
            throw new BadRequestException("HLS packaging is disabled");
        }
        String objectId = hlsObjectId(request.objectId());
        String sourceKey = request.audioKey();
        if (sourceKey == null || sourceKey.isBlank()) {
            throw new BadRequestException("audioKey (source video) is required");
        }

        String prefix = hlsPrefix(objectId);
        try {
            putStatus(prefix, "PROCESSING", "queued", null, null);
        } catch (Exception e) {
            LOGGER.warnf(e, "Cannot write HLS status for %s", objectId);
        }
        transcodeExecutor.submit(() -> runVideoPackaging(objectId, sourceKey));
        return MediaResponse.builder()
                .urls(List.of())
                .hlsState("PROCESSING")
                .hlsProgress(0)
                .build();
    }

    /**
     * Queues extraction of the first audio stream into an HLS rendition identified by
     * variantId. The HLS master playlist is rebuilt so players can switch to this dub.
     */
    public MediaResponse packageAudio(MediaRequest request) {
        if (!hlsEnabled) {
            throw new BadRequestException("HLS packaging is disabled");
        }
        String objectId = hlsObjectId(request.objectId());
        String sourceKey = request.audioKey();
        String variantId = request.variantId();
        if (sourceKey == null || sourceKey.isBlank()) {
            throw new BadRequestException("audioKey (dub source) is required");
        }
        if (variantId == null || !OBJECT_ID.matcher(variantId).matches()) {
            throw new BadRequestException("variantId is required");
        }

        transcodeExecutor.submit(() -> runAudioPackaging(objectId, sourceKey, variantId,
                request.title(), request.language()));
        return MediaResponse.builder()
                .urls(List.of())
                .hlsState("PROCESSING")
                .hlsProgress(0)
                .build();
    }

    public MediaResponse hlsStatus(MediaRequest request) {
        String objectId = hlsObjectId(request.objectId());
        String prefix = hlsPrefix(objectId);

        String state = "NONE";
        String message = null;
        Long duration = null;
        JsonNode status = readJson(prefix + STATUS_FILE);
        if (status != null && status.hasNonNull("state")) {
            state = status.get("state").asText();
            message = status.hasNonNull("message") ? status.get("message").asText() : null;
            duration = status.hasNonNull("durationSeconds") ? status.get("durationSeconds").asLong() : null;
        }

        Manifest manifest = readManifest(prefix);
        boolean ready = "READY".equals(state) && manifest != null && manifest.videoReady;
        if ("READY".equals(state) && !ready) {
            state = "NONE";
        }

        List<MediaResponse.MediaUrl> urls = new ArrayList<>();
        if (ready) {
            String masterKey = prefix + MASTER_FILE;
            urls.add(toUrl(masterKey, publicUrl(masterKey), MediaUrlType.HLS));
            if (duration == null) {
                duration = manifest.durationSeconds;
            }
        }
        // the poster is extracted from the source before it is deleted, so it survives packaging
        String posterUrl = status != null && status.hasNonNull("posterUrl")
                ? status.get("posterUrl").asText()
                : null;
        if (posterUrl != null && !posterUrl.isBlank()) {
            urls.add(MediaResponse.MediaUrl.builder()
                    .url(posterUrl)
                    .publicUrl(posterUrl)
                    .type(MediaUrlType.PHOTO)
                    .build());
        }
        return MediaResponse.builder()
                .urls(urls)
                .hlsState(state)
                .durationSeconds(duration)
                .message(message)
                .build();
    }

    public void deleteHls(String objectId) {
        deletePrefix(hlsPrefix(objectId));
    }

    public void deleteAudioTrack(String objectId, String variantId) {
        if (variantId == null || !OBJECT_ID.matcher(variantId).matches()) {
            throw new BadRequestException("variantId is required");
        }
        String prefix = hlsPrefix(objectId);
        deletePrefix(prefix + "audio/" + variantId + "/");

        Manifest manifest = readManifest(prefix);
        if (manifest != null) {
            manifest.audioTracks.removeIf(track -> variantId.equals(track.id));
            try {
                writeManifest(prefix, manifest);
                if (manifest.videoReady) {
                    writeMaster(prefix, manifest);
                }
            } catch (Exception e) {
                LOGGER.warnf(e, "Cannot rewrite HLS manifest %s", prefix);
            }
        }
    }

    private void runVideoPackaging(String objectId, String sourceKey) {
        String prefix = hlsPrefix(objectId);
        Path work = null;
        try {
            work = Files.createTempDirectory("vpc-hls-");
            Path videoDir = Files.createDirectories(work.resolve("video"));
            Path audioDir = Files.createDirectories(work.resolve("audio").resolve("original"));

            LOGGER.infof("HLS: transcoding video %s -> %s", sourceKey, objectId);
            runFfmpeg(ffmpegCommand(presignGetUrl(sourceKey, internalEndpoint).toString(),
                    videoDir, "0:v:0", List.of(
                            // never upscale: a 720p source stays 720p inside the 1080p cap
                            "-vf", "scale=-2:min(" + hlsHeight + "\\,ih)",
                            "-c:v", "libx264",
                            "-preset", hlsPreset,
                            "-crf", String.valueOf(hlsCrf),
                            "-maxrate", hlsVideoMaxrate,
                            "-bufsize", hlsVideoBufsize,
                            "-threads", String.valueOf(hlsFfmpegThreads),
                            "-an", "-sn", "-dn")),
                    4 * 60 * 60);
            uploadDirectory(videoDir, prefix + "video/");

            boolean hasAudio = false;
            try {
                runFfmpeg(ffmpegCommand(presignGetUrl(sourceKey, internalEndpoint).toString(),
                        audioDir, "0:a:0", List.of(
                                "-vn",
                                "-c:a", "aac",
                                "-b:a", hlsAudioBitrate,
                                "-ac", "2")),
                        2 * 60 * 60);
                uploadDirectory(audioDir, prefix + "audio/original/");
                hasAudio = true;
            } catch (Exception e) {
                // a silent video is valid: the pack still yields a playable video-only stream
                LOGGER.infof("HLS: source %s has no usable audio track (%s)", sourceKey, messageOf(e));
            }

            Manifest manifest = readManifest(prefix);
            if (manifest == null) {
                manifest = new Manifest();
            }
            manifest.videoReady = true;
            manifest.height = hlsHeight;
            Long duration = probeDuration(sourceKey);
            if (duration != null) {
                manifest.durationSeconds = duration;
            }
            if (hasAudio) {
                upsertAudio(manifest, "original", "Оригинал", "und", "audio/original/");
            }

            // must happen before the source is deleted
            String posterUrl = extractPoster(sourceKey);

            writeManifest(prefix, manifest);
            writeMaster(prefix, manifest);
            deleteObject(sourceKey);
            putStatus(prefix, "READY", "ready", manifest.durationSeconds, posterUrl);
            LOGGER.infof("HLS: %s packaged (duration=%s, originalAudio=%s)",
                    objectId, manifest.durationSeconds, hasAudio);
        } catch (Exception e) {
            LOGGER.errorf(e, "HLS packaging failed for %s", objectId);
            try {
                putStatus(prefix, "FAILED", messageOf(e), null, null);
            } catch (Exception ignored) {
                // the source object is kept, so the raw video fallback still works
            }
        } finally {
            deleteDirectory(work);
        }
    }

    private void runAudioPackaging(String objectId, String sourceKey, String variantId,
                                   String title, String language) {
        String prefix = hlsPrefix(objectId);
        String trackPrefix = "audio/" + variantId + "/";
        Path work = null;
        try {
            work = Files.createTempDirectory("vpc-hls-audio-");
            Path audioDir = Files.createDirectories(work.resolve("audio"));
            String sourceUrl = presignGetUrl(sourceKey, internalEndpoint).toString();

            LOGGER.infof("HLS: extracting dub %s of %s from %s", variantId, objectId, sourceKey);
            runFfmpeg(ffmpegCommand(sourceUrl,
                    audioDir, "0:a:0", List.of(
                            "-vn",
                            "-c:a", "aac",
                            "-b:a", hlsAudioBitrate,
                            "-ac", "2")),
                    2 * 60 * 60);
            uploadDirectory(audioDir, prefix + trackPrefix);

            Manifest manifest = readManifest(prefix);
            if (manifest == null) {
                manifest = new Manifest();
            }
            upsertAudio(manifest, variantId,
                    title == null || title.isBlank() ? "Audio " + variantId : title,
                    language == null || language.isBlank() ? "und" : language,
                    trackPrefix);
            writeManifest(prefix, manifest);
            if (manifest.videoReady) {
                writeMaster(prefix, manifest);
            }
            deleteObject(sourceKey);
            LOGGER.infof("HLS: dub %s of %s packaged", variantId, objectId);
        } catch (Exception e) {
            LOGGER.errorf(e, "HLS dub packaging failed for %s/%s", objectId, variantId);
        } finally {
            deleteDirectory(work);
        }
    }

    private List<String> ffmpegCommand(String sourceUrl, Path outputDir, String map,
                                       List<String> codecArgs) {
        List<String> command = new ArrayList<>(List.of(
                ffmpegPath, "-y", "-loglevel", "error", "-nostdin",
                "-i", sourceUrl,
                "-map", map));
        command.addAll(codecArgs);
        command.addAll(List.of(
                "-f", "hls",
                "-hls_time", String.valueOf(hlsSegmentSeconds),
                "-hls_playlist_type", "vod",
                "-hls_flags", "independent_segments",
                "-hls_segment_filename", outputDir.resolve("seg_%05d.ts").toString(),
                outputDir.resolve("index.m3u8").toString()));
        return command;
    }

    private void runFfmpeg(List<String> command, long timeoutSeconds) throws Exception {
        // stderr goes to a file: a multi-hour transcode can emit more than a pipe buffer
        Path log = Files.createTempFile("vpc-ffmpeg-", ".log");
        Process process = new ProcessBuilder(command)
                .redirectErrorStream(true)
                .redirectOutput(log.toFile())
                .start();
        try {
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                throw new BadRequestException("ffmpeg timed out after " + timeoutSeconds + "s");
            }
            String output = Files.readString(log).trim();
            if (process.exitValue() != 0) {
                throw new BadRequestException("ffmpeg failed: " + tail(output));
            }
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
            }
            try {
                Files.deleteIfExists(log);
            } catch (IOException ignored) {
                // temp cleanup is best-effort
            }
        }
    }

    private void uploadDirectory(Path dir, String prefix) throws IOException {
        try (var files = Files.list(dir)) {
            for (Path file : files.toList()) {
                String name = file.getFileName().toString();
                String contentType = name.endsWith(".m3u8")
                        ? "application/vnd.apple.mpegurl"
                        : "video/mp2t";
                s3Client.putObject(
                        r -> r.bucket(bucket).key(prefix + name).contentType(contentType).build(),
                        RequestBody.fromFile(file));
            }
        }
    }

    private Manifest readManifest(String prefix) {
        try {
            var bytes = s3Client.getObjectAsBytes(r -> r.bucket(bucket).key(prefix + MANIFEST_FILE)).asByteArray();
            return objectMapper.readValue(bytes, Manifest.class);
        } catch (NoSuchKeyException e) {
            return null;
        } catch (Exception e) {
            LOGGER.warnf(e, "Cannot read HLS manifest %s", prefix);
            return null;
        }
    }

    private void writeManifest(String prefix, Manifest manifest) throws Exception {
        manifest.audioTracks.sort(Comparator.comparing(track -> !"original".equals(track.id)));
        putBytes(prefix + MANIFEST_FILE, objectMapper.writeValueAsBytes(manifest), "application/json");
    }

    private void writeMaster(String prefix, Manifest manifest) throws Exception {
        StringBuilder master = new StringBuilder()
                .append("#EXTM3U\n")
                .append("#EXT-X-VERSION:3\n")
                .append("#EXT-X-INDEPENDENT-SEGMENTS\n");

        for (AudioTrack track : manifest.audioTracks) {
            master.append("#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"aud\",NAME=\"")
                    .append(escapeQuotes(track.name))
                    .append("\",LANGUAGE=\"").append(track.language)
                    .append("\",DEFAULT=").append(track.isDefault ? "YES" : "NO")
                    .append(",AUTOSELECT=YES,URI=\"").append(track.path).append("index.m3u8\"\n");
        }

        long bandwidth = parseBitrate(hlsVideoBitrate) + parseBitrate(hlsAudioBitrate) + 64_000;
        master.append("#EXT-X-STREAM-INF:BANDWIDTH=").append(bandwidth);
        if (!manifest.audioTracks.isEmpty()) {
            master.append(",AUDIO=\"aud\"");
        }
        master.append("\nvideo/index.m3u8\n");

        putBytes(prefix + MASTER_FILE, master.toString().getBytes(StandardCharsets.UTF_8),
                "application/vnd.apple.mpegurl");
    }

    private void upsertAudio(Manifest manifest, String id, String name, String language, String path) {
        manifest.audioTracks.removeIf(track -> id.equals(track.id));
        var track = new AudioTrack();
        track.id = id;
        track.name = name;
        track.language = language;
        track.path = path;
        track.isDefault = "original".equals(id);
        manifest.audioTracks.add(track);
    }

    private void putStatus(String prefix, String state, String message, Long duration,
                           String posterUrl) throws Exception {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("state", state);
        status.put("message", message);
        status.put("durationSeconds", duration);
        status.put("posterUrl", posterUrl);
        status.put("updatedAt", Instant.now().toString());
        putBytes(prefix + STATUS_FILE, objectMapper.writeValueAsBytes(status), "application/json");
    }

    /** Grabs a public poster JPEG from the source before the raw file is deleted. */
    private String extractPoster(String sourceKey) {
        Path frame = null;
        try {
            frame = Files.createTempFile("vpc-poster-", ".jpg");
            String url = presignGetUrl(sourceKey, internalEndpoint).toString();
            boolean extracted = extractFrame(url, frame, "3");
            if (!extracted || Files.size(frame) == 0) {
                extracted = extractFrame(url, frame, "0");
            }
            if (!extracted || Files.size(frame) == 0) {
                return null;
            }
            return storeProcessed("photo/posters/", Files.readAllBytes(frame)).publicUrl();
        } catch (Exception e) {
            LOGGER.warnf(e, "Cannot extract poster from %s", sourceKey);
            return null;
        } finally {
            if (frame != null) {
                try {
                    Files.deleteIfExists(frame);
                } catch (Exception ignored) {
                    // temp cleanup is best-effort
                }
            }
        }
    }

    private JsonNode readJson(String key) {
        try {
            var bytes = s3Client.getObjectAsBytes(r -> r.bucket(bucket).key(key)).asByteArray();
            return objectMapper.readTree(bytes);
        } catch (NoSuchKeyException e) {
            return null;
        } catch (Exception e) {
            LOGGER.warnf(e, "Cannot read S3 JSON %s", key);
            return null;
        }
    }

    private void putBytes(String key, byte[] bytes, String contentType) {
        s3Client.putObject(r -> r.bucket(bucket).key(key).contentType(contentType).build(),
                RequestBody.fromBytes(bytes));
    }

    private void deleteObject(String key) {
        if (key == null || key.isBlank()) {
            return;
        }
        try {
            s3Client.deleteObject(r -> r.bucket(bucket).key(key));
        } catch (Exception e) {
            LOGGER.warnf(e, "Cannot delete S3 object %s", key);
        }
    }

    private void deletePrefix(String prefix) {
        String token = null;
        do {
            var response = s3Client.listObjectsV2(ListObjectsV2Request.builder()
                    .bucket(bucket)
                    .prefix(prefix)
                    .continuationToken(token)
                    .build());
            for (var object : response.contents()) {
                s3Client.deleteObject(r -> r.bucket(bucket).key(object.key()));
            }
            token = Boolean.TRUE.equals(response.isTruncated()) ? response.nextContinuationToken() : null;
        } while (token != null);
    }

    private String hlsObjectId(String objectId) {
        if (objectId == null || !OBJECT_ID.matcher(objectId).matches()) {
            throw new BadRequestException("objectId must match [A-Za-z0-9_-]{1,64}");
        }
        return objectId;
    }

    private String hlsPrefix(String objectId) {
        return "video/" + hlsObjectId(objectId) + "/hls/";
    }

    private static long parseBitrate(String value) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        String normalized = value.trim().toLowerCase();
        long multiplier = 1;
        if (normalized.endsWith("k")) {
            multiplier = 1_000;
            normalized = normalized.substring(0, normalized.length() - 1);
        } else if (normalized.endsWith("m")) {
            multiplier = 1_000_000;
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        try {
            return Math.round(Double.parseDouble(normalized) * multiplier);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String escapeQuotes(String value) {
        return value == null ? "" : value.replace("\"", "'");
    }

    private static String tail(String output) {
        if (output == null) {
            return "";
        }
        return output.length() > 400 ? output.substring(output.length() - 400) : output;
    }

    private static String messageOf(Exception e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : tail(e.getMessage());
    }

    private static void deleteDirectory(Path dir) {
        if (dir == null) {
            return;
        }
        try (var paths = Files.walk(dir)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // temp cleanup is best-effort
                }
            });
        } catch (Exception ignored) {
            // temp cleanup is best-effort
        }
    }

    public static class Manifest {
        public boolean videoReady;
        public Long durationSeconds;
        public Integer height;
        public List<AudioTrack> audioTracks = new ArrayList<>();
    }

    public static class AudioTrack {
        public String id;
        public String name;
        public String language;
        public String path;
        public boolean isDefault;
    }

    private static void requireKey(String key) {
        if (key == null || key.isBlank()) {
            throw new BadRequestException("audioKey (source object key) is required");
        }
    }

    private MediaResponse.MediaUrl toUrl(String key, String url, MediaUrlType type) {
        return MediaResponse.MediaUrl.builder()
                .key(key)
                .url(url)
                // photos and HLS playlists are anonymously readable (s3.json),
                // so they get a permanent URL that can be stored in the DB
                .publicUrl(type == MediaUrlType.PHOTO || type == MediaUrlType.HLS ? publicUrl(key) : null)
                .type(type)
                .expiresIn(Duration.ofMinutes(ttlMinutes).toSeconds())
                .build();
    }

    private String publicUrl(String key) {
        var endpoint = endpointForKey(key);
        var base = endpoint.endsWith("/") ? endpoint.substring(0, endpoint.length() - 1) : endpoint;
        return base + "/" + bucket + "/" + key;
    }

    private String prefix(MediaRequest request) {
        if (request.kind() == null) {
            throw new BadRequestException("kind is required");
        }
        if (request.objectId() == null || request.objectId().isBlank()) {
            throw new BadRequestException("objectId is required");
        }
        return request.kind().name().toLowerCase() + "/" + request.objectId() + "/";
    }

    private String extension(String contentType) {
        return EXTENSIONS.getOrDefault(contentType.split(";")[0].trim().toLowerCase(), "bin");
    }

    private MediaUrlType typeForKey(String key) {
        var lower = key.toLowerCase();
        return lower.endsWith(".mp4") || lower.endsWith(".webm") || lower.endsWith(".mov") || lower.endsWith(".mkv")
                ? MediaUrlType.VIDEO
                : MediaUrlType.AUDIO;
    }

    private Duration ttl() {
        return Duration.ofMinutes(ttlMinutes);
    }
}

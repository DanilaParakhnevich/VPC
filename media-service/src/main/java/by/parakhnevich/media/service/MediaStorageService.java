package by.parakhnevich.media.service;

import by.parakhnevich.common.dto.request.media.MediaRequest;
import by.parakhnevich.common.dto.request.music.TrackRequest;
import by.parakhnevich.common.dto.response.media.MediaResponse;
import by.parakhnevich.common.dto.response.media.MediaResponse.MediaUrlType;
import by.parakhnevich.media.service.exception.BadRequestException;
import by.parakhnevich.media.utils.CustomObjectMapper;
import com.drew.imaging.ImageMetadataReader;
import com.drew.metadata.exif.ExifIFD0Directory;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.reactive.messaging.Channel;
import org.eclipse.microprofile.reactive.messaging.Emitter;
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

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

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

    private static final Set<String> VIDEO_EXTENSIONS = Set.of(
            "mkv", "mp4", "webm", "avi", "mov", "m4v", "ts", "m2ts", "wmv", "flv", "mpg", "mpeg", "ogv");

    private static final Map<String, String> VIDEO_CONTENT_TYPES = Map.ofEntries(
            Map.entry("mkv", "video/x-matroska"),
            Map.entry("mp4", "video/mp4"),
            Map.entry("m4v", "video/mp4"),
            Map.entry("webm", "video/webm"),
            Map.entry("avi", "video/x-msvideo"),
            Map.entry("mov", "video/quicktime"),
            Map.entry("ts", "video/mp2t"),
            Map.entry("m2ts", "video/mp2t"),
            Map.entry("wmv", "video/x-ms-wmv"),
            Map.entry("flv", "video/x-flv"),
            Map.entry("mpg", "video/mpeg"),
            Map.entry("mpeg", "video/mpeg"),
            Map.entry("ogv", "video/ogg"));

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
    @ConfigProperty(name = "media.image.jpeg-quality", defaultValue = "0.85")
    double imageJpegQuality;

    /** Root of the read-only torrent downloads mount, see docker-compose. */
    @ConfigProperty(name = "media.imports.root", defaultValue = "/downloads")
    String importsRoot;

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

    @ConfigProperty(name = "media.audio.compress-enabled", defaultValue = "true")
    boolean audioCompressEnabled;
    @ConfigProperty(name = "media.audio.compress-level", defaultValue = "8")
    int audioCompressLevel;
    @ConfigProperty(name = "media.audio.compress-timeout-seconds", defaultValue = "1800")
    long audioCompressTimeoutSeconds;
    @ConfigProperty(name = "media.audio.compress-threads", defaultValue = "1")
    int audioCompressThreads;
    @ConfigProperty(name = "media.audio.swap-timeout-minutes", defaultValue = "10")
    long swapTimeoutMinutes;

    @ConfigProperty(name = "media.export.enabled", defaultValue = "true")
    boolean exportEnabled;
    @ConfigProperty(name = "media.export.threads", defaultValue = "1")
    int exportThreads;
    @ConfigProperty(name = "media.export.track-timeout-seconds", defaultValue = "900")
    long exportTrackTimeoutSeconds;

    @Inject
    @Channel("music-request")
    Emitter<String> musicRequestEmitter;

    @Inject
    CustomObjectMapper objectMapper;

    private final Map<String, S3Presigner> presigners = new ConcurrentHashMap<>();
    private final Map<String, PendingSwap> pendingSwaps = new ConcurrentHashMap<>();
    private final Map<String, Boolean> activeExports = new ConcurrentHashMap<>();
    private ExecutorService transcodeExecutor;
    private ExecutorService compressExecutor;
    private ExecutorService exportExecutor;
    private ScheduledExecutorService swapTimeoutExecutor;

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
        compressExecutor = Executors.newFixedThreadPool(Math.max(1, audioCompressThreads), runnable -> {
            var thread = new Thread(runnable, "flac-compressor");
            thread.setDaemon(true);
            return thread;
        });
        exportExecutor = Executors.newFixedThreadPool(Math.max(1, exportThreads), runnable -> {
            var thread = new Thread(runnable, "release-exporter");
            thread.setDaemon(true);
            return thread;
        });
        swapTimeoutExecutor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            var thread = new Thread(runnable, "flac-swap-timeout");
            thread.setDaemon(true);
            return thread;
        });
    }

    void shutdown(@Observes ShutdownEvent event) {
        if (transcodeExecutor != null) {
            transcodeExecutor.shutdownNow();
        }
        if (compressExecutor != null) {
            compressExecutor.shutdownNow();
        }
        if (exportExecutor != null) {
            exportExecutor.shutdownNow();
        }
        if (swapTimeoutExecutor != null) {
            swapTimeoutExecutor.shutdownNow();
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
     * Copies a downloaded torrent (a single file or a folder) into S3 so it can be
     * attached to a movie/episode exactly like a browser upload. The local file is left
     * in place — it disappears together with the torrent when the user asks for it.
     */
    public MediaResponse importVideoFile(MediaRequest request) {
        String sourcePath = request.sourcePath();
        if (sourcePath == null || sourcePath.isBlank()) {
            throw new BadRequestException("sourcePath is required");
        }
        Path source = resolveImportSource(sourcePath);
        String extension = extensionOf(source.getFileName().toString());
        String key = "video/imported/" + UUID.randomUUID() + "." + extension;
        String contentType = VIDEO_CONTENT_TYPES.getOrDefault(extension, "application/octet-stream");
        try {
            s3Client.putObject(
                    r -> r.bucket(bucket).key(key).contentType(contentType).build(),
                    RequestBody.fromFile(source));
        } catch (Exception e) {
            LOGGER.warnf(e, "Cannot import %s", source);
            throw new BadRequestException("Cannot copy " + source.getFileName() + " to storage: " + e.getMessage());
        }
        LOGGER.infof("Imported %s -> %s", source, key);
        return MediaResponse.builder()
                .urls(List.of(presignGet(key, MediaUrlType.VIDEO)))
                .durationSeconds(probeDuration(key))
                .build();
    }

    private Path resolveImportSource(String requested) {
        Path root;
        try {
            root = Path.of(importsRoot).toRealPath();
        } catch (IOException e) {
            throw new BadRequestException("Downloads directory is not mounted: " + importsRoot);
        }
        Path target;
        try {
            target = Path.of(requested).toAbsolutePath().normalize();
            if (!Files.exists(target)) {
                throw new BadRequestException("Downloaded file not found: " + requested);
            }
            target = target.toRealPath();
        } catch (InvalidPathException e) {
            throw new BadRequestException("Invalid source path");
        } catch (IOException e) {
            throw new BadRequestException("Downloaded file not found: " + requested);
        }
        if (!target.startsWith(root)) {
            throw new BadRequestException("Downloaded file is outside " + importsRoot);
        }
        if (Files.isDirectory(target)) {
            return largestVideo(target);
        }
        if (!isVideoFile(target)) {
            throw new BadRequestException("Not a video file: " + target.getFileName());
        }
        return target;
    }

    private Path largestVideo(Path directory) {
        try (var files = Files.walk(directory)) {
            return files.filter(Files::isRegularFile)
                    .filter(MediaStorageService::isVideoFile)
                    .max(Comparator.comparingLong(file -> file.toFile().length()))
                    .orElseThrow(() -> new BadRequestException("No video file in " + directory.getFileName()));
        } catch (IOException e) {
            throw new BadRequestException("Cannot scan " + directory.getFileName() + ": " + e.getMessage());
        }
    }

    private static boolean isVideoFile(Path file) {
        return VIDEO_EXTENSIONS.contains(extensionOf(file.getFileName().toString()));
    }

    private static String extensionOf(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 || dot == name.length() - 1 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /**
     * Downloads an uploaded image, resizes it to the requested preset (square/2:3/16:9
     * presets are center-cropped, {@code photo} keeps the full frame) and stores the
     * JPEG under the anonymous-read photo/ prefix.
     */
    public List<MediaResponse.MediaUrl> processImage(String key, String presetName) {
        requireKey(key);
        ImagePreset preset = ImagePreset.from(presetName);
        try (var object = s3Client.getObject(r -> r.bucket(bucket).key(key))) {
            byte[] original = object.readAllBytes();
            var source = ImageIO.read(new ByteArrayInputStream(original));
            if (source == null) {
                throw new BadRequestException("Unsupported image format: " + key);
            }
            source = applyOrientation(source, exifOrientation(original));
            var resized = resize(source, preset);
            var bytes = encodeJpeg(resized);
            return List.of(storeProcessed(preset.prefix(), bytes, resized.getWidth(), resized.getHeight()));
        } catch (BadRequestException e) {
            throw e;
        } catch (Exception e) {
            LOGGER.warnf(e, "Cannot process image %s", key);
            throw new BadRequestException("Cannot process image " + key + ": " + e.getMessage());
        }
    }

    /** Browsers honour EXIF orientation; ImageIO does not, so rotate before stripping it. */
    private int exifOrientation(byte[] original) {
        try {
            var metadata = ImageMetadataReader.readMetadata(new ByteArrayInputStream(original));
            var directory = metadata.getFirstDirectoryOfType(ExifIFD0Directory.class);
            if (directory != null && directory.containsTag(ExifIFD0Directory.TAG_ORIENTATION)) {
                return directory.getInt(ExifIFD0Directory.TAG_ORIENTATION);
            }
        } catch (Exception e) {
            LOGGER.debugf(e, "No EXIF metadata");
        }
        return 1;
    }

    private BufferedImage applyOrientation(BufferedImage source, int orientation) {
        if (orientation <= 1 || orientation > 8) {
            return source;
        }
        int width = source.getWidth();
        int height = source.getHeight();
        boolean swap = orientation >= 5;
        var rotated = new BufferedImage(swap ? height : width, swap ? width : height,
                BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int rgb = source.getRGB(x, y);
                switch (orientation) {
                    case 2 -> rotated.setRGB(width - 1 - x, y, rgb);
                    case 3 -> rotated.setRGB(width - 1 - x, height - 1 - y, rgb);
                    case 4 -> rotated.setRGB(x, height - 1 - y, rgb);
                    case 5 -> rotated.setRGB(y, x, rgb);
                    case 6 -> rotated.setRGB(height - 1 - y, x, rgb);
                    case 7 -> rotated.setRGB(height - 1 - y, width - 1 - x, rgb);
                    case 8 -> rotated.setRGB(y, width - 1 - x, rgb);
                    default -> {
                    }
                }
            }
        }
        return rotated;
    }

    private BufferedImage resize(BufferedImage source, ImagePreset preset) {
        BufferedImage framed = preset.crop() ? centerCrop(source, preset.width(), preset.height()) : source;

        int maxWidth = Math.min(preset.width(), framed.getWidth());
        int maxHeight = Math.min(preset.height(), framed.getHeight());
        double scale = Math.min(1, Math.min(
                maxWidth / (double) framed.getWidth(),
                maxHeight / (double) framed.getHeight()));
        int width = Math.max(1, (int) Math.round(framed.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(framed.getHeight() * scale));

        // halve large images step by step before the final draw: a single bilinear
        // downscale from 6000px loses noticeably more detail than progressive halving
        BufferedImage step = framed;
        while (step.getWidth() / 2 >= width && step.getHeight() / 2 >= height) {
            step = drawTo(step, step.getWidth() / 2, step.getHeight() / 2);
        }
        return drawTo(step, width, height);
    }

    private BufferedImage centerCrop(BufferedImage source, int targetWidth, int targetHeight) {
        double targetRatio = targetWidth / (double) targetHeight;
        int width = source.getWidth();
        int height = source.getHeight();
        if (width / (double) height > targetRatio) {
            width = Math.max(1, (int) Math.round(height * targetRatio));
        } else {
            height = Math.max(1, (int) Math.round(width / targetRatio));
        }
        int x = (source.getWidth() - width) / 2;
        int y = (source.getHeight() - height) / 2;
        return source.getSubimage(x, y, width, height);
    }

    private BufferedImage drawTo(BufferedImage source, int width, int height) {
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
        return scaled;
    }

    private byte[] encodeJpeg(BufferedImage image) throws IOException {
        var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try {
            var params = writer.getDefaultWriteParam();
            params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            params.setCompressionQuality((float) Math.min(1, Math.max(0.1, imageJpegQuality)));
            var bytes = new ByteArrayOutputStream();
            try (var output = ImageIO.createImageOutputStream(bytes)) {
                writer.setOutput(output);
                writer.write(null, new IIOImage(image, null, null), params);
            }
            return bytes.toByteArray();
        } finally {
            writer.dispose();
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
        return storeProcessed(prefix, bytes, null, null);
    }

    private MediaResponse.MediaUrl storeProcessed(String prefix, byte[] bytes,
                                                  Integer width, Integer height) {
        var key = prefix + UUID.randomUUID() + ".jpg";
        s3Client.putObject(
                r -> r.bucket(bucket).key(key).contentType("image/jpeg").build(),
                RequestBody.fromBytes(bytes));
        return presignGet(key, MediaUrlType.PHOTO).withWidth(width).withHeight(height);
    }

    // ---------------------------------------------------------------------
    // Lossless audio compression: WAV/AIFF attachments become FLAC
    // ---------------------------------------------------------------------

    /**
     * Queues a background FLAC conversion of an uncompressed attachment. Already
     * compressed formats (MP3, M4A, OGG, FLAC) cannot be compressed without quality
     * loss, so they are skipped. The track key is swapped only after the converted
     * object is uploaded, and the source is deleted only after music-service confirms
     * the swap (expected-key update, so a concurrently replaced track is never touched).
     */
    public MediaResponse compressAudio(MediaRequest request) {
        if (!audioCompressEnabled) {
            throw new BadRequestException("Audio compression is disabled");
        }
        String sourceKey = request.audioKey();
        requireKey(sourceKey);
        long trackId = parseTrackId(request.objectId());
        if (!isUncompressedAudio(sourceKey)) {
            LOGGER.infof("FLAC: skipping %s (already compressed or not WAV/AIFF)", sourceKey);
            return MediaResponse.builder().urls(List.of()).message("SKIPPED").build();
        }
        compressExecutor.submit(() -> convertToFlac(trackId, sourceKey));
        return MediaResponse.builder().urls(List.of()).message("PROCESSING").build();
    }

    /**
     * Runs on the music-response channel: either deletes the source object (the swap was
     * applied) or the converted copy (the track now points to something else).
     */
    public void onMusicResponse(String payload) {
        try {
            JsonNode node = objectMapper.readTree(payload);
            String requestId = node.path("requestId").asText(null);
            if (requestId == null) {
                return;
            }
            PendingSwap swap = pendingSwaps.remove(requestId);
            if (swap == null) {
                return;
            }
            boolean applied = "OK".equalsIgnoreCase(node.path("responseCode").asText(""))
                    && swap.convertedKey().equals(node.path("trackPathId").asText(null));
            if (applied) {
                deleteObject(swap.sourceKey());
                LOGGER.infof("FLAC: track %d now uses %s; deleted source %s",
                        swap.trackId(), swap.convertedKey(), swap.sourceKey());
            } else {
                deleteObject(swap.convertedKey());
                LOGGER.warnf("FLAC: track %d was not switched to %s (reply %s); removed the converted copy",
                        swap.trackId(), swap.convertedKey(), node.path("responseCode").asText("?"));
            }
        } catch (Exception e) {
            LOGGER.warnf(e, "FLAC: cannot handle a music-service reply");
        }
    }

    private void convertToFlac(long trackId, String sourceKey) {
        Path flac = null;
        String convertedKey = null;
        boolean swapSent = false;
        try {
            flac = Files.createTempFile("vpc-flac-", ".flac");
            LOGGER.infof("FLAC: converting track %d source %s", trackId, sourceKey);
            runFfmpeg(List.of(
                    ffmpegPath, "-y", "-loglevel", "error", "-nostdin",
                    "-i", presignGetUrl(sourceKey, internalEndpoint).toString(),
                    "-map", "0:a:0",
                    "-map_metadata", "0",
                    "-c:a", "flac",
                    "-compression_level", String.valueOf(audioCompressLevel),
                    "-f", "flac",
                    flac.toString()),
                    audioCompressTimeoutSeconds);
            if (Files.size(flac) == 0) {
                throw new BadRequestException("ffmpeg produced an empty FLAC for " + sourceKey);
            }

            convertedKey = flacKeyFor(sourceKey);
            String key = convertedKey;
            s3Client.putObject(
                    r -> r.bucket(bucket).key(key).contentType("audio/flac").build(),
                    RequestBody.fromFile(flac));
            requestTrackPathSwap(trackId, sourceKey, convertedKey);
            swapSent = true;
            LOGGER.infof("FLAC: track %d converted %s -> %s (%d bytes)",
                    trackId, sourceKey, convertedKey, Files.size(flac));
        } catch (Exception e) {
            LOGGER.warnf(e, "FLAC: conversion failed for %s", sourceKey);
            if (!swapSent && convertedKey != null) {
                deleteObject(convertedKey);
            }
        } finally {
            if (flac != null) {
                try {
                    Files.deleteIfExists(flac);
                } catch (IOException ignored) {
                    // temp cleanup is best-effort
                }
            }
        }
    }

    private void requestTrackPathSwap(long trackId, String sourceKey, String convertedKey)
            throws JsonProcessingException {
        var request = TrackRequest.Update.builder()
                .id(trackId)
                .updates(Map.of("trackPathId", convertedKey))
                .expectedTrackPathId(sourceKey)
                .build();
        pendingSwaps.put(request.requestId(), new PendingSwap(trackId, sourceKey, convertedKey));
        swapTimeoutExecutor.schedule(() -> {
            if (pendingSwaps.remove(request.requestId()) != null) {
                // both objects are kept: the source is still referenced, the copy may be retried later
                LOGGER.warnf("FLAC: no reply from music-service for track %d; kept %s and %s",
                        trackId, sourceKey, convertedKey);
            }
        }, swapTimeoutMinutes, TimeUnit.MINUTES);
        musicRequestEmitter.send(objectMapper.writeValueAsString(request));
    }

    private static long parseTrackId(String objectId) {
        try {
            return Long.parseLong(objectId);
        } catch (Exception e) {
            throw new BadRequestException("objectId (track id) is required");
        }
    }

    private static boolean isUncompressedAudio(String key) {
        String lower = key.toLowerCase();
        return lower.endsWith(".wav") || lower.endsWith(".wave")
                || lower.endsWith(".aif") || lower.endsWith(".aiff") || lower.endsWith(".aifc");
    }

    private static String flacKeyFor(String sourceKey) {
        int slash = sourceKey.lastIndexOf('/');
        String dir = slash >= 0 ? sourceKey.substring(0, slash + 1) : "";
        return dir + UUID.randomUUID() + ".flac";
    }

    private record PendingSwap(long trackId, String sourceKey, String convertedKey) {
    }

    // ---------------------------------------------------------------------
    // Release export: tagged audio files packed into a single ZIP
    // ---------------------------------------------------------------------

    /**
     * Queues background packaging of a release: every entry is remuxed with ffmpeg
     * (stream copy, no re-encode) with title/artist/album/track tags, then all files
     * are zipped and stored under exports/collection/&lt;id&gt;/. Progress and the
     * resulting key are kept in status.json and polled via EXPORT_STATUS.
     */
    public MediaResponse exportCollection(MediaRequest request) {
        if (!exportEnabled) {
            throw new BadRequestException("Release export is disabled");
        }
        String objectId = hlsObjectId(request.objectId());
        List<MediaRequest.ExportEntry> entries = request.exportEntries() == null
                ? List.of()
                : request.exportEntries().stream()
                        .filter(entry -> entry.audioKey() != null && !entry.audioKey().isBlank())
                        .toList();
        if (entries.isEmpty()) {
            throw new BadRequestException("exportEntries are required");
        }
        String archiveName = sanitizeFileName(
                request.archiveName() == null || request.archiveName().isBlank()
                        ? "release-" + objectId : request.archiveName());

        String prefix = exportPrefix(objectId);
        if (activeExports.putIfAbsent(objectId, Boolean.TRUE) != null) {
            return MediaResponse.builder().exportState("PROCESSING").exportProgress(0).build();
        }
        try {
            deletePrefix(prefix + "archive/");
            writeExportStatus(prefix, "PROCESSING", "queued", 0, null, entries.size());
        } catch (Exception e) {
            LOGGER.warnf(e, "Cannot initialise export status %s", prefix);
        }
        exportExecutor.submit(() -> runExport(prefix, archiveName, entries));
        return MediaResponse.builder().exportState("PROCESSING").exportProgress(0).build();
    }

    public MediaResponse exportStatus(MediaRequest request) {
        String objectId = hlsObjectId(request.objectId());
        String prefix = exportPrefix(objectId);

        JsonNode status = readJson(prefix + STATUS_FILE);
        if (status == null) {
            return MediaResponse.builder().exportState("NONE").build();
        }
        String state = status.path("state").asText("PROCESSING");
        String message = status.hasNonNull("message") ? status.path("message").asText() : null;
        Integer progress = status.hasNonNull("progress") ? status.path("progress").asInt() : null;
        String archiveKey = status.hasNonNull("archiveKey") ? status.path("archiveKey").asText() : null;

        List<MediaResponse.MediaUrl> urls = new ArrayList<>();
        if ("READY".equals(state) && archiveKey != null) {
            urls.add(presignGet(archiveKey, MediaUrlType.ARCHIVE));
        }
        return MediaResponse.builder()
                .urls(urls)
                .exportState(state)
                .exportProgress(progress)
                .message(message)
                .build();
    }

    private void runExport(String prefix, String archiveName, List<MediaRequest.ExportEntry> entries) {
        String objectId = prefix;
        Path work = null;
        int exported = 0;
        try {
            work = Files.createTempDirectory("vpc-export-");
            Path tracksDir = Files.createDirectories(work.resolve("tracks"));
            List<Path> tracks = new ArrayList<>();
            int total = entries.size();

            LOGGER.infof("EXPORT: packaging %d tracks into %s.zip", total, archiveName);
            for (int i = 0; i < total; i++) {
                var entry = entries.get(i);
                Path file = exportTrack(entry, tracksDir, i + 1, total);
                if (file != null) {
                    tracks.add(file);
                    exported++;
                }
                int progress = Math.round(100f * (i + 1) / total);
                writeExportStatus(prefix, "PROCESSING",
                        exported + " of " + total + " tracks packed", progress, null, total);
            }
            if (tracks.isEmpty()) {
                throw new BadRequestException("No track could be exported");
            }

            Path zip = work.resolve("archive.zip");
            try (var out = new ZipOutputStream(Files.newOutputStream(zip))) {
                for (Path track : tracks) {
                    out.putNextEntry(new ZipEntry(track.getFileName().toString()));
                    Files.copy(track, out);
                    out.closeEntry();
                }
            }

            String archiveKey = prefix + "archive/" + UUID.randomUUID() + "/" + archiveName + ".zip";
            s3Client.putObject(
                    r -> r.bucket(bucket).key(archiveKey).contentType("application/zip").build(),
                    RequestBody.fromFile(zip));
            String message = exported == total
                    ? "Ready"
                    : exported + " of " + total + " tracks exported";
            writeExportStatus(prefix, "READY", message, 100, archiveKey, total);
            LOGGER.infof("EXPORT: %s packaged from %d of %d tracks (%d bytes)",
                    archiveKey, exported, total, Files.size(zip));
        } catch (Exception e) {
            LOGGER.errorf(e, "EXPORT: failed for %s", objectId);
            writeExportStatus(prefix, "FAILED", messageOf(e), 0, null, entries.size());
        } finally {
            activeExports.remove(exportObjectIdOf(prefix));
            deleteDirectory(work);
        }
    }

    private Path exportTrack(MediaRequest.ExportEntry entry, Path dir, int number, int total) {
        String extension = audioExtension(entry.audioKey());
        String base = sanitizeFileName(entry.fileName() == null || entry.fileName().isBlank()
                ? "Track " + number : entry.fileName());
        Path target = dir.resolve(base + "." + extension);
        for (int suffix = 2; Files.exists(target); suffix++) {
            target = dir.resolve(base + " (" + suffix + ")." + extension);
        }

        try {
            List<String> command = new ArrayList<>(List.of(
                    ffmpegPath, "-y", "-loglevel", "error", "-nostdin",
                    "-i", presignGetUrl(entry.audioKey(), internalEndpoint).toString(),
                    "-map", "0:a:0",
                    "-map_metadata", "-1",
                    "-c:a", "copy"));
            addTag(command, "title", entry.title());
            addTag(command, "artist", entry.artist());
            addTag(command, "album", entry.album());
            addTag(command, "album_artist", entry.albumArtist());
            addTag(command, "genre", entry.genre());
            addTag(command, "date", entry.date());
            if (entry.trackNumber() != null) {
                addTag(command, "track", entry.trackNumber() + "/" + total);
            }
            if ("mp3".equals(extension)) {
                // ID3v2.3 is what most players and tag editors expect
                command.add("-id3v2_version");
                command.add("3");
            }
            command.add(target.toString());
            runFfmpeg(command, exportTrackTimeoutSeconds);
            if (Files.size(target) > 0) {
                return target;
            }
        } catch (Exception e) {
            LOGGER.warnf(e, "EXPORT: cannot tag %s; copying it as is", entry.audioKey());
        }

        // fallback: untagged copy keeps the release complete even for exotic containers
        try {
            Files.deleteIfExists(target);
            try (var object = s3Client.getObject(r -> r.bucket(bucket).key(entry.audioKey()))) {
                Files.copy(object, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return Files.size(target) > 0 ? target : null;
        } catch (Exception e) {
            LOGGER.warnf(e, "EXPORT: cannot copy %s", entry.audioKey());
            return null;
        }
    }

    private static void addTag(List<String> command, String name, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        command.add("-metadata");
        command.add(name + "=" + value);
    }

    private void writeExportStatus(String prefix, String state, String message, Integer progress,
                                   String archiveKey, int totalTracks) {
        try {
            Map<String, Object> status = new LinkedHashMap<>();
            status.put("state", state);
            status.put("message", message);
            status.put("progress", progress);
            status.put("archiveKey", archiveKey);
            status.put("totalTracks", totalTracks);
            status.put("updatedAt", Instant.now().toString());
            putBytes(prefix + STATUS_FILE, objectMapper.writeValueAsBytes(status), "application/json");
        } catch (Exception e) {
            LOGGER.warnf(e, "EXPORT: cannot write status %s", prefix);
        }
    }

    private static String audioExtension(String key) {
        int dot = key.lastIndexOf('.');
        if (dot < 0 || dot == key.length() - 1) {
            return "bin";
        }
        String extension = key.substring(dot + 1).toLowerCase();
        if ("wave".equals(extension)) {
            return "wav";
        }
        return extension;
    }

    private static String sanitizeFileName(String value) {
        String cleaned = value
                .replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_")
                .replaceAll("\\s+", " ")
                .trim()
                .replaceAll("[. ]+$", "");
        if (cleaned.isEmpty()) {
            cleaned = "track";
        }
        return cleaned.length() > 120 ? cleaned.substring(0, 120).trim() : cleaned;
    }

    private static String exportPrefix(String objectId) {
        return "exports/collection/" + objectId + "/";
    }

    private static String exportObjectIdOf(String prefix) {
        // prefix = exports/collection/<id>/
        String trimmed = prefix.substring(0, prefix.length() - 1);
        return trimmed.substring(trimmed.lastIndexOf('/') + 1);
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

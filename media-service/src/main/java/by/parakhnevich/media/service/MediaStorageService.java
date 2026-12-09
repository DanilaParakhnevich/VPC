package by.parakhnevich.media.service;

import by.parakhnevich.common.dto.request.media.MediaRequest;
import by.parakhnevich.common.dto.response.media.MediaResponse;
import by.parakhnevich.common.dto.response.media.MediaResponse.MediaUrlType;
import by.parakhnevich.media.service.exception.BadRequestException;
import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Created by agallochum on 2026-12-08
 */
@ApplicationScoped
public class MediaStorageService {

    private static final Logger LOGGER = Logger.getLogger(MediaStorageService.class);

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

    private final Map<String, S3Presigner> presigners = new ConcurrentHashMap<>();

    @PostConstruct
    void initPresigners() {
        // presigned URLs are consumed outside the Docker network, so they are signed
        // against public endpoints rather than the internal one used by S3Client
        presignerFor(publicEndpoint);
        presignerFor(internalEndpoint);
        presignerFor(audioEndpoint());
        presignerFor(videoEndpoint());
        presignerFor(imageEndpoint());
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
        if (request.audioKey() == null || request.audioKey().isBlank()) {
            throw new BadRequestException("audioKey is required");
        }

        List<MediaResponse.MediaUrl> urls = new ArrayList<>();
        urls.add(presignGet(request.audioKey(), typeForKey(request.audioKey())));
        if (request.subtitleKey() != null && !request.subtitleKey().isBlank()) {
            urls.add(presignGet(request.subtitleKey(), MediaUrlType.SUBTITLE));
        }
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
        return presignerFor(endpoint).presignGetObject(GetObjectPresignRequest.builder()
                .signatureDuration(ttl())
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

    private MediaResponse.MediaUrl toUrl(String key, String url, MediaUrlType type) {
        return MediaResponse.MediaUrl.builder()
                .key(key)
                .url(url)
                // photos are anonymously readable (s3.json: Read:media/photo/*),
                // so they get a permanent URL that can be stored in the DB
                .publicUrl(type == MediaUrlType.PHOTO ? publicUrl(key) : null)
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

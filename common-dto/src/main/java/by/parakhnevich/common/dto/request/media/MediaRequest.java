package by.parakhnevich.common.dto.request.media;

import lombok.Builder;
import lombok.With;

import java.util.List;
import java.util.UUID;

/**
 * Created by agallochum on 2026-09-22
 */
@Builder
@With
public record MediaRequest(
        String requestId,
        Operation operation,
        MediaKind kind,
        String objectId,
        String contentType,
        String audioKey,
        String subtitleKey,
        Boolean withSubtitles,
        /** Output size for PROCESS_IMAGE: avatar, cover, poster, backdrop, thumb or photo. */
        String preset,
        /** Voiceover id used as the HLS audio rendition id (PACKAGE_AUDIO / DELETE_AUDIO). */
        String variantId,
        String language,
        String title,
        List<String> subtitleKeys,
        /** Archive name (without extension) for EXPORT_COLLECTION. */
        String archiveName,
        /** Tracks of the release archive; tags are written into each remuxed audio entry. */
        List<ExportEntry> exportEntries,
        /**
         * Local file or directory for IMPORT_VIDEO: a downloaded torrent path. A directory
         * is scanned for the largest video file.
         */
        String sourcePath
) {
    public MediaRequest {
        if (requestId == null) requestId = UUID.randomUUID().toString();
    }

    public enum Operation {
        CREATE_UPLOAD,
        /** Presigns a .vtt upload for a standalone subtitle record (objectId = subtitle id). */
        CREATE_SUBTITLE_UPLOAD,
        CREATE_DOWNLOAD,
        DELETE,
        PROBE,
        /** Resizes and re-encodes the image at audioKey to the size named by preset. */
        PROCESS_IMAGE,
        /** Extracts a JPEG poster frame from the video at audioKey. */
        PROCESS_VIDEO,
        /**
         * Copies a downloaded file at sourcePath into S3 under the video/ prefix and probes
         * its duration; the returned key is then attached like a normally uploaded video.
         */
        IMPORT_VIDEO,
        /**
         * Converts the uncompressed audio (WAV/AIFF) at audioKey to FLAC without quality loss
         * and asynchronously swaps the audio key of the track (objectId) to the converted copy.
         */
        COMPRESS_AUDIO,
        /**
         * Transcodes the uploaded source video at audioKey into a video-only HLS playlist
         * plus one HLS audio rendition for the original soundtrack. Deletes the source
         * object once packaging succeeds.
         */
        PACKAGE_VIDEO,
        /**
         * Extracts the first audio stream from the uploaded file at audioKey and adds it
         * as an HLS audio rendition identified by variantId (selected via HLS audio tracks).
         */
        PACKAGE_AUDIO,
        /** Returns the HLS packaging state and the master playlist URL once it is ready. */
        HLS_STATUS,
        /** Deletes every HLS object of the target (master, playlists, segments, manifest). */
        DELETE_HLS,
        /** Removes one HLS audio rendition and rebuilds the master playlist. */
        DELETE_AUDIO,
        /**
         * Builds a ZIP archive (archiveName) with every track of exportEntries, writing
         * title/artist/album/track tags into each file, and stores it under exports/.
         */
        EXPORT_COLLECTION,
        /** Returns the EXPORT_COLLECTION state and a presigned archive URL once it is ready. */
        EXPORT_STATUS
    }

    /**
     * One audio entry of a release archive. {@code fileName} is the name shown in the
     * archive without an extension; tags are applied with ffmpeg stream copy.
     */
    public record ExportEntry(
            String audioKey,
            String fileName,
            String title,
            String artist,
            String album,
            String albumArtist,
            String genre,
            Integer trackNumber,
            String date
    ) {
    }

    public enum MediaKind {
        MUSIC,
        VIDEO,
        PHOTO
    }
}

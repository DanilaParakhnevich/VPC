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
        /** Voiceover id used as the HLS audio rendition id (PACKAGE_AUDIO / DELETE_AUDIO). */
        String variantId,
        String language,
        String title,
        List<String> subtitleKeys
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
        /** Builds a JPEG thumbnail (max 640px wide) from the image at audioKey. */
        PROCESS_IMAGE,
        /** Extracts a JPEG poster frame from the video at audioKey. */
        PROCESS_VIDEO,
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
        DELETE_AUDIO
    }

    public enum MediaKind {
        MUSIC,
        VIDEO,
        PHOTO
    }
}

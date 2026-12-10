package by.parakhnevich.common.dto.response.media;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Builder;
import lombok.Getter;
import lombok.With;

import java.util.List;

/**
 * Created by agallochum on 2026-09-22
 */
@Builder
@With
public record MediaResponse(
        String requestId,
        ResponseCode responseCode,
        List<MediaUrl> urls,
        Long durationSeconds,
        String message,
        /** HLS packaging state: NONE, PROCESSING, READY or FAILED. */
        String hlsState,
        Integer hlsProgress,
        /** Release archive state: NONE, PROCESSING, READY or FAILED. */
        String exportState,
        /** Release archive progress in percent (0-100). */
        Integer exportProgress
) {
    public MediaResponse {
        if (responseCode == null) responseCode = ResponseCode.OK;
        if (urls == null) urls = List.of();
    }

    @JsonIgnore
    public boolean isSuccess() {
        return responseCode == ResponseCode.OK;
    }

    @Builder
    @With
    public record MediaUrl(
            String key,
            String url,
            String publicUrl,
            MediaUrlType type,
            long expiresIn,
            /** Pixel size of a processed image; null for other media. */
            Integer width,
            Integer height
    ) {
    }

    public enum MediaUrlType {
        AUDIO,
        SUBTITLE,
        VIDEO,
        PHOTO,
        /** HLS master playlist (public URL, no signature needed). */
        HLS,
        /** Release archive ZIP (presigned URL). */
        ARCHIVE
    }

    @Getter
    public enum ResponseCode {
        NOT_FOUND(404),
        BAD_REQUEST(400),
        TIMEOUT(408),
        OK(200);

        private final int code;

        ResponseCode(int code) {
            this.code = code;
        }
    }
}

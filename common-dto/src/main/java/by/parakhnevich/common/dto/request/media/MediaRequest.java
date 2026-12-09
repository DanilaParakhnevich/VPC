package by.parakhnevich.common.dto.request.media;

import lombok.Builder;
import lombok.With;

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
        Boolean withSubtitles
) {
    public MediaRequest {
        if (requestId == null) requestId = UUID.randomUUID().toString();
    }

    public enum Operation {
        CREATE_UPLOAD,
        CREATE_DOWNLOAD,
        DELETE,
        PROBE
    }

    public enum MediaKind {
        MUSIC,
        VIDEO,
        PHOTO
    }
}

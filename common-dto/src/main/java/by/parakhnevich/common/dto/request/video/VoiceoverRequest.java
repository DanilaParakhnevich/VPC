package by.parakhnevich.common.dto.request.video;

import lombok.Builder;
import lombok.With;

import java.util.Map;
import java.util.UUID;

/**
 * A voiceover (dub) variant of a movie or an episode. Exactly one of
 * movieId / episodeId must be set. A variant may carry a full video file
 * or an audio-only track, plus its own subtitles.
 */
public sealed interface VoiceoverRequest extends VideoRequest permits
        VoiceoverRequest.Create, VoiceoverRequest.GetById, VoiceoverRequest.GetAll,
        VoiceoverRequest.Update, VoiceoverRequest.Delete {

    @Builder
    @With
    record Create(
            String requestId,
            Long movieId,
            Long episodeId,
            String name,
            String language,
            String videoKey,
            String audioKey,
            String subtitleKey
    ) implements VoiceoverRequest {
        public Create {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record GetById(
            String requestId,
            Long id
    ) implements VoiceoverRequest {
        public GetById {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record GetAll(
            String requestId,
            Long movieId,
            Long episodeId
    ) implements VoiceoverRequest {
        public GetAll {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record Update(
            String requestId,
            Long id,
            Map<String, Object> updates
    ) implements VoiceoverRequest {
        public Update {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record Delete(
            String requestId,
            Long id
    ) implements VoiceoverRequest {
        public Delete {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }
}

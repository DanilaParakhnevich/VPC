package by.parakhnevich.common.dto.request.video;

import lombok.Builder;
import lombok.With;

import java.util.Map;
import java.util.UUID;

/**
 * A subtitle translation of a movie or an episode, independent of voiceovers.
 * Exactly one of movieId / episodeId must be set.
 */
public sealed interface SubtitleRequest extends VideoRequest permits
        SubtitleRequest.Create, SubtitleRequest.GetById, SubtitleRequest.GetAll,
        SubtitleRequest.Update, SubtitleRequest.Delete {

    @Builder
    @With
    record Create(
            String requestId,
            Long movieId,
            Long episodeId,
            String name,
            String language,
            String subtitleKey
    ) implements SubtitleRequest {
        public Create {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record GetById(
            String requestId,
            Long id
    ) implements SubtitleRequest {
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
    ) implements SubtitleRequest {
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
    ) implements SubtitleRequest {
        public Update {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record Delete(
            String requestId,
            Long id
    ) implements SubtitleRequest {
        public Delete {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }
}

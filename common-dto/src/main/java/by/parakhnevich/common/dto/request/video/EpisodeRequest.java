package by.parakhnevich.common.dto.request.video;

import lombok.Builder;
import lombok.With;

import java.util.Map;
import java.util.UUID;

/**
 * Created by agallochum on 2026-12-10
 */
public sealed interface EpisodeRequest extends VideoRequest permits
        EpisodeRequest.Create, EpisodeRequest.GetById, EpisodeRequest.GetAll,
        EpisodeRequest.Update, EpisodeRequest.Delete, EpisodeRequest.Rate, EpisodeRequest.GetRating {

    @Builder
    @With
    record Create(
            String requestId,
            Long seasonId,
            Integer number,
            String title,
            String description,
            String videoKey,
            String subtitleKey,
            Integer durationSeconds
    ) implements EpisodeRequest {
        public Create {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record GetById(
            String requestId,
            Long id
    ) implements EpisodeRequest {
        public GetById {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record GetAll(
            String requestId,
            Integer page,
            Integer size,
            Long seasonId,
            Long seriesId,
            String titleLike
    ) implements EpisodeRequest {
        public GetAll {
            if (requestId == null) requestId = UUID.randomUUID().toString();
            if (page == null) page = 0;
            if (size == null || size <= 0) size = 20;
        }
    }

    @Builder
    @With
    record Update(
            String requestId,
            Long id,
            Map<String, Object> updates
    ) implements EpisodeRequest {
        public Update {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record Delete(
            String requestId,
            Long id
    ) implements EpisodeRequest {
        public Delete {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record Rate(
            String requestId,
            Long episodeId,
            Long userId,
            Integer score
    ) implements EpisodeRequest {
        public Rate {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record GetRating(
            String requestId,
            Long episodeId,
            Long userId
    ) implements EpisodeRequest {
        public GetRating {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }
}

package by.parakhnevich.common.dto.request.video;

import lombok.Builder;
import lombok.With;

import java.util.Map;
import java.util.UUID;

/**
 * Created by agallochum on 2026-12-10
 */
public sealed interface SeriesRequest extends VideoRequest permits
        SeriesRequest.Create, SeriesRequest.GetById, SeriesRequest.GetAll,
        SeriesRequest.Update, SeriesRequest.Delete {

    @Builder
    @With
    record Create(
            String requestId,
            String title,
            String description,
            Integer startYear,
            Integer endYear,
            String posterUrl,
            String backdropUrl
    ) implements SeriesRequest {
        public Create {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record GetById(
            String requestId,
            Long id
    ) implements SeriesRequest {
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
            String titleLike
    ) implements SeriesRequest {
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
    ) implements SeriesRequest {
        public Update {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record Delete(
            String requestId,
            Long id
    ) implements SeriesRequest {
        public Delete {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }
}

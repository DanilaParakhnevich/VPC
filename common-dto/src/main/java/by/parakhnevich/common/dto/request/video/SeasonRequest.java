package by.parakhnevich.common.dto.request.video;

import lombok.Builder;
import lombok.With;

import java.util.Map;
import java.util.UUID;

/**
 * Created by agallochum on 2026-12-10
 */
public sealed interface SeasonRequest extends VideoRequest permits
        SeasonRequest.Create, SeasonRequest.GetById, SeasonRequest.GetAll,
        SeasonRequest.Update, SeasonRequest.Delete {

    @Builder
    @With
    record Create(
            String requestId,
            Long seriesId,
            Integer number,
            String title,
            String posterUrl
    ) implements SeasonRequest {
        public Create {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record GetById(
            String requestId,
            Long id
    ) implements SeasonRequest {
        public GetById {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record GetAll(
            String requestId,
            Long seriesId
    ) implements SeasonRequest {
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
    ) implements SeasonRequest {
        public Update {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record Delete(
            String requestId,
            Long id
    ) implements SeasonRequest {
        public Delete {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }
}

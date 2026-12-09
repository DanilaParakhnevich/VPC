package by.parakhnevich.common.dto.request.video;

import lombok.Builder;
import lombok.With;

import java.util.Map;
import java.util.UUID;

/**
 * Created by agallochum on 2026-12-10
 */
public sealed interface MovieRequest extends VideoRequest permits
        MovieRequest.Create, MovieRequest.GetById, MovieRequest.GetAll,
        MovieRequest.Update, MovieRequest.Delete, MovieRequest.Rate, MovieRequest.GetRating {

    @Builder
    @With
    record Create(
            String requestId,
            String title,
            String description,
            Integer releaseYear,
            String posterUrl,
            String backdropUrl,
            String videoKey,
            String subtitleKey,
            Integer durationSeconds
    ) implements MovieRequest {
        public Create {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record GetById(
            String requestId,
            Long id
    ) implements MovieRequest {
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
            String titleLike,
            Integer releaseYear
    ) implements MovieRequest {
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
    ) implements MovieRequest {
        public Update {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record Delete(
            String requestId,
            Long id
    ) implements MovieRequest {
        public Delete {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record Rate(
            String requestId,
            Long movieId,
            Long userId,
            Integer score
    ) implements MovieRequest {
        public Rate {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record GetRating(
            String requestId,
            Long movieId,
            Long userId
    ) implements MovieRequest {
        public GetRating {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }
}

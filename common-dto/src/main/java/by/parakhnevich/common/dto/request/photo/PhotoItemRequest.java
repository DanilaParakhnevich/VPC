package by.parakhnevich.common.dto.request.photo;

import lombok.Builder;
import lombok.With;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * Created by agallochum on 2026-12-10
 */
public sealed interface PhotoItemRequest extends PhotoRequest permits
        PhotoItemRequest.Create, PhotoItemRequest.GetById, PhotoItemRequest.GetAll,
        PhotoItemRequest.Update, PhotoItemRequest.Delete {

    @Builder
    @With
    record Create(
            String requestId,
            Long ownerId,
            Long albumId,
            String title,
            String description,
            String imageKey,
            String imageUrl,
            String thumbnailUrl,
            Integer width,
            Integer height,
            LocalDateTime takenAt
    ) implements PhotoItemRequest {
        public Create {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record GetById(
            String requestId,
            Long id
    ) implements PhotoItemRequest {
        public GetById {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record GetAll(
            String requestId,
            Long ownerId,
            Long albumId,
            Integer page,
            Integer size,
            String titleLike
    ) implements PhotoItemRequest {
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
    ) implements PhotoItemRequest {
        public Update {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record Delete(
            String requestId,
            Long id
    ) implements PhotoItemRequest {
        public Delete {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }
}

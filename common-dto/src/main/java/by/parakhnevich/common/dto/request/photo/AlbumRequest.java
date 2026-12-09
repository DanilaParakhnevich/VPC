package by.parakhnevich.common.dto.request.photo;

import lombok.Builder;
import lombok.With;

import java.util.Map;
import java.util.UUID;

/**
 * Created by agallochum on 2026-12-10
 */
public sealed interface AlbumRequest extends PhotoRequest permits
        AlbumRequest.Create, AlbumRequest.GetById, AlbumRequest.GetAll,
        AlbumRequest.Update, AlbumRequest.Delete {

    @Builder
    @With
    record Create(
            String requestId,
            Long ownerId,
            String title,
            String description,
            String coverUrl
    ) implements AlbumRequest {
        public Create {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record GetById(
            String requestId,
            Long id
    ) implements AlbumRequest {
        public GetById {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record GetAll(
            String requestId,
            Long ownerId,
            Integer page,
            Integer size,
            String titleLike
    ) implements AlbumRequest {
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
    ) implements AlbumRequest {
        public Update {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record Delete(
            String requestId,
            Long id
    ) implements AlbumRequest {
        public Delete {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }
}

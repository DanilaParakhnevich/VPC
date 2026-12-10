package by.parakhnevich.common.dto.request.music;

import lombok.Builder;
import lombok.With;

import java.util.List;
import java.util.UUID;

/**
 * Created by agallochum on 2026-09-23
 */
public sealed interface CollectionRequest extends MusicRequest permits
        CollectionRequest.Create, CollectionRequest.GetById, CollectionRequest.GetAll,
        CollectionRequest.Update, CollectionRequest.Delete, CollectionRequest.Export {

    @Builder
    @With
    record Create(
            String requestId,
            String title,
            String description,
            String collectionType,
            String imageUrl,
            List<Long> trackIds
    ) implements CollectionRequest {
        public Create {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record GetById(
            String requestId,
            Long id
    ) implements CollectionRequest {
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
            String collectionType
    ) implements CollectionRequest {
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
            java.util.Map<String, Object> updates
    ) implements CollectionRequest {
        public Update {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record Delete(
            String requestId,
            Long id
    ) implements CollectionRequest {
        public Delete {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    /** Loads the release with its tracks, bands and genres so an archive can be built. */
    @Builder
    @With
    record Export(
            String requestId,
            Long id
    ) implements CollectionRequest {
        public Export {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

}

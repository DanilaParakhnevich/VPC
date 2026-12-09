package by.parakhnevich.common.dto.request.music;

import lombok.Builder;
import lombok.With;

import java.util.List;
import java.util.UUID;

/**
 * Created by agallochum on 2026-09-23
 */
public sealed interface BandRequest extends MusicRequest permits
        BandRequest.Create, BandRequest.GetById, BandRequest.GetAll,
        BandRequest.Update, BandRequest.Delete {

    @Builder
    @With
    record Create(
            String requestId,
            String imageUrl,
            String name,
            String description,
            String geo,
            List<Long> musicianIds,
            List<Long> genreIds
    ) implements BandRequest {
        public Create {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record GetById(
            String requestId,
            Long id
    ) implements BandRequest {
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
            String nameLike,
            String geo
    ) implements BandRequest {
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
    ) implements BandRequest {
        public Update {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record Delete(
            String requestId,
            Long id
    ) implements BandRequest {
        public Delete {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

}

package by.parakhnevich.common.dto.request.music;

import lombok.Builder;
import lombok.With;

import java.util.Map;
import java.util.UUID;

/**
 * Created by agallochum on 2026-12-09
 */
public sealed interface PlaylistRequest extends MusicRequest permits
        PlaylistRequest.Create,
        PlaylistRequest.GetById,
        PlaylistRequest.GetByOwner,
        PlaylistRequest.Update,
        PlaylistRequest.Delete,
        PlaylistRequest.EnsureDefault,
        PlaylistRequest.Like,
        PlaylistRequest.Unlike,
        PlaylistRequest.AddTrack,
        PlaylistRequest.RemoveTrack,
        PlaylistRequest.Reorder {

    @Builder
    @With
    record Create(
            String requestId,
            Long ownerId,
            String title,
            String description,
            String imageUrl
    ) implements PlaylistRequest {
        public Create {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record GetById(
            String requestId,
            Long id,
            Long requesterId
    ) implements PlaylistRequest {
        public GetById {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record GetByOwner(
            String requestId,
            Long ownerId
    ) implements PlaylistRequest {
        public GetByOwner {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record Update(
            String requestId,
            Long id,
            Long requesterId,
            Map<String, Object> updates
    ) implements PlaylistRequest {
        public Update {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record Delete(
            String requestId,
            Long id,
            Long requesterId
    ) implements PlaylistRequest {
        public Delete {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record EnsureDefault(
            String requestId,
            Long ownerId
    ) implements PlaylistRequest {
        public EnsureDefault {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record Like(
            String requestId,
            Long ownerId,
            Long trackId
    ) implements PlaylistRequest {
        public Like {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record Unlike(
            String requestId,
            Long ownerId,
            Long trackId
    ) implements PlaylistRequest {
        public Unlike {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record AddTrack(
            String requestId,
            Long playlistId,
            Long requesterId,
            Long trackId,
            Integer position
    ) implements PlaylistRequest {
        public AddTrack {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record RemoveTrack(
            String requestId,
            Long playlistId,
            Long requesterId,
            Long trackId
    ) implements PlaylistRequest {
        public RemoveTrack {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }

    @Builder
    @With
    record Reorder(
            String requestId,
            Long playlistId,
            Long requesterId,
            Long trackId,
            int position
    ) implements PlaylistRequest {
        public Reorder {
            if (requestId == null) requestId = UUID.randomUUID().toString();
        }
    }
}

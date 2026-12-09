package by.parakhnevich.common.dto.response.photo;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import lombok.Builder;
import lombok.Getter;
import lombok.With;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Created by agallochum on 2026-12-10
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "responseType", visible = false)
@JsonSubTypes({
        @JsonSubTypes.Type(value = PhotoResponse.AlbumSingle.class, name = "ALBUM"),
        @JsonSubTypes.Type(value = PhotoResponse.PhotoSingle.class, name = "PHOTO"),
        @JsonSubTypes.Type(value = PhotoResponse.Page.class, name = "PAGE"),
        @JsonSubTypes.Type(value = PhotoResponse.Deleted.class, name = "DELETED"),
        @JsonSubTypes.Type(value = PhotoResponse.ErrorResponse.class, name = "ERROR"),
})
public sealed interface PhotoResponse permits
        PhotoResponse.AlbumSingle,
        PhotoResponse.PhotoSingle,
        PhotoResponse.Page,
        PhotoResponse.Deleted,
        PhotoResponse.ErrorResponse {

    String requestId();

    ResponseCode responseCode();

    LocalDateTime dateTime();

    @JsonIgnore
    default boolean isSuccess() {
        return responseCode() == ResponseCode.OK;
    }

    @Getter
    enum ResponseCode {
        NOT_FOUND(404),
        BAD_REQUEST(400),
        ALREADY_EXISTS(409),
        TIMEOUT(408),
        OK(200);

        private final int code;

        ResponseCode(int code) {
            this.code = code;
        }
    }

    @Builder
    @With
    record AlbumSingle(
            String requestId,
            Long id,
            Long ownerId,
            String title,
            String description,
            String coverUrl,
            long photoCount,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            ResponseCode responseCode,
            LocalDateTime dateTime
    ) implements PhotoResponse {
        public AlbumSingle {
            if (responseCode == null) responseCode = ResponseCode.OK;
            if (dateTime == null) dateTime = LocalDateTime.now();
        }
    }

    @Builder
    @With
    record PhotoSingle(
            String requestId,
            Long id,
            Long ownerId,
            Long albumId,
            String title,
            String description,
            String imageKey,
            String imageUrl,
            String thumbnailUrl,
            Integer width,
            Integer height,
            LocalDateTime takenAt,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            ResponseCode responseCode,
            LocalDateTime dateTime
    ) implements PhotoResponse {
        public PhotoSingle {
            if (responseCode == null) responseCode = ResponseCode.OK;
            if (dateTime == null) dateTime = LocalDateTime.now();
        }
    }

    @Builder
    @With
    record Page(
            String requestId,
            List<PhotoResponse> content,
            int page,
            int size,
            long totalElements,
            int totalPages,
            ResponseCode responseCode,
            LocalDateTime dateTime
    ) implements PhotoResponse {
        public Page {
            if (content == null) content = List.of();
            if (responseCode == null) responseCode = ResponseCode.OK;
            if (dateTime == null) dateTime = LocalDateTime.now();
        }
    }

    @Builder
    @With
    record Deleted(
            String requestId,
            Long id,
            String deletedEntity,
            ResponseCode responseCode,
            LocalDateTime dateTime
    ) implements PhotoResponse {
        public Deleted {
            if (responseCode == null) responseCode = ResponseCode.OK;
            if (dateTime == null) dateTime = LocalDateTime.now();
        }
    }

    @Builder
    @With
    record ErrorResponse(
            String requestId,
            ResponseCode responseCode,
            String message,
            LocalDateTime dateTime
    ) implements PhotoResponse {
        public ErrorResponse {
            if (responseCode == null) responseCode = ResponseCode.BAD_REQUEST;
            if (dateTime == null) dateTime = LocalDateTime.now();
        }
    }
}

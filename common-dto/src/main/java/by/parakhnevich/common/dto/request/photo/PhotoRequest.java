package by.parakhnevich.common.dto.request.photo;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * Created by agallochum on 2026-12-10
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "action", visible = false)
@JsonSubTypes({
        @JsonSubTypes.Type(value = AlbumRequest.Create.class, name = "ALBUM_CREATE"),
        @JsonSubTypes.Type(value = AlbumRequest.GetById.class, name = "ALBUM_GET_BY_ID"),
        @JsonSubTypes.Type(value = AlbumRequest.GetAll.class, name = "ALBUM_GET_ALL"),
        @JsonSubTypes.Type(value = AlbumRequest.Update.class, name = "ALBUM_UPDATE"),
        @JsonSubTypes.Type(value = AlbumRequest.Delete.class, name = "ALBUM_DELETE"),
        @JsonSubTypes.Type(value = PhotoItemRequest.Create.class, name = "PHOTO_CREATE"),
        @JsonSubTypes.Type(value = PhotoItemRequest.GetById.class, name = "PHOTO_GET_BY_ID"),
        @JsonSubTypes.Type(value = PhotoItemRequest.GetAll.class, name = "PHOTO_GET_ALL"),
        @JsonSubTypes.Type(value = PhotoItemRequest.Update.class, name = "PHOTO_UPDATE"),
        @JsonSubTypes.Type(value = PhotoItemRequest.Delete.class, name = "PHOTO_DELETE"),
})
public sealed interface PhotoRequest permits AlbumRequest, PhotoItemRequest {

    String requestId();
}

package by.parakhnevich.common.dto.request.music;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * Created by agallochum on 2026-09-23
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "entity", visible = false)
@JsonSubTypes({
        @JsonSubTypes.Type(value = BandRequest.Create.class, name = "BAND_CREATE"),
        @JsonSubTypes.Type(value = BandRequest.GetById.class, name = "BAND_GET_BY_ID"),
        @JsonSubTypes.Type(value = BandRequest.GetAll.class, name = "BAND_GET_ALL"),
        @JsonSubTypes.Type(value = BandRequest.Update.class, name = "BAND_UPDATE"),
        @JsonSubTypes.Type(value = BandRequest.Delete.class, name = "BAND_DELETE"),
        @JsonSubTypes.Type(value = TrackRequest.Create.class, name = "TRACK_CREATE"),
        @JsonSubTypes.Type(value = TrackRequest.GetById.class, name = "TRACK_GET_BY_ID"),
        @JsonSubTypes.Type(value = TrackRequest.GetAll.class, name = "TRACK_GET_ALL"),
        @JsonSubTypes.Type(value = TrackRequest.Update.class, name = "TRACK_UPDATE"),
        @JsonSubTypes.Type(value = TrackRequest.Delete.class, name = "TRACK_DELETE"),
        @JsonSubTypes.Type(value = GenreRequest.Create.class, name = "GENRE_CREATE"),
        @JsonSubTypes.Type(value = GenreRequest.GetById.class, name = "GENRE_GET_BY_ID"),
        @JsonSubTypes.Type(value = GenreRequest.GetAll.class, name = "GENRE_GET_ALL"),
        @JsonSubTypes.Type(value = GenreRequest.Update.class, name = "GENRE_UPDATE"),
        @JsonSubTypes.Type(value = GenreRequest.Delete.class, name = "GENRE_DELETE"),
        @JsonSubTypes.Type(value = MusicianRequest.Create.class, name = "MUSICIAN_CREATE"),
        @JsonSubTypes.Type(value = MusicianRequest.GetById.class, name = "MUSICIAN_GET_BY_ID"),
        @JsonSubTypes.Type(value = MusicianRequest.GetAll.class, name = "MUSICIAN_GET_ALL"),
        @JsonSubTypes.Type(value = MusicianRequest.Update.class, name = "MUSICIAN_UPDATE"),
        @JsonSubTypes.Type(value = MusicianRequest.Delete.class, name = "MUSICIAN_DELETE"),
        @JsonSubTypes.Type(value = CollectionRequest.Create.class, name = "COLLECTION_CREATE"),
        @JsonSubTypes.Type(value = CollectionRequest.GetById.class, name = "COLLECTION_GET_BY_ID"),
        @JsonSubTypes.Type(value = CollectionRequest.GetAll.class, name = "COLLECTION_GET_ALL"),
        @JsonSubTypes.Type(value = CollectionRequest.Update.class, name = "COLLECTION_UPDATE"),
        @JsonSubTypes.Type(value = CollectionRequest.Delete.class, name = "COLLECTION_DELETE"),
        @JsonSubTypes.Type(value = CollectionRequest.Export.class, name = "COLLECTION_EXPORT"),
        @JsonSubTypes.Type(value = PlaylistRequest.Create.class, name = "PLAYLIST_CREATE"),
        @JsonSubTypes.Type(value = PlaylistRequest.GetById.class, name = "PLAYLIST_GET_BY_ID"),
        @JsonSubTypes.Type(value = PlaylistRequest.GetByOwner.class, name = "PLAYLIST_GET_BY_OWNER"),
        @JsonSubTypes.Type(value = PlaylistRequest.Update.class, name = "PLAYLIST_UPDATE"),
        @JsonSubTypes.Type(value = PlaylistRequest.Delete.class, name = "PLAYLIST_DELETE"),
        @JsonSubTypes.Type(value = PlaylistRequest.EnsureDefault.class, name = "PLAYLIST_ENSURE_DEFAULT"),
        @JsonSubTypes.Type(value = PlaylistRequest.Like.class, name = "PLAYLIST_LIKE"),
        @JsonSubTypes.Type(value = PlaylistRequest.Unlike.class, name = "PLAYLIST_UNLIKE"),
        @JsonSubTypes.Type(value = PlaylistRequest.AddTrack.class, name = "PLAYLIST_ADD_TRACK"),
        @JsonSubTypes.Type(value = PlaylistRequest.RemoveTrack.class, name = "PLAYLIST_REMOVE_TRACK"),
        @JsonSubTypes.Type(value = PlaylistRequest.Reorder.class, name = "PLAYLIST_REORDER"),
})
public sealed interface MusicRequest permits BandRequest, TrackRequest, GenreRequest, MusicianRequest, CollectionRequest, PlaylistRequest {

    String requestId();

}

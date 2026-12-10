package by.parakhnevich.common.dto.request.video;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * Created by agallochum on 2026-12-10
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "action", visible = false)
@JsonSubTypes({
        @JsonSubTypes.Type(value = MovieRequest.Create.class, name = "MOVIE_CREATE"),
        @JsonSubTypes.Type(value = MovieRequest.GetById.class, name = "MOVIE_GET_BY_ID"),
        @JsonSubTypes.Type(value = MovieRequest.GetAll.class, name = "MOVIE_GET_ALL"),
        @JsonSubTypes.Type(value = MovieRequest.Update.class, name = "MOVIE_UPDATE"),
        @JsonSubTypes.Type(value = MovieRequest.Delete.class, name = "MOVIE_DELETE"),
        @JsonSubTypes.Type(value = MovieRequest.Rate.class, name = "MOVIE_RATE"),
        @JsonSubTypes.Type(value = MovieRequest.GetRating.class, name = "MOVIE_GET_RATING"),
        @JsonSubTypes.Type(value = SeriesRequest.Create.class, name = "SERIES_CREATE"),
        @JsonSubTypes.Type(value = SeriesRequest.GetById.class, name = "SERIES_GET_BY_ID"),
        @JsonSubTypes.Type(value = SeriesRequest.GetAll.class, name = "SERIES_GET_ALL"),
        @JsonSubTypes.Type(value = SeriesRequest.Update.class, name = "SERIES_UPDATE"),
        @JsonSubTypes.Type(value = SeriesRequest.Delete.class, name = "SERIES_DELETE"),
        @JsonSubTypes.Type(value = SeasonRequest.Create.class, name = "SEASON_CREATE"),
        @JsonSubTypes.Type(value = SeasonRequest.GetById.class, name = "SEASON_GET_BY_ID"),
        @JsonSubTypes.Type(value = SeasonRequest.GetAll.class, name = "SEASON_GET_ALL"),
        @JsonSubTypes.Type(value = SeasonRequest.Update.class, name = "SEASON_UPDATE"),
        @JsonSubTypes.Type(value = SeasonRequest.Delete.class, name = "SEASON_DELETE"),
        @JsonSubTypes.Type(value = EpisodeRequest.Create.class, name = "EPISODE_CREATE"),
        @JsonSubTypes.Type(value = EpisodeRequest.GetById.class, name = "EPISODE_GET_BY_ID"),
        @JsonSubTypes.Type(value = EpisodeRequest.GetAll.class, name = "EPISODE_GET_ALL"),
        @JsonSubTypes.Type(value = EpisodeRequest.Update.class, name = "EPISODE_UPDATE"),
        @JsonSubTypes.Type(value = EpisodeRequest.Delete.class, name = "EPISODE_DELETE"),
        @JsonSubTypes.Type(value = EpisodeRequest.Rate.class, name = "EPISODE_RATE"),
        @JsonSubTypes.Type(value = EpisodeRequest.GetRating.class, name = "EPISODE_GET_RATING"),
        @JsonSubTypes.Type(value = VoiceoverRequest.Create.class, name = "VOICEOVER_CREATE"),
        @JsonSubTypes.Type(value = VoiceoverRequest.GetById.class, name = "VOICEOVER_GET_BY_ID"),
        @JsonSubTypes.Type(value = VoiceoverRequest.GetAll.class, name = "VOICEOVER_GET_ALL"),
        @JsonSubTypes.Type(value = VoiceoverRequest.Update.class, name = "VOICEOVER_UPDATE"),
        @JsonSubTypes.Type(value = VoiceoverRequest.Delete.class, name = "VOICEOVER_DELETE"),
        @JsonSubTypes.Type(value = SubtitleRequest.Create.class, name = "SUBTITLE_CREATE"),
        @JsonSubTypes.Type(value = SubtitleRequest.GetById.class, name = "SUBTITLE_GET_BY_ID"),
        @JsonSubTypes.Type(value = SubtitleRequest.GetAll.class, name = "SUBTITLE_GET_ALL"),
        @JsonSubTypes.Type(value = SubtitleRequest.Update.class, name = "SUBTITLE_UPDATE"),
        @JsonSubTypes.Type(value = SubtitleRequest.Delete.class, name = "SUBTITLE_DELETE"),
})
public sealed interface VideoRequest permits
        MovieRequest, SeriesRequest, SeasonRequest, EpisodeRequest, VoiceoverRequest,
        SubtitleRequest {

    String requestId();
}

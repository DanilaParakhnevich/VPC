package by.parakhnevich.common.dto.response.video;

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
        @JsonSubTypes.Type(value = VideoResponse.MovieSingle.class, name = "MOVIE"),
        @JsonSubTypes.Type(value = VideoResponse.SeriesSingle.class, name = "SERIES"),
        @JsonSubTypes.Type(value = VideoResponse.SeasonSingle.class, name = "SEASON"),
        @JsonSubTypes.Type(value = VideoResponse.EpisodeSingle.class, name = "EPISODE"),
        @JsonSubTypes.Type(value = VideoResponse.VoiceoverSingle.class, name = "VOICEOVER"),
        @JsonSubTypes.Type(value = VideoResponse.SubtitleSingle.class, name = "SUBTITLE"),
        @JsonSubTypes.Type(value = VideoResponse.RatingSingle.class, name = "RATING"),
        @JsonSubTypes.Type(value = VideoResponse.Page.class, name = "PAGE"),
        @JsonSubTypes.Type(value = VideoResponse.Deleted.class, name = "DELETED"),
        @JsonSubTypes.Type(value = VideoResponse.ErrorResponse.class, name = "ERROR"),
})
public sealed interface VideoResponse permits
        VideoResponse.MovieSingle,
        VideoResponse.SeriesSingle,
        VideoResponse.SeasonSingle,
        VideoResponse.EpisodeSingle,
        VideoResponse.VoiceoverSingle,
        VideoResponse.SubtitleSingle,
        VideoResponse.RatingSingle,
        VideoResponse.Page,
        VideoResponse.Deleted,
        VideoResponse.ErrorResponse {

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
    record MovieSingle(
            String requestId,
            Long id,
            String title,
            String description,
            Integer releaseYear,
            String posterUrl,
            String backdropUrl,
            String videoKey,
            String subtitleKey,
            Integer durationSeconds,
            double averageRating,
            int ratingCount,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            ResponseCode responseCode,
            LocalDateTime dateTime
    ) implements VideoResponse {
        public MovieSingle {
            if (responseCode == null) responseCode = ResponseCode.OK;
            if (dateTime == null) dateTime = LocalDateTime.now();
        }
    }

    @Builder
    @With
    record SeriesSingle(
            String requestId,
            Long id,
            String title,
            String description,
            Integer startYear,
            Integer endYear,
            String posterUrl,
            String backdropUrl,
            List<SeasonSummary> seasons,
            int episodeCount,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            ResponseCode responseCode,
            LocalDateTime dateTime
    ) implements VideoResponse {
        public SeriesSingle {
            if (seasons == null) seasons = List.of();
            if (responseCode == null) responseCode = ResponseCode.OK;
            if (dateTime == null) dateTime = LocalDateTime.now();
        }
    }

    @Builder
    record SeasonSummary(
            Long id,
            Integer number,
            String title,
            String posterUrl,
            int episodeCount
    ) {
    }

    @Builder
    @With
    record SeasonSingle(
            String requestId,
            Long id,
            Long seriesId,
            Integer number,
            String title,
            String posterUrl,
            int episodeCount,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            ResponseCode responseCode,
            LocalDateTime dateTime
    ) implements VideoResponse {
        public SeasonSingle {
            if (responseCode == null) responseCode = ResponseCode.OK;
            if (dateTime == null) dateTime = LocalDateTime.now();
        }
    }

    @Builder
    @With
    record EpisodeSingle(
            String requestId,
            Long id,
            Long seasonId,
            Long seriesId,
            Integer number,
            String title,
            String description,
            String videoKey,
            String subtitleKey,
            Integer durationSeconds,
            double averageRating,
            int ratingCount,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            ResponseCode responseCode,
            LocalDateTime dateTime
    ) implements VideoResponse {
        public EpisodeSingle {
            if (responseCode == null) responseCode = ResponseCode.OK;
            if (dateTime == null) dateTime = LocalDateTime.now();
        }
    }

    @Builder
    @With
    record VoiceoverSingle(
            String requestId,
            Long id,
            Long movieId,
            Long episodeId,
            String name,
            String language,
            String videoKey,
            String audioKey,
            String subtitleKey,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            ResponseCode responseCode,
            LocalDateTime dateTime
    ) implements VideoResponse {
        public VoiceoverSingle {
            if (responseCode == null) responseCode = ResponseCode.OK;
            if (dateTime == null) dateTime = LocalDateTime.now();
        }
    }

    @Builder
    @With
    record SubtitleSingle(
            String requestId,
            Long id,
            Long movieId,
            Long episodeId,
            String name,
            String language,
            String subtitleKey,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            ResponseCode responseCode,
            LocalDateTime dateTime
    ) implements VideoResponse {
        public SubtitleSingle {
            if (responseCode == null) responseCode = ResponseCode.OK;
            if (dateTime == null) dateTime = LocalDateTime.now();
        }
    }

    @Builder
    @With
    record RatingSingle(
            String requestId,
            String targetType,
            Long targetId,
            Long userId,
            Integer score,
            double averageRating,
            int ratingCount,
            ResponseCode responseCode,
            LocalDateTime dateTime
    ) implements VideoResponse {
        public RatingSingle {
            if (responseCode == null) responseCode = ResponseCode.OK;
            if (dateTime == null) dateTime = LocalDateTime.now();
        }
    }

    @Builder
    @With
    record Page(
            String requestId,
            List<VideoResponse> content,
            int page,
            int size,
            long totalElements,
            int totalPages,
            ResponseCode responseCode,
            LocalDateTime dateTime
    ) implements VideoResponse {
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
    ) implements VideoResponse {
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
    ) implements VideoResponse {
        public ErrorResponse {
            if (responseCode == null) responseCode = ResponseCode.BAD_REQUEST;
            if (dateTime == null) dateTime = LocalDateTime.now();
        }
    }
}

package by.parakhnevich.video.utils;

import by.parakhnevich.common.dto.response.video.VideoResponse;
import by.parakhnevich.video.domain.entity.Episode;
import by.parakhnevich.video.domain.entity.Movie;
import by.parakhnevich.video.domain.entity.Rating;
import by.parakhnevich.video.domain.entity.Season;
import by.parakhnevich.video.domain.entity.Series;
import by.parakhnevich.video.domain.entity.Subtitle;
import by.parakhnevich.video.domain.entity.Voiceover;
import by.parakhnevich.video.repository.EpisodeRepository;
import by.parakhnevich.video.repository.SeasonRepository;
import jakarta.enterprise.context.ApplicationScoped;
import lombok.RequiredArgsConstructor;

import java.util.List;

/**
 * Created by agallochum on 2026-12-10
 */
@ApplicationScoped
@RequiredArgsConstructor
public class VideoMapper {

    private final SeasonRepository seasonRepository;
    private final EpisodeRepository episodeRepository;

    public VideoResponse.MovieSingle movie(String requestId, Movie movie) {
        return VideoResponse.MovieSingle.builder()
                .requestId(requestId)
                .id(movie.getId())
                .title(movie.getTitle())
                .description(movie.getDescription())
                .releaseYear(movie.getReleaseYear())
                .posterUrl(movie.getPosterUrl())
                .backdropUrl(movie.getBackdropUrl())
                .videoKey(movie.getVideoKey())
                .subtitleKey(movie.getSubtitleKey())
                .durationSeconds(movie.getDurationSeconds())
                .averageRating(movie.getAverageRating())
                .ratingCount(movie.getRatingCount())
                .createdAt(movie.getCreatedAt())
                .updatedAt(movie.getUpdatedAt())
                .build();
    }

    public VideoResponse.SeriesSingle series(String requestId, Series series) {
        var seasons = seasonRepository.listBySeries(series.getId());
        var summaries = seasons.stream()
                .map(season -> VideoResponse.SeasonSummary.builder()
                        .id(season.getId())
                        .number(season.getNumber())
                        .title(season.getTitle())
                        .posterUrl(season.getPosterUrl())
                        .episodeCount((int) episodeRepository.countBySeason(season.getId()))
                        .build())
                .toList();
        return VideoResponse.SeriesSingle.builder()
                .requestId(requestId)
                .id(series.getId())
                .title(series.getTitle())
                .description(series.getDescription())
                .startYear(series.getStartYear())
                .endYear(series.getEndYear())
                .posterUrl(series.getPosterUrl())
                .backdropUrl(series.getBackdropUrl())
                .seasons(summaries)
                .episodeCount((int) episodeRepository.countBySeries(series.getId()))
                .createdAt(series.getCreatedAt())
                .updatedAt(series.getUpdatedAt())
                .build();
    }

    public VideoResponse.SeasonSingle season(String requestId, Season season) {
        return VideoResponse.SeasonSingle.builder()
                .requestId(requestId)
                .id(season.getId())
                .seriesId(season.getSeries().getId())
                .number(season.getNumber())
                .title(season.getTitle())
                .posterUrl(season.getPosterUrl())
                .episodeCount((int) episodeRepository.countBySeason(season.getId()))
                .createdAt(season.getCreatedAt())
                .updatedAt(season.getUpdatedAt())
                .build();
    }

    public VideoResponse.EpisodeSingle episode(String requestId, Episode episode) {
        var season = episode.getSeason();
        return VideoResponse.EpisodeSingle.builder()
                .requestId(requestId)
                .id(episode.getId())
                .seasonId(season.getId())
                .seriesId(season.getSeries().getId())
                .number(episode.getNumber())
                .title(episode.getTitle())
                .description(episode.getDescription())
                .videoKey(episode.getVideoKey())
                .subtitleKey(episode.getSubtitleKey())
                .durationSeconds(episode.getDurationSeconds())
                .averageRating(episode.getAverageRating())
                .ratingCount(episode.getRatingCount())
                .createdAt(episode.getCreatedAt())
                .updatedAt(episode.getUpdatedAt())
                .build();
    }

    public VideoResponse.VoiceoverSingle voiceover(String requestId, Voiceover voiceover) {
        return VideoResponse.VoiceoverSingle.builder()
                .requestId(requestId)
                .id(voiceover.getId())
                .movieId(voiceover.getMovieId())
                .episodeId(voiceover.getEpisodeId())
                .name(voiceover.getName())
                .language(voiceover.getLanguage())
                .videoKey(voiceover.getVideoKey())
                .audioKey(voiceover.getAudioKey())
                .subtitleKey(voiceover.getSubtitleKey())
                .createdAt(voiceover.getCreatedAt())
                .updatedAt(voiceover.getUpdatedAt())
                .build();
    }

    public VideoResponse.SubtitleSingle subtitle(String requestId, Subtitle subtitle) {
        return VideoResponse.SubtitleSingle.builder()
                .requestId(requestId)
                .id(subtitle.getId())
                .movieId(subtitle.getMovieId())
                .episodeId(subtitle.getEpisodeId())
                .name(subtitle.getName())
                .language(subtitle.getLanguage())
                .subtitleKey(subtitle.getSubtitleKey())
                .createdAt(subtitle.getCreatedAt())
                .updatedAt(subtitle.getUpdatedAt())
                .build();
    }

    public VideoResponse.RatingSingle rating(String requestId, String targetType, Long targetId,
                                             Long userId, Integer score, double averageRating,
                                             int ratingCount) {
        return VideoResponse.RatingSingle.builder()
                .requestId(requestId)
                .targetType(targetType)
                .targetId(targetId)
                .userId(userId)
                .score(score)
                .averageRating(averageRating)
                .ratingCount(ratingCount)
                .build();
    }

    public List<VideoResponse> episodes(String requestId, List<Episode> episodes) {
        return episodes.stream().<VideoResponse>map(e -> episode(requestId, e)).toList();
    }

    public List<VideoResponse> seasons(String requestId, List<Season> seasons) {
        return seasons.stream().<VideoResponse>map(s -> season(requestId, s)).toList();
    }
}

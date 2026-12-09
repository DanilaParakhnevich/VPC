package by.parakhnevich.video.service;

import by.parakhnevich.common.dto.request.video.EpisodeRequest;
import by.parakhnevich.common.dto.request.video.MovieRequest;
import by.parakhnevich.common.dto.response.video.VideoResponse;
import by.parakhnevich.video.domain.entity.Rating;
import by.parakhnevich.video.repository.RatingRepository;
import by.parakhnevich.video.service.exception.BadRequestException;
import by.parakhnevich.video.utils.VideoMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;

import java.util.List;

/**
 * Movies and episodes are rated 1..10; the average and count are denormalized
 * on the target row so list queries stay cheap.
 * Created by agallochum on 2026-12-10
 */
@ApplicationScoped
@RequiredArgsConstructor
public class RatingService {

    private static final int MIN_SCORE = 1;
    private static final int MAX_SCORE = 10;

    private final RatingRepository ratingRepository;
    private final MovieService movieService;
    private final EpisodeService episodeService;
    private final VideoMapper videoMapper;

    @Transactional
    public VideoResponse.RatingSingle rateMovie(MovieRequest.Rate req) {
        validate(req.userId(), req.score());
        var movie = movieService.requireMovie(req.movieId());

        var rating = ratingRepository.findByUserAndMovie(req.userId(), req.movieId())
                .orElseGet(() -> Rating.builder().userId(req.userId()).movieId(req.movieId()).build());
        rating.setScore(req.score());
        if (rating.getId() == null) {
            ratingRepository.persist(rating);
        }

        var all = ratingRepository.listByMovie(req.movieId());
        var average = average(all);
        movie.setAverageRating(average);
        movie.setRatingCount(all.size());

        return videoMapper.rating(req.requestId(), "MOVIE", req.movieId(), req.userId(),
                req.score(), average, all.size());
    }

    public VideoResponse.RatingSingle getMovieRating(MovieRequest.GetRating req) {
        validateUser(req.userId());
        var movie = movieService.requireMovie(req.movieId());
        var score = ratingRepository.findByUserAndMovie(req.userId(), req.movieId())
                .map(Rating::getScore)
                .orElse(null);
        return videoMapper.rating(req.requestId(), "MOVIE", req.movieId(), req.userId(),
                score, movie.getAverageRating(), movie.getRatingCount());
    }

    @Transactional
    public VideoResponse.RatingSingle rateEpisode(EpisodeRequest.Rate req) {
        validate(req.userId(), req.score());
        var episode = episodeService.requireEpisode(req.episodeId());

        var rating = ratingRepository.findByUserAndEpisode(req.userId(), req.episodeId())
                .orElseGet(() -> Rating.builder().userId(req.userId()).episodeId(req.episodeId()).build());
        rating.setScore(req.score());
        if (rating.getId() == null) {
            ratingRepository.persist(rating);
        }

        var all = ratingRepository.listByEpisode(req.episodeId());
        var average = average(all);
        episode.setAverageRating(average);
        episode.setRatingCount(all.size());

        return videoMapper.rating(req.requestId(), "EPISODE", req.episodeId(), req.userId(),
                req.score(), average, all.size());
    }

    public VideoResponse.RatingSingle getEpisodeRating(EpisodeRequest.GetRating req) {
        validateUser(req.userId());
        var episode = episodeService.requireEpisode(req.episodeId());
        var score = ratingRepository.findByUserAndEpisode(req.userId(), req.episodeId())
                .map(Rating::getScore)
                .orElse(null);
        return videoMapper.rating(req.requestId(), "EPISODE", req.episodeId(), req.userId(),
                score, episode.getAverageRating(), episode.getRatingCount());
    }

    private static void validate(Long userId, Integer score) {
        validateUser(userId);
        if (score == null || score < MIN_SCORE || score > MAX_SCORE) {
            throw new BadRequestException("score must be between " + MIN_SCORE + " and " + MAX_SCORE);
        }
    }

    private static void validateUser(Long userId) {
        if (userId == null) {
            throw new BadRequestException("userId is required");
        }
    }

    private static double average(List<Rating> ratings) {
        if (ratings.isEmpty()) return 0;
        double average = ratings.stream().mapToInt(Rating::getScore).average().orElse(0);
        return Math.round(average * 10.0) / 10.0;
    }
}

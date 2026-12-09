package by.parakhnevich.video.service;

import by.parakhnevich.common.dto.request.video.MovieRequest;
import by.parakhnevich.common.dto.response.video.VideoResponse;
import by.parakhnevich.video.domain.entity.Movie;
import by.parakhnevich.video.repository.MovieRepository;
import by.parakhnevich.video.service.exception.BadRequestException;
import by.parakhnevich.video.service.exception.NotFoundException;
import by.parakhnevich.video.utils.VideoMapper;
import io.quarkus.panache.common.Page;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Created by agallochum on 2026-12-10
 */
@ApplicationScoped
@RequiredArgsConstructor
public class MovieService {

    private final MovieRepository movieRepository;
    private final VideoMapper videoMapper;

    @Transactional
    public VideoResponse.MovieSingle create(MovieRequest.Create req) {
        if (req.title() == null || req.title().isBlank()) {
            throw new BadRequestException("title is required");
        }
        var movie = Movie.builder()
                .title(req.title())
                .description(req.description())
                .releaseYear(req.releaseYear())
                .posterUrl(req.posterUrl())
                .backdropUrl(req.backdropUrl())
                .videoKey(req.videoKey())
                .subtitleKey(req.subtitleKey())
                .durationSeconds(req.durationSeconds())
                .build();
        movieRepository.persist(movie);
        return videoMapper.movie(req.requestId(), movie);
    }

    public VideoResponse.MovieSingle getById(MovieRequest.GetById req) {
        return videoMapper.movie(req.requestId(), requireMovie(req.id()));
    }

    public VideoResponse.Page getAll(MovieRequest.GetAll req) {
        var jpql = new StringBuilder("1=1");
        Map<String, Object> params = new HashMap<>();
        if (req.titleLike() != null && !req.titleLike().isBlank()) {
            jpql.append(" and lower(title) like :titleLike");
            params.put("titleLike", "%" + req.titleLike().toLowerCase() + "%");
        }
        if (req.releaseYear() != null) {
            jpql.append(" and releaseYear = :releaseYear");
            params.put("releaseYear", req.releaseYear());
        }
        var query = movieRepository.find(jpql.toString(), params);
        query.page(Page.of(req.page(), req.size()));
        List<VideoResponse> content = query.list().stream()
                .<VideoResponse>map(movie -> videoMapper.movie(req.requestId(), movie))
                .toList();
        return VideoResponse.Page.builder()
                .requestId(req.requestId())
                .content(content)
                .page(req.page())
                .size(req.size())
                .totalElements(query.count())
                .totalPages(query.pageCount())
                .build();
    }

    @Transactional
    public VideoResponse.MovieSingle update(MovieRequest.Update req) {
        var movie = requireMovie(req.id());
        var u = req.updates() == null ? Map.<String, Object>of() : req.updates();

        if (u.containsKey("title")) {
            var title = asString(u.get("title"));
            if (title == null || title.isBlank()) {
                throw new BadRequestException("title cannot be blank");
            }
            movie.setTitle(title);
        }
        if (u.containsKey("description")) movie.setDescription(asString(u.get("description")));
        if (u.containsKey("releaseYear")) movie.setReleaseYear(asInteger(u.get("releaseYear")));
        if (u.containsKey("posterUrl")) movie.setPosterUrl(asString(u.get("posterUrl")));
        if (u.containsKey("backdropUrl")) movie.setBackdropUrl(asString(u.get("backdropUrl")));
        if (u.containsKey("videoKey")) movie.setVideoKey(asString(u.get("videoKey")));
        if (u.containsKey("subtitleKey")) movie.setSubtitleKey(asString(u.get("subtitleKey")));
        if (u.containsKey("durationSeconds")) movie.setDurationSeconds(asInteger(u.get("durationSeconds")));

        return videoMapper.movie(req.requestId(), movie);
    }

    @Transactional
    public VideoResponse.Deleted delete(MovieRequest.Delete req) {
        if (!movieRepository.deleteById(req.id())) {
            throw new NotFoundException("Movie " + req.id() + " not found");
        }
        return VideoResponse.Deleted.builder()
                .requestId(req.requestId())
                .id(req.id())
                .deletedEntity("MOVIE")
                .build();
    }

    public Movie requireMovie(Long id) {
        return movieRepository.findByIdOptional(id)
                .orElseThrow(() -> new NotFoundException("Movie " + id + " not found"));
    }

    private static String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static Integer asInteger(Object value) {
        if (value == null) return null;
        if (value instanceof Number number) return number.intValue();
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException e) {
            throw new BadRequestException("Expected an integer but got: " + value);
        }
    }
}

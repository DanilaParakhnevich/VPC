package by.parakhnevich.video.kafka.consumer;

import by.parakhnevich.common.dto.request.video.*;
import by.parakhnevich.common.dto.response.video.VideoResponse;
import by.parakhnevich.video.service.EpisodeService;
import by.parakhnevich.video.service.MovieService;
import by.parakhnevich.video.service.RatingService;
import by.parakhnevich.video.service.SeasonService;
import by.parakhnevich.video.service.SeriesService;
import by.parakhnevich.video.service.SubtitleService;
import by.parakhnevich.video.service.VoiceoverService;
import by.parakhnevich.video.service.exception.AlreadyExistsException;
import by.parakhnevich.video.service.exception.BadRequestException;
import by.parakhnevich.video.service.exception.NotFoundException;
import by.parakhnevich.video.utils.CustomObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.reactive.messaging.Channel;
import org.eclipse.microprofile.reactive.messaging.Emitter;
import org.eclipse.microprofile.reactive.messaging.Incoming;
import org.jboss.logging.Logger;

/**
 * Created by agallochum on 2026-12-10
 */
@ApplicationScoped
public class VideoRequestConsumer {

    private static final Logger LOGGER = Logger.getLogger(VideoRequestConsumer.class);

    @Inject
    @Channel("video-response")
    Emitter<String> emitter;
    @Inject
    MovieService movieService;
    @Inject
    SeriesService seriesService;
    @Inject
    SeasonService seasonService;
    @Inject
    EpisodeService episodeService;
    @Inject
    VoiceoverService voiceoverService;
    @Inject
    SubtitleService subtitleService;
    @Inject
    RatingService ratingService;
    @Inject
    CustomObjectMapper objectMapper;

    @Incoming("video-request")
    @Transactional
    public void consume(String requestStr) {
        VideoRequest request = null;
        try {
            request = objectMapper.readValue(requestStr, VideoRequest.class);

            VideoResponse response = switch (request) {
                case MovieRequest r -> switch (r) {
                    case MovieRequest.Create c -> movieService.create(c);
                    case MovieRequest.GetById g -> movieService.getById(g);
                    case MovieRequest.GetAll g -> movieService.getAll(g);
                    case MovieRequest.Update u -> movieService.update(u);
                    case MovieRequest.Delete d -> movieService.delete(d);
                    case MovieRequest.Rate r2 -> ratingService.rateMovie(r2);
                    case MovieRequest.GetRating g -> ratingService.getMovieRating(g);
                };
                case SeriesRequest r -> switch (r) {
                    case SeriesRequest.Create c -> seriesService.create(c);
                    case SeriesRequest.GetById g -> seriesService.getById(g);
                    case SeriesRequest.GetAll g -> seriesService.getAll(g);
                    case SeriesRequest.Update u -> seriesService.update(u);
                    case SeriesRequest.Delete d -> seriesService.delete(d);
                };
                case SeasonRequest r -> switch (r) {
                    case SeasonRequest.Create c -> seasonService.create(c);
                    case SeasonRequest.GetById g -> seasonService.getById(g);
                    case SeasonRequest.GetAll g -> seasonService.getAll(g);
                    case SeasonRequest.Update u -> seasonService.update(u);
                    case SeasonRequest.Delete d -> seasonService.delete(d);
                };
                case EpisodeRequest r -> switch (r) {
                    case EpisodeRequest.Create c -> episodeService.create(c);
                    case EpisodeRequest.GetById g -> episodeService.getById(g);
                    case EpisodeRequest.GetAll g -> episodeService.getAll(g);
                    case EpisodeRequest.Update u -> episodeService.update(u);
                    case EpisodeRequest.Delete d -> episodeService.delete(d);
                    case EpisodeRequest.Rate r2 -> ratingService.rateEpisode(r2);
                    case EpisodeRequest.GetRating g -> ratingService.getEpisodeRating(g);
                };
                case VoiceoverRequest r -> switch (r) {
                    case VoiceoverRequest.Create c -> voiceoverService.create(c);
                    case VoiceoverRequest.GetById g -> voiceoverService.getById(g);
                    case VoiceoverRequest.GetAll g -> voiceoverService.getAll(g);
                    case VoiceoverRequest.Update u -> voiceoverService.update(u);
                    case VoiceoverRequest.Delete d -> voiceoverService.delete(d);
                };
                case SubtitleRequest r -> switch (r) {
                    case SubtitleRequest.Create c -> subtitleService.create(c);
                    case SubtitleRequest.GetById g -> subtitleService.getById(g);
                    case SubtitleRequest.GetAll g -> subtitleService.getAll(g);
                    case SubtitleRequest.Update u -> subtitleService.update(u);
                    case SubtitleRequest.Delete d -> subtitleService.delete(d);
                };
            };

            LOGGER.infof("Sending response for request: %s", request.requestId());
            emitter.send(objectMapper.writeValueAsString(response));
        } catch (AlreadyExistsException e) {
            LOGGER.warn(e.getMessage());
            sendError(VideoResponse.ResponseCode.ALREADY_EXISTS, requestIdOf(request, requestStr));
        } catch (NotFoundException e) {
            LOGGER.warn(e.getMessage());
            sendError(VideoResponse.ResponseCode.NOT_FOUND, requestIdOf(request, requestStr));
        } catch (BadRequestException e) {
            LOGGER.warn(e.getMessage());
            sendError(VideoResponse.ResponseCode.BAD_REQUEST, requestIdOf(request, requestStr));
        } catch (JsonProcessingException e) {
            LOGGER.error("Failed to parse video request", e);
            sendError(VideoResponse.ResponseCode.BAD_REQUEST, requestIdOf(request, requestStr));
        } catch (Exception e) {
            LOGGER.error("Unexpected error", e);
            sendError(VideoResponse.ResponseCode.BAD_REQUEST, requestIdOf(request, requestStr));
        }
    }

    private String requestIdOf(VideoRequest request, String raw) {
        return request != null ? request.requestId() : extractRequestId(raw);
    }

    private String extractRequestId(String raw) {
        try {
            var node = objectMapper.readTree(raw);
            var id = node == null ? null : node.get("requestId");
            return id != null && id.isTextual() ? id.asText() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private void sendError(VideoResponse.ResponseCode responseCode, String requestId) {
        if (requestId == null) {
            LOGGER.warnf("Cannot send error %s - no requestId in message", responseCode);
            return;
        }
        try {
            emitter.send(objectMapper.writeValueAsString(
                    VideoResponse.ErrorResponse.builder()
                            .requestId(requestId)
                            .responseCode(responseCode)
                            .build()));
        } catch (JsonProcessingException e) {
            LOGGER.error("Failed to serialize error response", e);
        }
    }
}

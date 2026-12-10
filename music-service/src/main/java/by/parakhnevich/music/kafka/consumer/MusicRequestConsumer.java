package by.parakhnevich.music.kafka.consumer;

import by.parakhnevich.common.dto.request.music.*;
import by.parakhnevich.common.dto.response.music.MusicResponse;
import by.parakhnevich.music.service.*;
import by.parakhnevich.music.service.exception.AlreadyExistsException;
import by.parakhnevich.music.service.exception.BadRequestException;
import by.parakhnevich.music.service.exception.NotFoundException;
import by.parakhnevich.music.utils.CustomObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.jboss.logging.Logger;
import org.eclipse.microprofile.reactive.messaging.Channel;
import org.eclipse.microprofile.reactive.messaging.Emitter;
import org.eclipse.microprofile.reactive.messaging.Incoming;

/**
 * Created by agallochum on 2026-05-18
 */
@ApplicationScoped
public class MusicRequestConsumer {

    private static final Logger LOGGER = Logger.getLogger(MusicRequestConsumer.class);

    @Inject
    @Channel("music-response")
    Emitter<String> emitter;
    @Inject
    BandService bandService;
    @Inject
    CollectionService collectionService;
    @Inject
    GenreService genreService;
    @Inject
    MusicianService musicianService;
    @Inject
    TrackService trackService;
    @Inject
    PlaylistService playlistService;
    @Inject
    CustomObjectMapper objectMapper;

    @Incoming("music-request")
    @Transactional
    public void consume(String requestStr) {
        MusicRequest request = null;
        try {
            request = objectMapper.readValue(requestStr, MusicRequest.class);

            MusicResponse response = switch (request) {
                case BandRequest b -> switch (b) {
                    case BandRequest.Create create -> bandService.create(create);
                    case BandRequest.Delete delete -> bandService.delete(delete);
                    case BandRequest.GetAll getAll -> bandService.getAll(getAll);
                    case BandRequest.GetById getById -> bandService.getById(getById);
                    case BandRequest.Update update -> bandService.update(update);
                };
                case CollectionRequest c -> switch (c) {
                    case CollectionRequest.Create create -> collectionService.create(create);
                    case CollectionRequest.Delete delete -> collectionService.delete(delete);
                    case CollectionRequest.GetAll getAll -> collectionService.getAll(getAll);
                    case CollectionRequest.GetById getById -> collectionService.getById(getById);
                    case CollectionRequest.Update update -> collectionService.update(update);
                    case CollectionRequest.Export export -> collectionService.export(export);
                };
                case GenreRequest g -> switch (g) {
                    case GenreRequest.Create create -> genreService.create(create);
                    case GenreRequest.Delete delete -> genreService.delete(delete);
                    case GenreRequest.GetAll getAll -> genreService.getAll(getAll);
                    case GenreRequest.GetById getById -> genreService.getById(getById);
                    case GenreRequest.Update update -> genreService.update(update);
                };
                case MusicianRequest m -> switch (m) {
                    case MusicianRequest.Create create -> musicianService.create(create);
                    case MusicianRequest.Delete delete -> musicianService.delete(delete);
                    case MusicianRequest.GetAll getAll -> musicianService.getAll(getAll);
                    case MusicianRequest.GetById getById -> musicianService.getById(getById);
                    case MusicianRequest.Update update -> musicianService.update(update);
                };
                case TrackRequest t -> switch (t) {
                    case TrackRequest.Create create -> trackService.create(create);
                    case TrackRequest.Delete delete -> trackService.delete(delete);
                    case TrackRequest.GetAll getAll -> trackService.getAll(getAll);
                    case TrackRequest.GetById getById -> trackService.getById(getById);
                    case TrackRequest.Update update -> trackService.update(update);
                };
                case PlaylistRequest p -> switch (p) {
                    case PlaylistRequest.Create create -> playlistService.create(create);
                    case PlaylistRequest.GetById getById -> playlistService.getById(getById);
                    case PlaylistRequest.GetByOwner getByOwner -> playlistService.getByOwner(getByOwner);
                    case PlaylistRequest.Update update -> playlistService.update(update);
                    case PlaylistRequest.Delete delete -> playlistService.delete(delete);
                    case PlaylistRequest.EnsureDefault ensureDefault -> playlistService.ensureDefault(ensureDefault);
                    case PlaylistRequest.Like like -> playlistService.like(like);
                    case PlaylistRequest.Unlike unlike -> playlistService.unlike(unlike);
                    case PlaylistRequest.AddTrack addTrack -> playlistService.addTrack(addTrack);
                    case PlaylistRequest.RemoveTrack removeTrack -> playlistService.removeTrack(removeTrack);
                    case PlaylistRequest.Reorder reorder -> playlistService.reorder(reorder);
                };
            };

            LOGGER.infof("Sending response for request: %s", request.requestId());
            emitter.send(objectMapper.writeValueAsString(response));
        } catch (AlreadyExistsException e) {
            LOGGER.warn(e.getMessage());
            sendError(MusicResponse.ResponseCode.ALREADY_EXISTS, requestIdOf(request, requestStr));
        } catch (NotFoundException e) {
            LOGGER.warn(e.getMessage());
            sendError(MusicResponse.ResponseCode.NOT_FOUND, requestIdOf(request, requestStr));
        } catch (BadRequestException e) {
            LOGGER.warn(e.getMessage());
            sendError(MusicResponse.ResponseCode.BAD_REQUEST, requestIdOf(request, requestStr));
        } catch (JsonProcessingException e) {
            LOGGER.error("Failed to parse music request", e);
            sendError(MusicResponse.ResponseCode.BAD_REQUEST, requestIdOf(request, requestStr));
        } catch (Exception e) {
            LOGGER.error("Unexpected error", e);
            sendError(MusicResponse.ResponseCode.BAD_REQUEST, requestIdOf(request, requestStr));
        }
    }

    private String requestIdOf(MusicRequest request, String raw) {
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

    private void sendError(MusicResponse.ResponseCode responseCode, String requestId) {
        if (requestId == null) {
            LOGGER.warnf("Cannot send error %s - no requestId in message", responseCode);
            return;
        }
        try {
            emitter.send(objectMapper.writeValueAsString(
                    MusicResponse.ErrorResponse.builder()
                            .requestId(requestId)
                            .responseCode(responseCode)
                            .build()));
        } catch (JsonProcessingException e) {
            LOGGER.error("Failed to serialize error response", e);
        }
    }
}

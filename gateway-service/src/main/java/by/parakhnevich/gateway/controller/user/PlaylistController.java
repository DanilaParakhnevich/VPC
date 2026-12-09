package by.parakhnevich.gateway.controller.user;

import by.parakhnevich.common.dto.request.music.PlaylistRequest;
import by.parakhnevich.common.dto.response.music.MusicResponse;
import by.parakhnevich.gateway.controller.music.BaseMusicController;
import by.parakhnevich.gateway.domain.dto.request.music.playlist.CreatePlaylistRequestDto;
import by.parakhnevich.gateway.domain.dto.request.music.playlist.PlaylistReorderRequestDto;
import by.parakhnevich.gateway.domain.dto.request.music.playlist.PlaylistTrackRequestDto;
import by.parakhnevich.gateway.domain.dto.request.music.playlist.UpdatePlaylistRequestDto;
import by.parakhnevich.gateway.kafka.producer.MusicRequestProducer;
import by.parakhnevich.gateway.security.CurrentUserProvider;
import by.parakhnevich.gateway.security.UserNotResolvedException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Created by agallochum on 2026-12-09
 */
@Tag(name = "My playlists", description = "Per-user playlists and liked songs")
@RestController
@RequestMapping("/api/me")
public class PlaylistController extends BaseMusicController {

    private final CurrentUserProvider currentUser;

    public PlaylistController(MusicRequestProducer producer, ObjectMapper objectMapper,
                              CurrentUserProvider currentUser) {
        super(producer, objectMapper);
        this.currentUser = currentUser;
    }

    @Operation(summary = "List my playlists",
            description = "Always contains the default \"Liked Songs\" playlist (created on first access). "
                    + "Items come without embedded tracks, use GET /api/me/playlists/{id} for full content.")
    @GetMapping("/playlists")
    public ResponseEntity<? extends MusicResponse> listPlaylists() {
        return executeForUser("listPlaylists", userId -> producer.sendAndReceive(
                PlaylistRequest.GetByOwner.builder().ownerId(userId).build()));
    }

    @Operation(summary = "Create playlist")
    @PostMapping("/playlists")
    public ResponseEntity<? extends MusicResponse> createPlaylist(
            @RequestBody CreatePlaylistRequestDto dto) {
        return executeForUser("createPlaylist", userId -> producer.sendAndReceive(
                PlaylistRequest.Create.builder()
                        .ownerId(userId)
                        .title(dto.getTitle())
                        .description(dto.getDescription())
                        .imageUrl(dto.getImageUrl())
                        .build()));
    }

    @Operation(summary = "Get playlist with ordered tracks")
    @GetMapping("/playlists/{id}")
    public ResponseEntity<? extends MusicResponse> getPlaylist(@PathVariable Long id) {
        return executeForUser("getPlaylist(" + id + ")", userId -> producer.sendAndReceive(
                PlaylistRequest.GetById.builder().id(id).requesterId(userId).build()));
    }

    @Operation(summary = "Update playlist (partial)")
    @PutMapping("/playlists/{id}")
    @SuppressWarnings("unchecked")
    public ResponseEntity<? extends MusicResponse> updatePlaylist(
            @PathVariable Long id, @RequestBody UpdatePlaylistRequestDto dto) {
        Map<String, Object> updates = objectMapper.convertValue(dto, Map.class);
        return executeForUser("updatePlaylist(" + id + ")", userId -> producer.sendAndReceive(
                PlaylistRequest.Update.builder().id(id).requesterId(userId).updates(updates).build()));
    }

    @Operation(summary = "Delete playlist", description = "The default liked-songs playlist cannot be deleted")
    @DeleteMapping("/playlists/{id}")
    public ResponseEntity<? extends MusicResponse> deletePlaylist(@PathVariable Long id) {
        return executeForUser("deletePlaylist(" + id + ")", userId -> producer.sendAndReceive(
                PlaylistRequest.Delete.builder().id(id).requesterId(userId).build()));
    }

    @Operation(summary = "Add a track",
            description = "Idempotent: adding an existing track does nothing. position - 0-based insert index")
    @PostMapping("/playlists/{id}/tracks")
    public ResponseEntity<? extends MusicResponse> addTrack(
            @PathVariable Long id, @RequestBody PlaylistTrackRequestDto dto) {
        return executeForUser("addTrack(" + id + ")", userId -> producer.sendAndReceive(
                PlaylistRequest.AddTrack.builder()
                        .playlistId(id)
                        .requesterId(userId)
                        .trackId(dto.getTrackId())
                        .position(dto.getPosition())
                        .build()));
    }

    @Operation(summary = "Remove a track")
    @DeleteMapping("/playlists/{id}/tracks/{trackId}")
    public ResponseEntity<? extends MusicResponse> removeTrack(
            @PathVariable Long id, @PathVariable Long trackId) {
        return executeForUser("removeTrack(" + id + ")", userId -> producer.sendAndReceive(
                PlaylistRequest.RemoveTrack.builder()
                        .playlistId(id)
                        .requesterId(userId)
                        .trackId(trackId)
                        .build()));
    }

    @Operation(summary = "Reorder a track", description = "Moves the track to the given 0-based position")
    @PatchMapping("/playlists/{id}/tracks/{trackId}")
    public ResponseEntity<? extends MusicResponse> reorderTrack(
            @PathVariable Long id, @PathVariable Long trackId,
            @RequestBody PlaylistReorderRequestDto dto) {
        return executeForUser("reorderTrack(" + id + ")", userId -> producer.sendAndReceive(
                PlaylistRequest.Reorder.builder()
                        .playlistId(id)
                        .requesterId(userId)
                        .trackId(trackId)
                        .position(dto.getPosition())
                        .build()));
    }

    @Operation(summary = "Liked songs", description = "Returns the default playlist with all liked tracks")
    @GetMapping("/likes")
    public ResponseEntity<? extends MusicResponse> likedSongs() {
        return executeForUser("likedSongs", userId -> producer.sendAndReceive(
                PlaylistRequest.EnsureDefault.builder().ownerId(userId).build()));
    }

    @Operation(summary = "Like a track", description = "Adds the track to liked songs (idempotent)")
    @PutMapping("/likes/{trackId}")
    public ResponseEntity<? extends MusicResponse> like(@PathVariable Long trackId) {
        return executeForUser("like(" + trackId + ")", userId -> producer.sendAndReceive(
                PlaylistRequest.Like.builder().ownerId(userId).trackId(trackId).build()));
    }

    @Operation(summary = "Unlike a track", description = "Removes the track from liked songs (idempotent)")
    @DeleteMapping("/likes/{trackId}")
    public ResponseEntity<? extends MusicResponse> unlike(@PathVariable Long trackId) {
        return executeForUser("unlike(" + trackId + ")", userId -> producer.sendAndReceive(
                PlaylistRequest.Unlike.builder().ownerId(userId).trackId(trackId).build()));
    }

    private ResponseEntity<? extends MusicResponse> executeForUser(
            String operation, UserAction action) {
        try {
            Long userId = currentUser.getUserId();
            return toResponse(action.apply(userId).get(brokerTimeout, TimeUnit.SECONDS));
        } catch (UserNotResolvedException e) {
            LOGGER.warn("Cannot resolve current user for {}", operation, e);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        } catch (TimeoutException e) {
            LOGGER.error("Timeout for {}", operation, e);
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).build();
        } catch (Exception e) {
            LOGGER.error("Error for {}", operation, e);
            return ResponseEntity.internalServerError().build();
        }
    }

    @FunctionalInterface
    private interface UserAction {
        CompletableFuture<MusicResponse> apply(Long userId) throws Exception;
    }
}

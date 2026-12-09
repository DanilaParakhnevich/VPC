package by.parakhnevich.music.service;

import by.parakhnevich.common.dto.request.music.PlaylistRequest;
import by.parakhnevich.common.dto.response.music.MusicResponse;
import by.parakhnevich.music.domain.entity.Playlist;
import by.parakhnevich.music.domain.entity.PlaylistItem;
import by.parakhnevich.music.domain.entity.Track;
import by.parakhnevich.music.repository.PlaylistItemRepository;
import by.parakhnevich.music.repository.PlaylistRepository;
import by.parakhnevich.music.repository.TrackRepository;
import by.parakhnevich.music.service.exception.BadRequestException;
import by.parakhnevich.music.service.exception.NotFoundException;
import by.parakhnevich.music.utils.mapper.TrackMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Created by agallochum on 2026-12-09
 */
@ApplicationScoped
@RequiredArgsConstructor
public class PlaylistService {

    private static final long POSITION_STEP = 1024;
    private static final String DEFAULT_TITLE = "Liked Songs";

    private final PlaylistRepository playlistRepository;
    private final PlaylistItemRepository itemRepository;
    private final TrackRepository trackRepository;
    private final TrackMapper trackMapper;

    @Transactional
    public MusicResponse.PlaylistSingle create(PlaylistRequest.Create req) {
        if (req.title() == null || req.title().isBlank()) {
            throw new BadRequestException("title is required");
        }
        var playlist = Playlist.builder()
                .ownerId(req.ownerId())
                .title(req.title())
                .description(req.description())
                .imageUrl(req.imageUrl())
                .build();
        playlistRepository.persist(playlist);
        return toSingle(req.requestId(), playlist, List.of(), 0, false);
    }

    public MusicResponse.PlaylistSingle getById(PlaylistRequest.GetById req) {
        var playlist = requireOwned(req.id(), req.requesterId());
        return withTracks(req.requestId(), playlist);
    }

    @Transactional
    public MusicResponse.Page getByOwner(PlaylistRequest.GetByOwner req) {
        ensureDefaultPlaylist(req.ownerId());
        List<MusicResponse.Single> content = playlistRepository.listByOwner(req.ownerId()).stream()
                .<MusicResponse.Single>map(p -> toSingle(req.requestId(), p,
                        List.of(), itemRepository.countByPlaylist(p.getId()), false))
                .toList();
        return MusicResponse.Page.builder()
                .requestId(req.requestId())
                .content(content)
                .page(0)
                .size(content.size())
                .totalElements(content.size())
                .totalPages(1)
                .build();
    }

    @Transactional
    public MusicResponse.PlaylistSingle update(PlaylistRequest.Update req) {
        var playlist = requireOwned(req.id(), req.requesterId());
        Map<String, Object> updates = req.updates() == null ? Map.of() : req.updates();

        if (updates.containsKey("title")) {
            var title = asString(updates.get("title"));
            if (title == null || title.isBlank()) {
                throw new BadRequestException("title cannot be blank");
            }
            playlist.setTitle(title);
        }
        if (updates.containsKey("description")) {
            playlist.setDescription(asString(updates.get("description")));
        }
        if (updates.containsKey("imageUrl")) {
            playlist.setImageUrl(asString(updates.get("imageUrl")));
        }
        playlist.setUpdatedAt(LocalDateTime.now());

        return withTracks(req.requestId(), playlist);
    }

    @Transactional
    public MusicResponse.Deleted delete(PlaylistRequest.Delete req) {
        var playlist = requireOwned(req.id(), req.requesterId());
        if (playlist.isDefaultPlaylist()) {
            throw new BadRequestException("Default playlist cannot be deleted");
        }
        playlistRepository.delete(playlist);
        return MusicResponse.Deleted.builder()
                .requestId(req.requestId())
                .id(req.id())
                .deletedEntity("PLAYLIST")
                .build();
    }

    @Transactional
    public MusicResponse.PlaylistSingle ensureDefault(PlaylistRequest.EnsureDefault req) {
        return withTracks(req.requestId(), ensureDefaultPlaylist(req.ownerId()));
    }

    @Transactional
    public MusicResponse.PlaylistSingle like(PlaylistRequest.Like req) {
        var playlist = ensureDefaultPlaylist(req.ownerId());
        var track = trackRepository.findByIdOptional(req.trackId())
                .orElseThrow(() -> new NotFoundException("Track " + req.trackId() + " not found"));
        if (itemRepository.findByPlaylistAndTrack(playlist.getId(), req.trackId()).isEmpty()) {
            attach(playlist, track, null);
        }
        return withTracks(req.requestId(), playlist);
    }

    @Transactional
    public MusicResponse.PlaylistSingle unlike(PlaylistRequest.Unlike req) {
        var playlist = ensureDefaultPlaylist(req.ownerId());
        itemRepository.findByPlaylistAndTrack(playlist.getId(), req.trackId())
                .ifPresent(itemRepository::delete);
        return withTracks(req.requestId(), playlist);
    }

    @Transactional
    public MusicResponse.PlaylistSingle addTrack(PlaylistRequest.AddTrack req) {
        var playlist = requireOwned(req.playlistId(), req.requesterId());
        var track = trackRepository.findByIdOptional(req.trackId())
                .orElseThrow(() -> new NotFoundException("Track " + req.trackId() + " not found"));
        if (itemRepository.findByPlaylistAndTrack(playlist.getId(), req.trackId()).isEmpty()) {
            attach(playlist, track, req.position());
        }
        return withTracks(req.requestId(), playlist);
    }

    @Transactional
    public MusicResponse.PlaylistSingle removeTrack(PlaylistRequest.RemoveTrack req) {
        var playlist = requireOwned(req.playlistId(), req.requesterId());
        var item = itemRepository.findByPlaylistAndTrack(playlist.getId(), req.trackId())
                .orElseThrow(() -> new NotFoundException(
                        "Track " + req.trackId() + " is not in playlist " + req.playlistId()));
        itemRepository.delete(item);
        return withTracks(req.requestId(), playlist);
    }

    @Transactional
    public MusicResponse.PlaylistSingle reorder(PlaylistRequest.Reorder req) {
        var playlist = requireOwned(req.playlistId(), req.requesterId());
        var items = itemRepository.listByPlaylist(playlist.getId());
        var item = items.stream()
                .filter(i -> i.getTrack().getId().equals(req.trackId()))
                .findFirst()
                .orElseThrow(() -> new NotFoundException(
                        "Track " + req.trackId() + " is not in playlist " + req.playlistId()));

        items.remove(item);
        long position = positionForIndex(items, req.position());
        item.setPosition(position);

        return withTracks(req.requestId(), playlist);
    }

    private void attach(Playlist playlist, Track track, Integer index) {
        var items = itemRepository.listByPlaylist(playlist.getId());
        long position = positionForIndex(items, index == null ? items.size() : index);
        itemRepository.persist(PlaylistItem.builder()
                .playlist(playlist)
                .track(track)
                .position(position)
                .build());
    }

    /**
     * Sparse positions (step 1024): inserting between two neighbors costs one UPDATE,
     * the playlist is renumbered only when a gap is exhausted.
     */
    private long positionForIndex(List<PlaylistItem> ordered, int index) {
        if (ordered.isEmpty()) {
            return POSITION_STEP;
        }
        int i = Math.max(0, Math.min(index, ordered.size()));
        if (i == ordered.size()) {
            return ordered.get(ordered.size() - 1).getPosition() + POSITION_STEP;
        }
        if (i == 0) {
            long first = ordered.get(0).getPosition();
            if (first > 1) {
                return first / 2;
            }
            renumber(ordered);
            return ordered.get(0).getPosition() / 2;
        }
        long prev = ordered.get(i - 1).getPosition();
        long next = ordered.get(i).getPosition();
        if (next - prev > 1) {
            return (prev + next) / 2;
        }
        renumber(ordered);
        prev = ordered.get(i - 1).getPosition();
        next = ordered.get(i).getPosition();
        return (prev + next) / 2;
    }

    private void renumber(List<PlaylistItem> ordered) {
        long position = POSITION_STEP;
        for (var item : ordered) {
            item.setPosition(position);
            position += POSITION_STEP;
        }
    }

    private Playlist ensureDefaultPlaylist(Long ownerId) {
        return playlistRepository.findDefaultByOwner(ownerId)
                .orElseGet(() -> {
                    var playlist = Playlist.builder()
                            .ownerId(ownerId)
                            .title(DEFAULT_TITLE)
                            .build();
                    playlist.setDefaultPlaylist(true);
                    playlistRepository.persist(playlist);
                    return playlist;
                });
    }

    private Playlist requireOwned(Long id, Long requesterId) {
        var playlist = playlistRepository.findByIdOptional(id)
                .orElseThrow(() -> new NotFoundException("Playlist " + id + " not found"));
        if (requesterId == null || !playlist.getOwnerId().equals(requesterId)) {
            throw new NotFoundException("Playlist " + id + " not found");
        }
        return playlist;
    }

    private MusicResponse.PlaylistSingle withTracks(String requestId, Playlist playlist) {
        var items = itemRepository.listByPlaylist(playlist.getId());
        return toSingle(requestId, playlist, items, items.size(), true);
    }

    private MusicResponse.PlaylistSingle toSingle(String requestId, Playlist playlist,
                                                  List<PlaylistItem> items, long trackCount,
                                                  boolean withTracks) {
        List<MusicResponse.Single> tracks = withTracks
                ? items.stream()
                        .<MusicResponse.Single>map(i -> trackMapper.toSingle(requestId, i.getTrack()))
                        .toList()
                : List.of();
        return MusicResponse.PlaylistSingle.builder()
                .requestId(requestId)
                .id(playlist.getId())
                .ownerId(playlist.getOwnerId())
                .title(playlist.getTitle())
                .description(playlist.getDescription())
                .imageUrl(playlist.getImageUrl())
                .isDefault(playlist.isDefaultPlaylist())
                .trackCount(trackCount)
                .tracks(tracks)
                .createdAt(playlist.getCreatedAt())
                .updatedAt(playlist.getUpdatedAt())
                .build();
    }

    private static String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}

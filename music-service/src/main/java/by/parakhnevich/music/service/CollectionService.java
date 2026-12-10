package by.parakhnevich.music.service;

import by.parakhnevich.common.dto.request.music.CollectionRequest;
import by.parakhnevich.common.dto.response.music.MusicResponse;
import by.parakhnevich.music.domain.entity.Band;
import by.parakhnevich.music.domain.entity.Collection;
import by.parakhnevich.music.domain.entity.Genre;
import by.parakhnevich.music.domain.entity.Track;
import by.parakhnevich.music.repository.CollectionRepository;
import by.parakhnevich.music.repository.TrackRepository;
import by.parakhnevich.music.service.exception.BadRequestException;
import by.parakhnevich.music.service.exception.NotFoundException;
import by.parakhnevich.music.utils.mapper.CollectionMapper;
import io.quarkus.panache.common.Page;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Created by agallochum on 2026-09-24
 */
@ApplicationScoped
@RequiredArgsConstructor
public class CollectionService {

    private final CollectionRepository collectionRepository;
    private final TrackRepository trackRepository;
    private final CollectionMapper collectionMapper;

    @Transactional
    public MusicResponse.CollectionSingle create(CollectionRequest.Create req) {
        var collection = Collection.builder()
                .title(req.title())
                .description(req.description())
                .imageUrl(req.imageUrl())
                .collectionType(parseType(req.collectionType()))
                .tracks(req.trackIds() == null ? List.of() : trackRepository.list("id in ?1", req.trackIds()))
                .build();
        collectionRepository.persist(collection);
        return collectionMapper.toSingle(req.requestId(), collection);
    }

    public MusicResponse.CollectionSingle getById(CollectionRequest.GetById req) {
        var collection = collectionRepository.findByIdOptional(req.id())
                .orElseThrow(() -> new NotFoundException("Collection " + req.id() + " not found"));
        return collectionMapper.toSingle(req.requestId(), collection);
    }

    public MusicResponse.Page getAll(CollectionRequest.GetAll req) {
        var jpql = new StringBuilder("1=1");
        Map<String, Object> params = new HashMap<>();

        if (req.titleLike() != null && !req.titleLike().isBlank()) {
            jpql.append(" and lower(title) like :titleLike");
            params.put("titleLike", "%" + req.titleLike().toLowerCase() + "%");
        }
        if (req.collectionType() != null && !req.collectionType().isBlank()) {
            jpql.append(" and collectionType = :type");
            params.put("type", parseType(req.collectionType()));
        }

        var query = collectionRepository.find(jpql.toString(), params);
        query.page(Page.of(req.page(), req.size()));

        List<MusicResponse.Single> content = query.list().stream()
                .<MusicResponse.Single>map(c -> collectionMapper.toSingle(req.requestId(), c))
                .toList();

        return MusicResponse.Page.builder()
                .requestId(req.requestId())
                .content(content)
                .page(req.page())
                .size(req.size())
                .totalElements(query.count())
                .totalPages(query.pageCount())
                .build();
    }

    @Transactional
    public MusicResponse.CollectionSingle update(CollectionRequest.Update req) {
        var collection = collectionRepository.findByIdOptional(req.id())
                .orElseThrow(() -> new NotFoundException("Collection " + req.id() + " not found"));

        var u = req.updates();
        if (u.get("title") instanceof String title) collection.setTitle(title);
        if (u.get("description") instanceof String desc) collection.setDescription(desc);
        if (u.get("imageUrl") instanceof String img) collection.setImageUrl(img);
        if (u.get("collectionType") instanceof String type) {
            collection.setCollectionType(parseType(type));
        }
        if (u.get("trackIds") instanceof List<?> trackIds) {
            collection.setTracks(trackRepository.list("id in ?1", trackIds));
        }

        return collectionMapper.toSingle(req.requestId(), collection);
    }

    public MusicResponse.CollectionExport export(CollectionRequest.Export req) {
        var collection = collectionRepository.findByIdOptional(req.id())
                .orElseThrow(() -> new NotFoundException("Collection " + req.id() + " not found"));

        // there is no explicit ordering column, so the archive follows the creation order
        List<MusicResponse.ExportTrack> tracks = (collection.getTracks() == null
                ? List.<Track>of()
                : collection.getTracks()).stream()
                .sorted(Comparator.comparing(track -> track.getId() == null ? Long.MAX_VALUE : track.getId()))
                .map(track -> new MusicResponse.ExportTrack(
                        track.getTitle(),
                        track.getTrackPathId(),
                        track.getDuration(),
                        track.getBands() == null ? List.of()
                                : track.getBands().stream().map(Band::getName).toList(),
                        track.getGenres() == null ? List.of()
                                : track.getGenres().stream().map(Genre::getTitle).toList()))
                .toList();

        return MusicResponse.CollectionExport.builder()
                .requestId(req.requestId())
                .id(collection.getId())
                .title(collection.getTitle())
                .description(collection.getDescription())
                .collectionType(collection.getCollectionType() == null
                        ? null : collection.getCollectionType().name())
                .createdAt(collection.getCreatedAt())
                .tracks(tracks)
                .build();
    }

    @Transactional
    public MusicResponse.Deleted delete(CollectionRequest.Delete req) {
        boolean removed = collectionRepository.deleteById(req.id());
        if (!removed) throw new NotFoundException("Collection " + req.id() + " not found");
        return MusicResponse.Deleted.builder()
                .requestId(req.requestId())
                .deletedEntity("COLLECTION")
                .id(req.id())
                .build();
    }

    private Collection.CollectionType parseType(String type) {
        try {
            return Collection.CollectionType.valueOf(type.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BadRequestException("Unknown collection type: " + type);
        }
    }
}
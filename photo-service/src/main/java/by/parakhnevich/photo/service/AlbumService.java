package by.parakhnevich.photo.service;

import by.parakhnevich.common.dto.request.photo.AlbumRequest;
import by.parakhnevich.common.dto.response.photo.PhotoResponse;
import by.parakhnevich.photo.domain.entity.PhotoAlbum;
import by.parakhnevich.photo.repository.AlbumRepository;
import by.parakhnevich.photo.service.exception.BadRequestException;
import by.parakhnevich.photo.service.exception.NotFoundException;
import by.parakhnevich.photo.utils.PhotoMapper;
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
public class AlbumService {

    private final AlbumRepository albumRepository;
    private final PhotoMapper photoMapper;

    @Transactional
    public PhotoResponse.AlbumSingle create(AlbumRequest.Create req) {
        if (req.ownerId() == null) throw new BadRequestException("ownerId is required");
        if (req.title() == null || req.title().isBlank()) {
            throw new BadRequestException("title is required");
        }
        var album = PhotoAlbum.builder()
                .ownerId(req.ownerId())
                .title(req.title())
                .description(req.description())
                .coverUrl(req.coverUrl())
                .build();
        albumRepository.persist(album);
        return photoMapper.album(req.requestId(), album);
    }

    public PhotoResponse.AlbumSingle getById(AlbumRequest.GetById req) {
        return photoMapper.album(req.requestId(), requireAlbum(req.id()));
    }

    public PhotoResponse.Page getAll(AlbumRequest.GetAll req) {
        var jpql = new StringBuilder("1=1");
        Map<String, Object> params = new HashMap<>();
        if (req.ownerId() != null) {
            jpql.append(" and ownerId = :ownerId");
            params.put("ownerId", req.ownerId());
        }
        if (req.titleLike() != null && !req.titleLike().isBlank()) {
            jpql.append(" and lower(title) like :titleLike");
            params.put("titleLike", "%" + req.titleLike().toLowerCase() + "%");
        }
        var query = albumRepository.find(jpql.toString(), params);
        query.page(Page.of(req.page(), req.size()));
        List<PhotoResponse> content = query.list().stream()
                .<PhotoResponse>map(album -> photoMapper.album(req.requestId(), album))
                .toList();
        return PhotoResponse.Page.builder()
                .requestId(req.requestId())
                .content(content)
                .page(req.page())
                .size(req.size())
                .totalElements(query.count())
                .totalPages(query.pageCount())
                .build();
    }

    @Transactional
    public PhotoResponse.AlbumSingle update(AlbumRequest.Update req) {
        var album = requireAlbum(req.id());
        var u = req.updates() == null ? Map.<String, Object>of() : req.updates();

        if (u.containsKey("title")) {
            var title = asString(u.get("title"));
            if (title == null || title.isBlank()) {
                throw new BadRequestException("title cannot be blank");
            }
            album.setTitle(title);
        }
        if (u.containsKey("description")) album.setDescription(asString(u.get("description")));
        if (u.containsKey("coverUrl")) album.setCoverUrl(asString(u.get("coverUrl")));

        return photoMapper.album(req.requestId(), album);
    }

    @Transactional
    public PhotoResponse.Deleted delete(AlbumRequest.Delete req) {
        if (!albumRepository.deleteById(req.id())) {
            throw new NotFoundException("Album " + req.id() + " not found");
        }
        return PhotoResponse.Deleted.builder()
                .requestId(req.requestId())
                .id(req.id())
                .deletedEntity("ALBUM")
                .build();
    }

    public PhotoAlbum requireAlbum(Long id) {
        return albumRepository.findByIdOptional(id)
                .orElseThrow(() -> new NotFoundException("Album " + id + " not found"));
    }

    private static String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}

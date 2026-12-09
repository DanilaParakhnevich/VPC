package by.parakhnevich.photo.service;

import by.parakhnevich.common.dto.request.photo.PhotoItemRequest;
import by.parakhnevich.common.dto.response.photo.PhotoResponse;
import by.parakhnevich.photo.domain.entity.Photo;
import by.parakhnevich.photo.repository.PhotoRepository;
import by.parakhnevich.photo.service.exception.BadRequestException;
import by.parakhnevich.photo.service.exception.NotFoundException;
import by.parakhnevich.photo.utils.PhotoMapper;
import io.quarkus.panache.common.Page;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Created by agallochum on 2026-12-10
 */
@ApplicationScoped
@RequiredArgsConstructor
public class PhotoLibraryService {

    private final PhotoRepository photoRepository;
    private final AlbumService albumService;
    private final PhotoMapper photoMapper;

    @Transactional
    public PhotoResponse.PhotoSingle create(PhotoItemRequest.Create req) {
        if (req.ownerId() == null) throw new BadRequestException("ownerId is required");
        if (req.imageUrl() == null || req.imageUrl().isBlank()) {
            throw new BadRequestException("imageUrl is required");
        }
        Long albumId = req.albumId();
        if (albumId != null) {
            albumService.requireAlbum(albumId);
        }
        var photo = Photo.builder()
                .ownerId(req.ownerId())
                .albumId(albumId)
                .title(req.title())
                .description(req.description())
                .imageKey(req.imageKey())
                .imageUrl(req.imageUrl())
                .thumbnailUrl(req.thumbnailUrl())
                .width(req.width())
                .height(req.height())
                .takenAt(req.takenAt())
                .build();
        photoRepository.persist(photo);
        return photoMapper.photo(req.requestId(), photo);
    }

    public PhotoResponse.PhotoSingle getById(PhotoItemRequest.GetById req) {
        return photoMapper.photo(req.requestId(), requirePhoto(req.id()));
    }

    public PhotoResponse.Page getAll(PhotoItemRequest.GetAll req) {
        var jpql = new StringBuilder("1=1");
        Map<String, Object> params = new HashMap<>();
        if (req.ownerId() != null) {
            jpql.append(" and ownerId = :ownerId");
            params.put("ownerId", req.ownerId());
        }
        if (req.albumId() != null) {
            jpql.append(" and albumId = :albumId");
            params.put("albumId", req.albumId());
        }
        if (req.titleLike() != null && !req.titleLike().isBlank()) {
            jpql.append(" and lower(title) like :titleLike");
            params.put("titleLike", "%" + req.titleLike().toLowerCase() + "%");
        }
        jpql.append(" order by coalesce(takenAt, createdAt) desc");

        var query = photoRepository.find(jpql.toString(), params);
        query.page(Page.of(req.page(), req.size()));
        List<PhotoResponse> content = query.list().stream()
                .<PhotoResponse>map(photo -> photoMapper.photo(req.requestId(), photo))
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
    public PhotoResponse.PhotoSingle update(PhotoItemRequest.Update req) {
        var photo = requirePhoto(req.id());
        var u = req.updates() == null ? Map.<String, Object>of() : req.updates();

        if (u.containsKey("albumId")) {
            var albumId = asLong(u.get("albumId"));
            if (albumId != null) albumService.requireAlbum(albumId);
            photo.setAlbumId(albumId);
        }
        if (u.containsKey("title")) photo.setTitle(asString(u.get("title")));
        if (u.containsKey("description")) photo.setDescription(asString(u.get("description")));
        if (u.containsKey("imageKey")) photo.setImageKey(asString(u.get("imageKey")));
        if (u.containsKey("imageUrl")) {
            var imageUrl = asString(u.get("imageUrl"));
            if (imageUrl == null || imageUrl.isBlank()) {
                throw new BadRequestException("imageUrl cannot be blank");
            }
            photo.setImageUrl(imageUrl);
        }
        if (u.containsKey("thumbnailUrl")) photo.setThumbnailUrl(asString(u.get("thumbnailUrl")));
        if (u.containsKey("width")) photo.setWidth(asInteger(u.get("width")));
        if (u.containsKey("height")) photo.setHeight(asInteger(u.get("height")));
        if (u.containsKey("takenAt")) photo.setTakenAt(asDateTime(u.get("takenAt")));

        return photoMapper.photo(req.requestId(), photo);
    }

    @Transactional
    public PhotoResponse.Deleted delete(PhotoItemRequest.Delete req) {
        if (!photoRepository.deleteById(req.id())) {
            throw new NotFoundException("Photo " + req.id() + " not found");
        }
        return PhotoResponse.Deleted.builder()
                .requestId(req.requestId())
                .id(req.id())
                .deletedEntity("PHOTO")
                .build();
    }

    public Photo requirePhoto(Long id) {
        return photoRepository.findByIdOptional(id)
                .orElseThrow(() -> new NotFoundException("Photo " + id + " not found"));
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

    private static Long asLong(Object value) {
        if (value == null) return null;
        if (value instanceof Number number) return number.longValue();
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException e) {
            throw new BadRequestException("Expected a number but got: " + value);
        }
    }

    private static LocalDateTime asDateTime(Object value) {
        if (value == null) return null;
        try {
            return LocalDateTime.parse(String.valueOf(value));
        } catch (DateTimeParseException e) {
            throw new BadRequestException("Expected an ISO-8601 date-time but got: " + value);
        }
    }
}

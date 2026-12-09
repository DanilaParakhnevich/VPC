package by.parakhnevich.photo.utils;

import by.parakhnevich.common.dto.response.photo.PhotoResponse;
import by.parakhnevich.photo.domain.entity.Photo;
import by.parakhnevich.photo.domain.entity.PhotoAlbum;
import by.parakhnevich.photo.repository.PhotoRepository;
import jakarta.enterprise.context.ApplicationScoped;
import lombok.RequiredArgsConstructor;

/**
 * Created by agallochum on 2026-12-10
 */
@ApplicationScoped
@RequiredArgsConstructor
public class PhotoMapper {

    private final PhotoRepository photoRepository;

    public PhotoResponse.AlbumSingle album(String requestId, PhotoAlbum album) {
        return PhotoResponse.AlbumSingle.builder()
                .requestId(requestId)
                .id(album.getId())
                .ownerId(album.getOwnerId())
                .title(album.getTitle())
                .description(album.getDescription())
                .coverUrl(album.getCoverUrl())
                .photoCount(photoRepository.countByAlbum(album.getId()))
                .createdAt(album.getCreatedAt())
                .updatedAt(album.getUpdatedAt())
                .build();
    }

    public PhotoResponse.PhotoSingle photo(String requestId, Photo photo) {
        return PhotoResponse.PhotoSingle.builder()
                .requestId(requestId)
                .id(photo.getId())
                .ownerId(photo.getOwnerId())
                .albumId(photo.getAlbumId())
                .title(photo.getTitle())
                .description(photo.getDescription())
                .imageKey(photo.getImageKey())
                .imageUrl(photo.getImageUrl())
                .thumbnailUrl(photo.getThumbnailUrl())
                .width(photo.getWidth())
                .height(photo.getHeight())
                .takenAt(photo.getTakenAt())
                .createdAt(photo.getCreatedAt())
                .updatedAt(photo.getUpdatedAt())
                .build();
    }
}

package by.parakhnevich.gateway.domain.dto.request.photo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Payload for creating a photo; owner is the current user")
public class CreatePhotoRequestDto {

    private Long albumId;
    private String title;
    private String description;

    @Schema(description = "S3 key of the uploaded image (from /api/photos/upload-url). "
            + "When present and thumbnailUrl is empty, a thumbnail is generated automatically")
    private String imageKey;

    @Schema(description = "Permanent public URL of the uploaded image",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private String imageUrl;

    @Schema(description = "Permanent public URL of the thumbnail; generated when omitted")
    private String thumbnailUrl;

    private Integer width;
    private Integer height;
    private LocalDateTime takenAt;
}

package by.parakhnevich.gateway.domain.dto.request.photo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Payload for creating a photo album; owner is the current user")
public class CreateAlbumRequestDto {

    @Schema(example = "Trip to Italy", requiredMode = Schema.RequiredMode.REQUIRED)
    private String title;
    private String description;
    @Schema(description = "Cover public URL (from /api/media/photos/upload-url)")
    private String coverUrl;
}

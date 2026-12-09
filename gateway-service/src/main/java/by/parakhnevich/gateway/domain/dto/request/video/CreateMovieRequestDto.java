package by.parakhnevich.gateway.domain.dto.request.video;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Payload for creating a movie")
public class CreateMovieRequestDto {

    @Schema(example = "Interstellar", requiredMode = Schema.RequiredMode.REQUIRED)
    private String title;
    private String description;
    @Schema(example = "2014")
    private Integer releaseYear;
    @Schema(description = "Poster public URL (from /api/media/photos/upload-url)")
    private String posterUrl;
    @Schema(description = "Backdrop public URL")
    private String backdropUrl;
    @Schema(description = "S3 key of the uploaded video (from upload-url)")
    private String videoKey;
    @Schema(description = "S3 key of the WebVTT subtitles")
    private String subtitleKey;
    @Schema(description = "Duration in seconds")
    private Integer durationSeconds;
}

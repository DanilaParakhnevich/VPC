package by.parakhnevich.gateway.domain.dto.request.video;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Payload for creating an episode")
public class CreateEpisodeRequestDto {

    @Schema(example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long seasonId;
    @Schema(example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer number;
    @Schema(example = "Secrets")
    private String title;
    private String description;
    @Schema(description = "S3 key of the uploaded video (from upload-url)")
    private String videoKey;
    @Schema(description = "S3 key of the WebVTT subtitles")
    private String subtitleKey;
    private Integer durationSeconds;
}

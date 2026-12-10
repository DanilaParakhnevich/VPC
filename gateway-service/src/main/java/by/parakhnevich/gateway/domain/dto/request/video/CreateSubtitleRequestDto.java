package by.parakhnevich.gateway.domain.dto.request.video;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Payload for creating a subtitle translation. Exactly one of movieId / episodeId")
public class CreateSubtitleRequestDto {

    private Long movieId;
    private Long episodeId;
    @Schema(example = "English (SDH)", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;
    @Schema(example = "en")
    private String language;
    @Schema(description = "S3 key of the WebVTT file; omit it when using /upload-url + /media")
    private String subtitleKey;
}

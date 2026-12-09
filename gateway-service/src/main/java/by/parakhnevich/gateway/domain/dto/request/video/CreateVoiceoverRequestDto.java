package by.parakhnevich.gateway.domain.dto.request.video;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Payload for creating a voiceover (dub). Exactly one of movieId / episodeId")
public class CreateVoiceoverRequestDto {

    private Long movieId;
    private Long episodeId;
    @Schema(example = "Jaskier Dub", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;
    @Schema(example = "ru")
    private String language;
    @Schema(description = "Full video file key for this dub")
    private String videoKey;
    @Schema(description = "Audio-only dub key (used when no video is provided)")
    private String audioKey;
    @Schema(description = "S3 key of the WebVTT subtitles for this dub")
    private String subtitleKey;
}

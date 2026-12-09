package by.parakhnevich.gateway.domain.dto.request.video;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Attaches uploaded dub media to a voiceover; replaced files are deleted from S3")
public class VoiceoverMediaRequestDto {

    @Schema(description = "S3 key of a full video dub")
    private String videoKey;

    @Schema(description = "S3 key of an audio-only dub")
    private String audioKey;

    @Schema(description = "S3 key of the WebVTT subtitles; null removes subtitles")
    private String subtitleKey;
}

package by.parakhnevich.gateway.domain.dto.request.music.track;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Attaches uploaded media to the track; previous audio/subtitles are deleted from S3")
public class TrackMediaRequestDto {

    @Schema(description = "S3 key of the uploaded audio/video (from upload-url)",
            example = "music/1/5b0f3e2a-....mp3", requiredMode = Schema.RequiredMode.REQUIRED)
    private String audioKey;

    @Schema(description = "S3 key of the WebVTT subtitles; omit or null to remove subtitles",
            example = "music/1/7d1c9a44-....vtt", nullable = true)
    private String subtitleKey;

    @Schema(description = "Duration in seconds; omit to let the server detect it from the uploaded file",
            example = "825", nullable = true)
    private Integer duration;
}

package by.parakhnevich.gateway.domain.dto.request.video;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Attaches uploaded video/subtitles to a movie or episode; replaced files are deleted from S3")
public class VideoMediaRequestDto {

    @Schema(description = "S3 key of the uploaded video", requiredMode = Schema.RequiredMode.REQUIRED,
            example = "video/1/5b0f3e2a-....mp4")
    private String videoKey;

    @Schema(description = "S3 key of the WebVTT subtitles; null removes subtitles")
    private String subtitleKey;

    @Schema(description = "Duration in seconds; omit to let the server probe the file")
    private Integer duration;
}

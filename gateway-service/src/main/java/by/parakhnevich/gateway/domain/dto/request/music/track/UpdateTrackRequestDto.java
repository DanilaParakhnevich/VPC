package by.parakhnevich.gateway.domain.dto.request.music.track;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "Partial update - only provided fields change")
public class UpdateTrackRequestDto {

    @Schema(example = "Deliverance")
    private String title;
    @Schema(example = "trk-a3f8b2c1")
    private String trackPathId;
    @Schema(description = "S3 object key of the subtitle file (VTT/LRC)", example = "music/42/8f1c.vtt")
    private String subtitlePathId;
    @Schema(example = "825")
    private Integer duration;
    private List<Long> bandIds;
    private List<Long> collectionIds;
    private List<Long> genreIds;
}
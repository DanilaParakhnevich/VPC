package by.parakhnevich.gateway.domain.dto.request.video;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Payload for creating a season")
public class CreateSeasonRequestDto {

    @Schema(example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long seriesId;
    @Schema(example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer number;
    @Schema(example = "Season 1")
    private String title;
    private String posterUrl;
}

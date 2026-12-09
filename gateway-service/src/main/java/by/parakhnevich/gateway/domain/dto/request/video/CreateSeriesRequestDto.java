package by.parakhnevich.gateway.domain.dto.request.video;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Payload for creating a series")
public class CreateSeriesRequestDto {

    @Schema(example = "Dark", requiredMode = Schema.RequiredMode.REQUIRED)
    private String title;
    private String description;
    @Schema(example = "2017")
    private Integer startYear;
    @Schema(example = "2020")
    private Integer endYear;
    private String posterUrl;
    private String backdropUrl;
}

package by.parakhnevich.gateway.domain.dto.request.video;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Rating payload, score from 1 to 10")
public class RatingRequestDto {

    @Schema(example = "8", minimum = "1", maximum = "10", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer score;
}

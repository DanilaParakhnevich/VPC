package by.parakhnevich.gateway.domain.dto.request.music.band;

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
public class UpdateBandRequestDto {

    @Schema(example = "Opeth")
    private String name;
    @Schema(example = "Progressive metal")
    private String description;
    @Schema(example = "SE")
    private String geo;
    @Schema(example = "a3f8b2c1")
    private String imageUrl;
    @Schema(description = "Musician IDs (replaces the whole list)", example = "[1, 2]")
    private List<Long> musicianIds;
    @Schema(description = "Genre IDs (replaces the whole list)", example = "[3]")
    private List<Long> genreIds;
}
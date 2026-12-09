package by.parakhnevich.gateway.domain.dto.request.music.playlist;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Created by agallochum on 2026-12-09
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "Partial update - only provided fields change")
public class UpdatePlaylistRequestDto {

    @Schema(example = "Road trip 2026")
    private String title;
    private String description;
    private String imageUrl;
}

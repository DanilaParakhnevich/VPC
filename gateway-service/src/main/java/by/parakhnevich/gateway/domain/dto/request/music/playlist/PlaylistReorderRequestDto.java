package by.parakhnevich.gateway.domain.dto.request.music.playlist;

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
@Schema(description = "Move a track to the given 0-based position")
public class PlaylistReorderRequestDto {

    @Schema(example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
    private int position;
}

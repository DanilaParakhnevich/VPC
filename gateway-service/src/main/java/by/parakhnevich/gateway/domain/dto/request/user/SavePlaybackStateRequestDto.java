package by.parakhnevich.gateway.domain.dto.request.user;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * Created by agallochum on 2026-12-09
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "Current playback state, synced across devices")
public class SavePlaybackStateRequestDto {

    @Schema(example = "42")
    private Long trackId;
    @Schema(description = "Playback position in milliseconds", example = "15230")
    private Long positionMs;
    @Schema(description = "Ordered track ids of the queue")
    private List<Long> queue;
    @Schema(description = "Index of the current track inside the queue", example = "3")
    private Integer queueIndex;
    @Schema(description = "OFF | ONE | ALL", example = "OFF")
    private String repeatMode;
    @Schema(example = "false")
    private Boolean shuffle;
}

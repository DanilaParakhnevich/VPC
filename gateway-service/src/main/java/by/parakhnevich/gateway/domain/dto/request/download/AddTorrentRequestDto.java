package by.parakhnevich.gateway.domain.dto.request.download;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Payload for adding a torrent by magnet link")
public class AddTorrentRequestDto {

    @Schema(description = "Magnet link (magnet:?xt=...)",
            requiredMode = Schema.RequiredMode.REQUIRED,
            example = "magnet:?xt=urn:btih:...")
    private String magnet;
    @Schema(description = "Absolute path inside the qBittorrent container, defaults to /downloads")
    private String savePath;
    @Schema(description = "Add the torrent paused", example = "false")
    private Boolean paused;
    @Schema(description = "Optional qBittorrent category")
    private String category;
}

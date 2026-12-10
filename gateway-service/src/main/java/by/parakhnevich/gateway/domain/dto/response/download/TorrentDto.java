package by.parakhnevich.gateway.domain.dto.response.download;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * A torrent as reported by qBittorrent /api/v2/torrents/info.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TorrentDto(
        String hash,
        String name,
        @JsonProperty("size") Long size,
        @JsonProperty("total_size") Long totalSize,
        Double progress,
        @JsonProperty("dlspeed") Long downloadSpeed,
        @JsonProperty("upspeed") Long uploadSpeed,
        @JsonProperty("eta") Long eta,
        String state,
        String category,
        @JsonProperty("save_path") String savePath,
        @JsonProperty("content_path") String contentPath,
        @JsonProperty("added_on") Long addedOn,
        @JsonProperty("completion_on") Long completionOn,
        @JsonProperty("num_complete") Integer seeds,
        @JsonProperty("num_incomplete") Integer leechers,
        Double ratio,
        Long downloaded,
        Long uploaded,
        @JsonProperty("amount_left") Long amountLeft
) {
}

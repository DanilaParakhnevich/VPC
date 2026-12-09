package by.parakhnevich.gateway.domain.dto.response.asr;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Created by agallochum on 2026-12-10
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Schema(name = "AsrJob", description = "Speech-to-text job state; vtt/lrc/text appear when status is DONE")
public class AsrJobResponseDto {

    private String jobId;
    private String status;
    private Double progress;
    private String language;
    private Double durationSeconds;
    private String vtt;
    private String lrc;
    private String text;
    private String error;
}

package by.parakhnevich.gateway.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * qBittorrent Web API client: torrents are added, polled and deleted through
 * the download-service side of the stack (see DownloadController).
 */
@Configuration
public class DownloadClientConfig {

    @Bean
    public RestClient qbittorrentRestClient(
            @Value("${downloads.qbittorrent-base-url:http://qbittorrent:8080}") String baseUrl,
            @Value("${downloads.connect-timeout-seconds:5}") long connectSeconds,
            @Value("${downloads.read-timeout-seconds:60}") long readSeconds) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(connectSeconds));
        factory.setReadTimeout(Duration.ofSeconds(readSeconds));
        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .build();
    }
}

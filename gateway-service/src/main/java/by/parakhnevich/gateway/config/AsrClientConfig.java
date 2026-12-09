package by.parakhnevich.gateway.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * Created by agallochum on 2026-12-10
 */
@Configuration
public class AsrClientConfig {

    @Bean
    public RestClient asrRestClient(
            @Value("${asr.base-url:http://asr-service:8080}") String baseUrl,
            @Value("${asr.connect-timeout-seconds:5}") long connectSeconds,
            @Value("${asr.read-timeout-seconds:120}") long readSeconds) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(connectSeconds));
        factory.setReadTimeout(Duration.ofSeconds(readSeconds));
        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .build();
    }
}

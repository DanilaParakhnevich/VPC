package by.parakhnevich.gateway.config;

import by.parakhnevich.common.dto.response.music.MusicResponse;
import by.parakhnevich.common.dto.response.music.MusicResponseDeserializer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * Created by agallochum on 2026-05-17
 */
@Configuration
public class JacksonConfig {

    @Bean
    @Primary
    public ObjectMapper objectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        SimpleModule musicModule = new SimpleModule();
        musicModule.addDeserializer(MusicResponse.class, new MusicResponseDeserializer());
        mapper.registerModule(musicModule);
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        return mapper;
    }
}
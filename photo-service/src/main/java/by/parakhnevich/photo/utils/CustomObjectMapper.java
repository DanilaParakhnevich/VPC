package by.parakhnevich.photo.utils;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Created by agallochum on 2026-12-10
 */
@ApplicationScoped
public class CustomObjectMapper extends ObjectMapper {
    public CustomObjectMapper() {
        super();
        registerModule(new JavaTimeModule());
        disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }
}

package by.parakhnevich.common.dto.response.music;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;

/**
 * Dispatches MusicResponse payloads by responseType/entity explicitly.
 * Jackson cannot serialize two chained type ids (responseType + entity),
 * so deserialization matches the concrete class from the payload itself.
 */
public class MusicResponseDeserializer extends JsonDeserializer<MusicResponse> {

    @Override
    public MusicResponse deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
        JsonNode node = p.getCodec().readTree(p);
        String responseType = node.path("responseType").asText();
        String entity = node.path("entity").asText();

        return switch (responseType) {
            case "SINGLE" -> switch (entity) {
                case "BAND" -> p.getCodec().treeToValue(node, MusicResponse.BandSingle.class);
                case "TRACK" -> p.getCodec().treeToValue(node, MusicResponse.TrackSingle.class);
                case "GENRE" -> p.getCodec().treeToValue(node, MusicResponse.GenreSingle.class);
                case "MUSICIAN" -> p.getCodec().treeToValue(node, MusicResponse.MusicianSingle.class);
                case "COLLECTION" -> p.getCodec().treeToValue(node, MusicResponse.CollectionSingle.class);
                case "PLAYLIST" -> p.getCodec().treeToValue(node, MusicResponse.PlaylistSingle.class);
                case "COLLECTION_EXPORT" -> p.getCodec().treeToValue(node, MusicResponse.CollectionExport.class);
                case "DELETED" -> p.getCodec().treeToValue(node, MusicResponse.Deleted.class);
                default -> throw JsonMappingException.from(p, "Unknown music entity: " + entity);
            };
            case "PAGE" -> p.getCodec().treeToValue(node, MusicResponse.Page.class);
            case "ERROR" -> p.getCodec().treeToValue(node, MusicResponse.ErrorResponse.class);
            default -> throw JsonMappingException.from(p, "Unknown responseType: " + responseType);
        };
    }
}

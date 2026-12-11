package company.evo.jmorphy2;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;


public class JSONUtils {
    // Integral numbers are read as Long (not Integer) to preserve the behaviour
    // of the previous noggit-based parser, which the dictionary metadata relies on.
    private static final JsonMapper MAPPER = JsonMapper.builder()
        .enable(DeserializationFeature.USE_LONG_FOR_INTS)
        .build();

    public static Object parseJSON(InputStream stream) throws IOException {
        return MAPPER.readValue(stream, Object.class);
    }

    // a JSON array of strings, read straight into a String[] of the length the dictionary's meta.json gives
    // (suffixes_length, gramtab_length): no list grows while it's read and none is copied into an array afterwards.
    // An array holding more or fewer strings than expected still loads
    public static String[] parseStringArray(InputStream stream, int expectedLength) throws IOException {
        try (JsonParser parser = MAPPER.createParser(stream)) {
            if (parser.nextToken() != JsonToken.START_ARRAY) {
                throw new IOException("a JSON array of strings expected");
            }
            String[] strings = new String[Math.max(0, expectedLength)];
            int size = 0;
            for (JsonToken token = parser.nextToken(); token != JsonToken.END_ARRAY; token = parser.nextToken()) {
                if (token != JsonToken.VALUE_STRING) {
                    throw new IOException("a JSON array of strings expected, found " + token + " at element " + size);
                }
                if (size == strings.length) {
                    strings = Arrays.copyOf(strings, Math.max(16, size + (size >> 1)));
                }
                strings[size++] = parser.getString();
            }
            return size == strings.length ? strings : Arrays.copyOf(strings, size);
        }
    }
}

package company.evo.jmorphy2;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;


@Execution(ExecutionMode.CONCURRENT)
public class JSONUtilsTest {
    private static Object parse(String json) throws IOException {
        InputStream stream = new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8));
        return JSONUtils.parseJSON(stream);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testScalarTypes() throws IOException {
        Map<String,Object> obj = (Map<String,Object>) parse(
            "{\"i\": 5, \"big\": 10000000000, \"d\": 1.5, \"s\": \"text\", \"b\": true, \"n\": null}");

        // Integral numbers must come back as Long (not Integer) so that the
        // dictionary metadata casts like (long) map.get(...) keep working.
        assertTrue(obj.get("i") instanceof Long);
        assertEquals(5L, obj.get("i"));
        assertEquals(10000000000L, obj.get("big"));
        long unboxed = (long) obj.get("i");
        assertEquals(5L, unboxed);

        assertTrue(obj.get("d") instanceof Double);
        assertEquals(1.5, (Double) obj.get("d"), 0.0);

        assertEquals("text", obj.get("s"));
        assertEquals(Boolean.TRUE, obj.get("b"));
        assertNull(obj.get("n"));
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testContainerTypes() throws IOException {
        Object arr = parse("[1, 2, 3]");
        assertTrue(arr instanceof List);
        List<Object> list = (List<Object>) arr;
        assertEquals(3, list.size());
        assertEquals(1L, list.get(0));

        Object obj = parse("{\"k\": \"v\"}");
        assertTrue(obj instanceof Map);
        assertEquals("v", ((Map<String,Object>) obj).get("k"));
    }

    private static String[] parseStrings(String json, int expectedLength) throws IOException {
        return JSONUtils.parseStringArray(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)), expectedLength);
    }

    @Test
    public void test_parseStringArray_expectedLength() throws IOException {
        assertArrayEquals(new String[]{"", "а", "ями", "NOUN,anim sing,nomn"},
            parseStrings("[\"\", \"а\", \"ями\", \"NOUN,anim sing,nomn\"]", 4));
        assertArrayEquals(new String[0], parseStrings("[]", 0));
    }

    @Test
    public void test_parseStringArray_moreThanExpected() throws IOException {
        assertArrayEquals(new String[]{"a", "b", "c"}, parseStrings("[\"a\", \"b\", \"c\"]", 1));
        assertArrayEquals(new String[]{"a", "b"}, parseStrings("[\"a\", \"b\"]", 0));

        final StringBuilder json = new StringBuilder("[");
        final String[] expected = new String[100];
        for (int i = 0; i < expected.length; i++) {
            expected[i] = "s" + i;
            json.append(i == 0 ? "" : ",").append('"').append(expected[i]).append('"');
        }
        assertArrayEquals(expected, parseStrings(json.append(']').toString(), 3));
    }

    @Test
    public void test_parseStringArray_fewerThanExpected() throws IOException {
        assertArrayEquals(new String[]{"a", "b"}, parseStrings("[\"a\", \"b\"]", 5));
        assertArrayEquals(new String[0], parseStrings("[]", 5));
        assertArrayEquals(new String[]{"a"}, parseStrings("[\"a\"]", -1));
    }

    @Test
    public void test_parseStringArray_notAnArrayOfStrings() {
        assertThrows(IOException.class, () -> parseStrings("{\"k\": \"v\"}", 1));
        assertThrows(IOException.class, () -> parseStrings("[\"a\", 1]", 2));
        assertThrows(IOException.class, () -> parseStrings("[\"a\", [\"b\"]]", 2));
        assertThrows(IOException.class, () -> parseStrings("[\"a\", null]", 2));
    }
}

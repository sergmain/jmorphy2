package company.evo.dawg;

import company.evo.jmorphy2.MorphAnalyzer;
import company.evo.jmorphy2.ParsedWord;
import company.evo.jmorphy2.ResourceFileLoader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Dict.followString / followChar and IntegerDAWG.getInt walk the UTF-8 bytes without building them - they must land
// exactly where followBytes(s.getBytes(UTF_8)) and get(key) land
@Execution(ExecutionMode.CONCURRENT)
public class DictTest {
    private static final String DICT_PATH = "/company/evo/jmorphy2/ru/pymorphy2_dicts";

    private static List<String> unigramWords() throws IOException {
        try (InputStream in = DictTest.class.getResourceAsStream("/company/evo/jmorphy2/unigrams.txt");
             BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            return reader.lines().map(line -> line.split("\t")[0]).collect(Collectors.toList());
        }
    }

    private static Dict wordsDict() throws IOException {
        try (InputStream in = DictTest.class.getResourceAsStream(DICT_PATH + "/words.dawg")) {
            return new DAWG(in).dict;
        }
    }

    @Test
    public void test_followString_sameAsFollowBytes() throws IOException {
        final Dict dict = wordsDict();
        final List<String> strings = new ArrayList<>(unigramWords());
        strings.addAll(List.of("", "abc", "ёлка", "Ёж", "日本", "😀", "\uD800", "a\uDC00b", "x😀y", "􏿿"));

        int found = 0;
        for (String s : strings) {
            final int expected = dict.followBytes(s.getBytes(StandardCharsets.UTF_8), Dict.ROOT);
            assertEquals(expected, dict.followString(s, Dict.ROOT), s);
            if (expected != Dict.MISSING) {
                found++;
            }
        }
        assertTrue(found > 1000, "words found in words.dawg: " + found);
    }

    @Test
    public void test_followChar_sameAsFollowBytesOfTheChar() throws IOException {
        final Dict dict = wordsDict();
        for (int c = 0; c <= 0xFFFF; c++) {
            final char ch = (char) c;
            assertEquals(dict.followBytes(String.valueOf(ch).getBytes(StandardCharsets.UTF_8), Dict.ROOT), dict.followChar(ch, Dict.ROOT), "char " + c);
        }
    }

    @Test
    public void test_getInt_sameAsGetOfConcatenatedKey() throws IOException {
        final IntegerDAWG probabilities;
        try (InputStream in = DictTest.class.getResourceAsStream(DICT_PATH + "/p_t_given_w.intdawg")) {
            probabilities = new IntegerDAWG(in);
        }
        final MorphAnalyzer morph = new MorphAnalyzer.Builder().fileLoader(new ResourceFileLoader(DICT_PATH)).cacheSize(0).build();

        int hits = 0;
        for (String word : unigramWords()) {
            for (ParsedWord parsed : morph.parse(word)) {
                final Integer expected = probabilities.get(parsed.foundWord + ":" + parsed.tag, 0);
                assertEquals(expected.intValue(), probabilities.getInt(parsed.foundWord, ':', parsed.tag.toString(), 0), word + " " + parsed.tag);
                if (expected != 0) {
                    hits++;
                }
            }
        }
        assertTrue(hits > 100, "word:tag keys found in p_t_given_w: " + hits);
    }
}

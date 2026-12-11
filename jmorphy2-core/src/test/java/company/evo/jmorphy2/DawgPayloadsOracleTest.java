package company.evo.jmorphy2;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// WordsDAWG.similarWords() and SuffixesDAWG.similarSuffixes() against an oracle: a reader of the dawgdic file format
// written here, independent of company.evo.dawg, walks every key 'word 0x01 base64(record) \n' of a dictionary file and
// decodes the records itself. Every word and suffix of the ru and uk dictionaries must come back with exactly the records,
// in exactly the order, the file holds
@Execution(ExecutionMode.CONCURRENT)
public class DawgPayloadsOracleTest {
    private static final String DICT_PATH = "/company/evo/jmorphy2/%s/pymorphy2_dicts";

    @Test
    public void test_wordsDawg_everyWord_ru() throws IOException {
        checkWords("ru", 5_097_793);
    }

    @Test
    public void test_wordsDawg_everyWord_uk() throws IOException {
        checkWords("uk", 3_784_813);
    }

    @Test
    public void test_predictionSuffixesDawg_everySuffix_ru() throws IOException {
        checkSuffixes("ru", 370_813, 1_904, 21);
    }

    @Test
    public void test_predictionSuffixesDawg_everySuffix_uk() throws IOException {
        // prediction-suffixes-1..3.dawg of uk hold no key: 256 empty units and an empty guide
        checkSuffixes("uk", 415_223, 0, 0, 0);
    }

    private static void checkWords(String lang, long expectedRecords) throws IOException {
        final WordsDAWG words;
        try (InputStream in = resource(lang, "words.dawg")) {
            words = new WordsDAWG(in);
        }
        final long[] lookups = {0};
        final Result result = check(read(lang, "words.dawg"), 2, word -> {
            final List<String> actual = new ArrayList<>();
            for (WordsDAWG.WordForm wf : words.similarWords(word, null)) {
                actual.add(wf.word + " " + wf.paradigmId + "/" + wf.idx);
            }
            // the generic similarItems() must give the same payloads, as bytes - checked for every 64th word
            return lookups[0]++ % 64 == 0 ? sameAsPayloads(actual, words.similarItems(word), 2) : actual;
        });
        assertEquals(expectedRecords, result.records, lang + ": records in words.dawg");
        assertTrue(result.mismatches.isEmpty(), lang + ": " + result.mismatches.size() + " of " + result.words + " words differ:\n"
            + String.join("\n", result.mismatches.subList(0, Math.min(10, result.mismatches.size()))));
    }

    private static void checkSuffixes(String lang, long... expectedRecords) throws IOException {
        for (int n = 0; n < expectedRecords.length; n++) {
            final String file = "prediction-suffixes-" + n + ".dawg";
            final SuffixesDAWG suffixes;
            try (InputStream in = resource(lang, file)) {
                suffixes = new SuffixesDAWG(in);
            }
            final Result result = check(read(lang, file), 3, suffix -> {
                final List<String> actual = new ArrayList<>();
                for (SuffixesDAWG.SuffixForm sf : suffixes.similarSuffixes(suffix, null)) {
                    actual.add(sf.word + " " + sf.count + "/" + sf.paradigmId + "/" + sf.idx);
                }
                // the generic similarItems() must give the same payloads, as bytes
                return sameAsPayloads(actual, suffixes.similarItems(suffix), 3);
            });
            assertEquals(expectedRecords[n], result.records, lang + ": records in " + file);
            assertTrue(result.mismatches.isEmpty(), lang + "/" + file + ": " + result.mismatches.size() + " of " + result.words + " suffixes differ:\n"
                + String.join("\n", result.mismatches.subList(0, Math.min(10, result.mismatches.size()))));
        }
    }

    // actual when the payloads, read as big-endian shorts, say the same; otherwise a list naming the difference
    private static List<String> sameAsPayloads(List<String> actual, List<company.evo.dawg.PayloadsDAWG.Payload> payloads, int shortsPerPayload) {
        final List<String> fromPayloads = new ArrayList<>();
        for (company.evo.dawg.PayloadsDAWG.Payload p : payloads) {
            final ByteBuffer shorts = ByteBuffer.wrap(p.value);
            final StringBuilder sb = new StringBuilder(p.key).append(' ');
            for (int i = 0; i < shortsPerPayload; i++) {
                sb.append(i == 0 ? "" : "/").append(shorts.getShort());
            }
            if (shorts.hasRemaining()) {
                sb.append(" +").append(shorts.remaining()).append(" bytes");
            }
            fromPayloads.add(sb.toString());
        }
        return fromPayloads.equals(actual) ? actual : List.of("similarItems() differs: " + fromPayloads, "typed lookup: " + actual);
    }

    private interface Lookup {
        List<String> records(String word) throws IOException;
    }

    private static final class Result {
        long records;
        long words;
        final List<String> mismatches = new ArrayList<>();
    }

    // dawgdic: a unit is uint32; bits 0-7 label (bit 31 marks a leaf unit), bit 8 'has a leaf', bit 9 'offset extension',
    // bits 10-31 offset. A transition by label l from unit i goes to i ^ offset(i) ^ l and exists when that unit's label is l.
    // The guide holds, per unit, the label of its first child and the label of its next sibling (0 = none)
    private record Dawg(int[] units, byte[] guide) {
        int follow(int label, int index) {
            final int base = units[index];
            final int offset = (base >>> 10) << ((base & (1 << 9)) >>> 6);
            final int next = index ^ offset ^ label;
            return (units[next] & (0x80000000 | 0xFF)) == label ? next : -1;
        }

        boolean hasLeaf(int index) {
            return (units[index] & (1 << 8)) != 0;
        }

        int child(int index) {
            return guide[index * 2] & 0xFF;
        }

        int sibling(int index) {
            return guide[index * 2 + 1] & 0xFF;
        }
    }

    // file: int32 LE unit count, the units (int32 LE), int32 LE guide unit count, 2 guide bytes per unit
    private static Dawg read(String lang, String file) throws IOException {
        final byte[] bytes;
        try (InputStream in = resource(lang, file)) {
            bytes = in.readAllBytes();
        }
        final ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        final int[] units = new int[buffer.getInt()];
        for (int i = 0; i < units.length; i++) {
            units[i] = buffer.getInt();
        }
        final byte[] guide = new byte[buffer.getInt() * 2];
        buffer.get(guide);
        assertEquals(0, buffer.remaining(), file + ": bytes after the guide");
        return new Dawg(units, guide);
    }

    // walks every key in key order and compares, word by word, the decoded records with what the lookup returns
    private static Result check(Dawg dawg, int shortsPerRecord, Lookup lookup) throws IOException {
        final Result result = new Result();
        final Walker walker = new Walker(dawg, shortsPerRecord, lookup, result);
        // an empty guide: the DAWG holds no key
        if (dawg.guide().length > 0) {
            walker.walk(0, 0);
        }
        walker.flush();
        return result;
    }

    private static final class Walker {
        private final Dawg dawg;
        private final int shortsPerRecord;
        private final Lookup lookup;
        private final Result result;
        private final byte[] key = new byte[1024];
        private byte[] word = null;
        private final List<String> expected = new ArrayList<>();

        Walker(Dawg dawg, int shortsPerRecord, Lookup lookup, Result result) {
            this.dawg = dawg;
            this.shortsPerRecord = shortsPerRecord;
            this.lookup = lookup;
            this.result = result;
        }

        void walk(int index, int length) throws IOException {
            if (dawg.hasLeaf(index)) {
                onKey(length);
            }
            for (int label = dawg.child(index); label != 0; ) {
                final int next = dawg.follow(label, index);
                key[length] = (byte) label;
                walk(next, length + 1);
                label = dawg.sibling(next);
            }
        }

        private void onKey(int length) throws IOException {
            int separator = 0;
            while (separator < length && key[separator] != 0x01) {
                separator++;
            }
            assertTrue(separator < length && key[length - 1] == '\n', "key without 0x01 or trailing '\\n': " + Arrays.toString(Arrays.copyOf(key, length)));
            final byte[] keyWord = Arrays.copyOf(key, separator);
            if (word != null && !Arrays.equals(word, keyWord)) {
                flush();
            }
            word = keyWord;

            final byte[] record = Base64.getDecoder().decode(Arrays.copyOfRange(key, separator + 1, length - 1));
            assertEquals(shortsPerRecord * 2, record.length, "record length");
            final ByteBuffer shorts = ByteBuffer.wrap(record);
            final StringBuilder sb = new StringBuilder(new String(keyWord, StandardCharsets.UTF_8)).append(' ');
            for (int i = 0; i < shortsPerRecord; i++) {
                sb.append(i == 0 ? "" : "/").append(shorts.getShort());
            }
            expected.add(sb.toString());
            result.records++;
        }

        void flush() throws IOException {
            if (word == null) {
                return;
            }
            final String w = new String(word, StandardCharsets.UTF_8);
            final List<String> actual = lookup.records(w);
            if (!actual.equals(expected)) {
                result.mismatches.add(w + "\n  expected: " + expected + "\n  actual:   " + actual);
            }
            result.words++;
            expected.clear();
            word = null;
        }
    }

    private static InputStream resource(String lang, String file) {
        return Objects.requireNonNull(DawgPayloadsOracleTest.class.getResourceAsStream(String.format(DICT_PATH, lang) + "/" + file), lang + "/" + file);
    }
}

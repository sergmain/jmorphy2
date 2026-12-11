package company.evo.dawg;

import java.io.DataInput;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.List;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;

import org.jspecify.annotations.Nullable;


public class PayloadsDAWG extends DAWG {
    private static final byte PAYLOAD_SEPARATOR = 0x01;

    // null when the payloads were decoded into the records table at load - nothing walks the payload part after that
    private final @Nullable Guide guide;

    // The payloads decoded once, at load, for a DAWG whose payloads all have the same width (WordsDAWG: 2 shorts,
    // SuffixesDAWG: 3). For the node i reached by 'key 0x01', recordsAt[i] is the position in records of that node's
    // payload count n, followed by its n payloads of shortsPerPayload big-endian shorts each; -1 for every other node.
    // Keys whose payloads are all the same end in one merged DAWG node, so they share one entry
    private final int @Nullable [] recordsAt;
    private final short @Nullable [] records;
    private final int shortsPerPayload;

    public PayloadsDAWG(InputStream stream) throws IOException {
        super(stream);
        guide = new Guide(input);
        recordsAt = null;
        records = null;
        shortsPerPayload = 0;
    }

    // every payload decodes to shortsPerPayload big-endian shorts: they are decoded once, here, instead of on every
    // lookup, and the guide - needed only to walk the payloads - is not kept
    protected PayloadsDAWG(InputStream stream, int shortsPerPayload) throws IOException {
        super(stream);
        final Guide loadedGuide = new Guide(input);
        final RecordsBuilder builder = new RecordsBuilder(dict, loadedGuide, shortsPerPayload);
        // an empty guide comes with a DAWG that holds no key at all (uk prediction-suffixes-1..3.dawg): nothing to decode,
        // and every lookup misses on its first char
        if (loadedGuide.size() > 0) {
            builder.build();
        }
        guide = null;
        recordsAt = builder.recordsAt;
        records = builder.records;
        this.shortsPerPayload = shortsPerPayload;
    }

    protected List<Payload> valueForIndex(int index, String key) throws IOException {
        if (recordsAt != null) {
            return decodedAt(index, key, this::toPayload);
        }
        List<Payload> values = new ArrayList<Payload>();

        Completer completer = new Completer(dict, guide);

        int i = 0;
        completer.start(index);
        while (completer.next()) {
            values.add(new Payload(key, decodeValue(completer.getKey())));
        }

        return values;
    }

    // java.util.Base64 instead of commons-codec: Base64.decodeBase64() builds a codec and an ~8 KB buffer on every call -
    // 8,336 bytes (1.11) / 8,367 bytes (1.23.0) allocated per 9-byte payload vs 24 bytes here. Decoding a word reads
    // several payloads; in MorphAnalyzer.parse() that was 84% of all allocated bytes and a third of the CPU.
    // A payload, as the Completer reassembles it from the DAWG's transition labels, is base64 text followed by '\n' (0x0a),
    // e.g. "AAgAAA==\n": the Python DAWG builder stores word + 0x01 + b2a_base64(value), and b2a_base64 appends a newline.
    // The file holds no contiguous payload text - each key byte is the low byte of one little-endian int32 unit.
    // commons-codec skips non-alphabet bytes, and so does the MIME decoder - the basic decoder would reject the '\n'
    // ('incorrect ending byte at 8')
    protected static byte[] decodeValue(byte[] value) {
        return Base64.getMimeDecoder().decode(value);
    }

    public List<Payload> similarItems(String key) throws IOException {
        return similarItems(key, null);
    }

    public List<Payload> similarItems(String key, @Nullable Map<Character,String> replaceChars)
        throws IOException
    {
        return similarItems(key, replaceChars, "", Dict.ROOT, this::valueForIndex);
    }

    // makes one value of the decoded payload at records[offset .. offset + shortsPerPayload)
    @FunctionalInterface
    protected interface RecordReader<T> {
        T read(String key, short[] records, int offset);
    }

    // what similarItems() finds - for key and for the variants replaceChars allows, in the same order - but read
    // straight from the payloads decoded at load: no payload walk, no base64, no Payload per lookup. Only for a DAWG
    // constructed with the payload width
    protected <T> List<T> similarRecords(String key, @Nullable Map<Character,String> replaceChars, RecordReader<T> reader)
        throws IOException
    {
        return similarItems(key, replaceChars, "", Dict.ROOT, (index, foundKey) -> decodedAt(index, foundKey, reader));
    }

    @FunctionalInterface
    private interface ValuesAt<T> {
        List<T> values(int index, String key) throws IOException;
    }

    private <T> List<T> similarItems(String key,
                                     @Nullable Map<Character,String> replaceChars,
                                     String prefix,
                                     int index,
                                     ValuesAt<T> valuesAt)
        throws IOException
    {
        List<T> items = new ArrayList<T>();
        int keyLength = key.length();
        int prefixLength = prefix.length();

        for (int i = prefixLength; i < keyLength; i++) {
            char c = key.charAt(i);

            if (replaceChars != null) {
                String replaces = replaceChars.get(c);
                if (replaces != null) {
                    int replacesLength = replaces.length();
                    for (int j = 0; j < replacesLength; j++) {
                        char r = replaces.charAt(j);
                        int nextIndex = dict.followChar(r, index);
                        if (nextIndex != Dict.MISSING) {
                            String nextPrefix = prefix + key.substring(prefixLength, i) + r;
                            items.addAll(similarItems(key, replaceChars, nextPrefix, nextIndex, valuesAt));
                        }
                    }
                }
            }

            // the UTF-8 bytes of one char - the bytes Character.toString(c).getBytes(UTF_8) gives - followed without
            // allocating a String and a byte[] for every char of every looked-up word
            index = dict.followChar(c, index);
            if (index == Dict.MISSING) {
                return items;
            }
        }

        if (index == Dict.MISSING) {
            return items;
        }

        index = dict.followByte(PAYLOAD_SEPARATOR, index);
        if (index == Dict.MISSING) {
            return items;
        }

        return valuesAt.values(index, prefix + key.substring(prefixLength));
    }

    // the decoded payloads of the node index reached by 'key 0x01'
    private <T> List<T> decodedAt(int index, String key, RecordReader<T> reader) {
        if (recordsAt == null || records == null) {
            throw new IllegalStateException("payloads were not decoded at load: construct with the payload width");
        }
        final int at = recordsAt[index];
        if (at < 0) {
            throw new IllegalStateException("no decoded payloads for node " + index + " of key '" + key + "'");
        }
        final int count = records[at];
        final List<T> values = new ArrayList<>(count);
        for (int i = 0, offset = at + 1; i < count; i++, offset += shortsPerPayload) {
            values.add(reader.read(key, records, offset));
        }
        return values;
    }

    // the bytes decodeValue() gave for the payload, back from its shorts
    private Payload toPayload(String key, short[] records, int offset) {
        final byte[] value = new byte[shortsPerPayload * 2];
        for (int i = 0; i < shortsPerPayload; i++) {
            final short s = records[offset + i];
            value[i * 2] = (byte) (s >> 8);
            value[i * 2 + 1] = (byte) s;
        }
        return new Payload(key, value);
    }

    // Walks the key part of the DAWG once - each node once, however many keys share it - and, below every node reached
    // by 'key 0x01', decodes the payloads in the order the Completer returns them: a node's own payload first, then its
    // children in guide order
    private static final class RecordsBuilder {
        private final Dict dict;
        private final Guide guide;
        private final int shortsPerPayload;
        private static final int NOT_REACHED = -1;
        private static final int COUNTED = -2;

        private final boolean[] walked;
        private byte[] payload = new byte[16];

        final int[] recordsAt;
        // allocated by build() at the exact size a counting walk gives; empty for a DAWG that holds no key
        short[] records = new short[0];
        int size;

        RecordsBuilder(Dict dict, Guide guide, int shortsPerPayload) {
            this.dict = dict;
            this.guide = guide;
            this.shortsPerPayload = shortsPerPayload;
            this.walked = new boolean[dict.size()];
            this.recordsAt = new int[dict.size()];
            Arrays.fill(recordsAt, NOT_REACHED);
        }

        // two walks over the keys: the first counts the shorts the records take - a payload count and the payloads of
        // every distinct node reached by 'key 0x01' - so records is allocated once, at its final size, instead of growing
        // from a guess and being trimmed (ru words.dawg: 713,296 shorts, ru prediction-suffixes-0.dawg: 664,126);
        // the second decodes
        void build() {
            final int shorts = countKeys(Dict.ROOT);
            records = new short[shorts];
            Arrays.fill(walked, false);
            walkKeys(Dict.ROOT);
            if (size != records.length) {
                throw new IllegalStateException("counted " + records.length + " shorts of records, decoded " + size);
            }
        }

        // the shorts the records of the keys below index take; a payload node, once counted, is marked COUNTED - still
        // negative, so walkKeys() decodes it
        private int countKeys(int index) {
            walked[index] = true;
            int shorts = 0;
            for (byte label = guide.child(index); label != 0; ) {
                final int next = follow(label, index);
                if (label == PAYLOAD_SEPARATOR) {
                    if (recordsAt[next] == NOT_REACHED) {
                        recordsAt[next] = COUNTED;
                        shorts += 1 + payloadsCount(next) * shortsPerPayload;
                    }
                }
                else if (!walked[next]) {
                    shorts += countKeys(next);
                }
                label = guide.sibling(next);
            }
            return shorts;
        }

        // how many payloads payloadsBelow() finds below index
        private int payloadsCount(int index) {
            int count = dict.hasValue(index) ? 1 : 0;
            for (byte label = guide.child(index); label != 0; ) {
                final int next = follow(label, index);
                count += payloadsCount(next);
                label = guide.sibling(next);
            }
            return count;
        }

        void walkKeys(int index) {
            walked[index] = true;
            for (byte label = guide.child(index); label != 0; ) {
                final int next = follow(label, index);
                if (label == PAYLOAD_SEPARATOR) {
                    if (recordsAt[next] < 0) {
                        collectPayloads(next);
                    }
                }
                else if (!walked[next]) {
                    walkKeys(next);
                }
                label = guide.sibling(next);
            }
        }

        private void collectPayloads(int separatorNode) {
            final int countAt = size;
            ensureCapacity(1);
            size++;
            payloadsBelow(separatorNode, 0);
            final int count = (size - countAt - 1) / shortsPerPayload;
            if (count > Short.MAX_VALUE) {
                throw new IllegalStateException(count + " payloads below node " + separatorNode);
            }
            records[countAt] = (short) count;
            recordsAt[separatorNode] = countAt;
        }

        private void payloadsBelow(int index, int length) {
            if (dict.hasValue(index)) {
                add(decodeValue(Arrays.copyOf(payload, length)));
            }
            for (byte label = guide.child(index); label != 0; ) {
                final int next = follow(label, index);
                if (length == payload.length) {
                    payload = Arrays.copyOf(payload, length * 2);
                }
                payload[length] = label;
                payloadsBelow(next, length + 1);
                label = guide.sibling(next);
            }
        }

        private void add(byte[] value) {
            if (value.length != shortsPerPayload * 2) {
                throw new IllegalStateException("a payload of " + value.length + " bytes, expected " + shortsPerPayload * 2);
            }
            ensureCapacity(shortsPerPayload);
            for (int i = 0; i < value.length; i += 2) {
                records[size++] = (short) (((value[i] & 0xFF) << 8) | (value[i + 1] & 0xFF));
            }
        }

        private int follow(byte label, int index) {
            final int next = dict.followByte(label, index);
            if (next == Dict.MISSING) {
                throw new IllegalStateException("guide label " + (label & 0xFF) + " of node " + index + " is not a transition");
            }
            return next;
        }

        private void ensureCapacity(int more) {
            if (size + more > records.length) {
                records = Arrays.copyOf(records, Math.max(records.length * 2, size + more));
            }
        }
    }

    private class Guide {
        private byte[] units;

        public Guide(DataInput input) throws IOException {
            int baseSize = input.readInt();

            int size = baseSize * 2;
            units = new byte[size];
            for (int i = 0; i < size; i++) {
                units[i] = input.readByte();
            }
        }

        public byte child(int index) {
            return units[index * 2];
        }

        public byte sibling(int index) {
            return units[index * 2 + 1];
        }

        public int size() {
            return units.length;
        }
    };

    private class Completer {
        private Dict dict;
        private Guide guide;

        private byte[] key;
        private int keyLength;
        // an int[] instead of ArrayList<Integer>: every DAWG index above 127 was boxed into a new Integer on push
        private int[] indexStack;
        private int indexStackSize;
        private int lastIndex;

        private static final int INITIAL_KEY_LENGTH = 9;

        public Completer(Dict dict, Guide guide) {
            this.dict = dict;
            this.guide = guide;
        }

        public void start(int index) {
            key = new byte[INITIAL_KEY_LENGTH];
            keyLength = 0;
            indexStack = new int[INITIAL_KEY_LENGTH + 1];
            indexStackSize = 0;
            pushIndex(index);
            lastIndex = 0;
        }

        private void pushIndex(int index) {
            if (indexStackSize == indexStack.length) {
                indexStack = Arrays.copyOf(indexStack, indexStackSize * 2);
            }
            indexStack[indexStackSize++] = index;
        }

        public boolean next() {
            int index = indexStack[indexStackSize - 1];

            if (lastIndex != 0) {
                byte childLabel = guide.child(index);

                if (childLabel != 0) {
                    index = follow(childLabel, index);
                    if (index == Dict.MISSING) {
                        return false;
                    }
                }
                else {
                    while (true) {
                        byte siblingLabel = guide.sibling(index);

                        if (keyLength > 0) {
                            keyLength--;
                        }

                        indexStackSize--;
                        if (indexStackSize == 0) {
                            return false;
                        }

                        index = indexStack[indexStackSize - 1];
                        if (siblingLabel != 0) {
                            index = follow(siblingLabel, index);
                            if (index == Dict.MISSING) {
                                return false;
                            }

                            break;
                        }
                    }
                }
            }

            return findTerminal(index);
        }

        public byte[] getKey() {
            byte[] newKey = new byte[keyLength];
            System.arraycopy(key, 0, newKey, 0, keyLength);
            return newKey;
        }

        private int follow(byte label, int index) {
            int nextIndex = dict.followByte(label, index);
            if (nextIndex == Dict.MISSING) {
                return Dict.MISSING;
            }

            addLabel(label);
            pushIndex(nextIndex);
            return nextIndex;
        }

        private boolean findTerminal(int index) {
            while (!dict.hasValue(index)) {
                byte label = guide.child(index);

                index = dict.followByte(label, index);
                if (index == Dict.MISSING) {
                    return false;
                }

                addLabel(label);
                pushIndex(index);
            }

            lastIndex = index;
            return true;
        }

        private void addLabel(byte label) {
            if (keyLength == key.length) {
                byte[] newKey = new byte[key.length * 2];
                System.arraycopy(key, 0, newKey, 0, key.length);
                key = newKey;
            }

            key[keyLength] = label;
            keyLength++;
        }
    };

    public static class Payload {
        public final String key;
        public final byte[] value;

        public Payload(String key, byte[] value) {
            this.key = key;
            this.value = value;
        }
    };
}

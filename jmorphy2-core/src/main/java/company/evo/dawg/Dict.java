package company.evo.dawg;

import java.io.DataInput;
import java.io.IOException;


class Dict {
    public static final int ROOT = 0;
    public static final int MISSING = -1;

    private int[] units;

    public Dict(DataInput input) throws IOException {
        int size = input.readInt();
        units = new int[size];
        for (int i = 0; i < size; i++) {
            units[i] = input.readInt();
        }
    }

    // the number of units - every node, and every leaf holding a value, is one unit
    int size() {
        return units.length;
    }

    public boolean contains(byte[] key) {
        int index = followBytes(key);
        if (index == MISSING) {
            return false;
        }

        return hasValue(index);
    }

    public int find(byte[] key) {
        int index = followBytes(key);
        if (index == MISSING) {
            return MISSING;
        }
        if (!hasValue(index)) {
            return MISSING;
        }
        return value(index);
    }

    public int followBytes(byte[] key) {
        return followBytes(key, ROOT);
    }

    public int followBytes(byte[] key, int index) {
        for (int i = 0; i < key.length; i++) {
            index = followByte(key[i], index);
            if (index == MISSING) {
                return MISSING;
            }
        }

        return index;
    }

    // follows the UTF-8 bytes of s - exactly the bytes s.getBytes(UTF_8) gives: a surrogate pair as one 4-byte
    // sequence, a lone surrogate as '?' - without allocating them
    public int followString(String s, int index) {
        final int length = s.length();
        for (int i = 0; i < length; i++) {
            final char c = s.charAt(i);
            if (Character.isHighSurrogate(c) && i + 1 < length && Character.isLowSurrogate(s.charAt(i + 1))) {
                index = followCodePoint(Character.toCodePoint(c, s.charAt(i + 1)), index);
                i++;
            }
            else {
                index = followChar(c, index);
            }
            if (index == MISSING) {
                return MISSING;
            }
        }
        return index;
    }

    // one char, as String.valueOf(c).getBytes(UTF_8) encodes it: a lone surrogate is '?'
    public int followChar(char c, int index) {
        return Character.isSurrogate(c) ? followByte((byte) '?', index) : followCodePoint(c, index);
    }

    private int followCodePoint(int cp, int index) {
        if (cp < 0x80) {
            return followByte((byte) cp, index);
        }
        if (cp < 0x800) {
            index = followByte((byte) (0xC0 | (cp >> 6)), index);
        }
        else {
            if (cp < 0x10000) {
                index = followByte((byte) (0xE0 | (cp >> 12)), index);
            }
            else {
                index = followByte((byte) (0xF0 | (cp >> 18)), index);
                if (index == MISSING) {
                    return MISSING;
                }
                index = followByte((byte) (0x80 | ((cp >> 12) & 0x3F)), index);
            }
            if (index == MISSING) {
                return MISSING;
            }
            index = followByte((byte) (0x80 | ((cp >> 6) & 0x3F)), index);
        }
        if (index == MISSING) {
            return MISSING;
        }
        return followByte((byte) (0x80 | (cp & 0x3F)), index);
    }

    public int followByte(byte c, int index) {
        int o = Units.offset(units[index]);
        int nextIndex = (index ^ o ^ (c & 0xFF)) & Units.PRECISION_MASK;

        if (Units.label(units[nextIndex]) != (c & 0xFF)) {
            return MISSING;
        }

        return nextIndex;
    }

    public boolean hasValue(int index) {
        return Units.hasLeaf(units[index]);
    }

    public int value(int index) {
        int o = Units.offset(units[index]);
        int valueIndex = (index ^ o) & Units.PRECISION_MASK;
        return Units.value(units[valueIndex]);
    }

    static class Units {
        public static final int PRECISION_MASK = 0xFFFFFFFF;

        public static final int HAS_LEAF_BIT = 1 << 8;
        public static final int EXTENSION_BIT = 1 << 9;
        public static final int OFFSET_MAX = 1 << 21;
        public static final int IS_LEAF_BIT = 1 << 31;

        public static int value(int base) {
            return base & ~IS_LEAF_BIT & PRECISION_MASK;
        }

        public static int offset(int base) {
            return ((base >> 10) << ((base & EXTENSION_BIT) >> 6)) & PRECISION_MASK;
        }

        public static int label(int base) {
            return base & (IS_LEAF_BIT | 0xFF) & PRECISION_MASK;
        }

        public static boolean hasLeaf(int base) {
            return (base & HAS_LEAF_BIT & PRECISION_MASK) != 0;
        }
    };
}

package company.evo.jmorphy2;

import java.io.ByteArrayInputStream;
import java.io.DataInput;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import company.evo.dawg.PayloadsDAWG;


public class SuffixesDAWG extends PayloadsDAWG {
    public SuffixesDAWG(InputStream stream) throws IOException {
        // a payload is (count, paradigmId, idx), 3 big-endian shorts: all of them are decoded once, here
        super(stream, 3);
    }

    protected static SuffixForm decodePayload(Payload payload) throws IOException {
        DataInput stream = new DataInputStream(new ByteArrayInputStream(payload.value));
        short count = stream.readShort();
        short paradigmId = stream.readShort();
        short idx = stream.readShort();
        return new SuffixForm(payload.key, count, paradigmId, idx);
    }

    public List<SuffixForm> similarSuffixes(String word, Map<Character,String> replaceChars)
        throws IOException
    {
        // straight from the payloads decoded at load - no payload walk, base64 decoding or streams per lookup
        return similarRecords(word, replaceChars,
            (key, records, at) -> new SuffixForm(key, records[at], records[at + 1], records[at + 2]));
    }

    public static class SuffixForm {
        public final String word;
        public final short count;
        public final short paradigmId;
        public final short idx;

        public SuffixForm(String word, short count, short paradigmId, short idx) {
            this.count = count;
            this.word = word;
            this.paradigmId = paradigmId;
            this.idx = idx;
        }

        @Override
        public boolean equals(Object obj) {
            if (getClass() != obj.getClass()) {
                return false;
            }

            SuffixForm other = (SuffixForm) obj;
            return word.equals(other.word)
                && count == other.count
                && paradigmId == other.paradigmId
                && idx == other.idx;
        }
    };
}

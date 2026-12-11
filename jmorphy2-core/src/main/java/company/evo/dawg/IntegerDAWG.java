package company.evo.dawg;

import org.jspecify.annotations.Nullable;

import java.io.InputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;


public class IntegerDAWG extends DAWG {
    public IntegerDAWG(InputStream stream) throws IOException {
        super(stream);
    }

    public @Nullable Integer get(String key) throws IOException {
        return get(key, null);
    }

    public @Nullable Integer get(String key, @Nullable Integer defaultValue) throws IOException {
        int res = dict.find(key.getBytes(StandardCharsets.UTF_8));
        if (res == Dict.MISSING) {
            return defaultValue;
        }
        return res;
    }

    // the value of the key prefix + separator + suffix, followed char by char: no key String, no UTF-8 byte[] and no
    // Integer boxing per lookup - ProbabilityEstimator looks up "word:tag" for every candidate parse of every word
    public int getInt(String prefix, char separator, String suffix, int defaultValue) {
        int index = dict.followString(prefix, Dict.ROOT);
        if (index != Dict.MISSING) {
            index = dict.followChar(separator, index);
        }
        if (index != Dict.MISSING) {
            index = dict.followString(suffix, index);
        }
        if (index == Dict.MISSING || !dict.hasValue(index)) {
            return defaultValue;
        }
        return dict.value(index);
    }
}

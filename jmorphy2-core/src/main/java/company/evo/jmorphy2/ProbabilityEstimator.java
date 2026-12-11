package company.evo.jmorphy2;

import java.io.InputStream;
import java.io.IOException;

import company.evo.dawg.IntegerDAWG;


public class ProbabilityEstimator {
    public static final String PROBABILITY_FILENAME = "p_t_given_w.intdawg";
    public static final String KEY_FORMAT = "%s:%s";
    public static final float MULTIPLIER = 1000000f;

    private IntegerDAWG dict;

    public ProbabilityEstimator(FileLoader loader) throws IOException {
        try (InputStream stream = loader.newStream(PROBABILITY_FILENAME)) {
            dict = new IntegerDAWG(stream);
        }
    }

    public float getProbability(String word, Tag tag) throws IOException {
        // the key KEY_FORMAT "%s:%s" is followed in the DAWG part by part - String.format parsed the format, built the
        // key and its UTF-8 bytes and boxed the value, for every candidate of every word
        return dict.getInt(word, ':', tag.toString(), 0) / MULTIPLIER;
    }
}

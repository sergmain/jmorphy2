package company.evo.jmorphy2.lucene;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.analysis.tokenattributes.PositionIncrementAttribute;

import company.evo.jmorphy2.MorphAnalyzer;
import company.evo.jmorphy2.Jmorphy2TestsHelpers;

import static org.junit.jupiter.api.Assertions.assertEquals;


public class BaseFilterTestCase {
    // one analyzer for all filter tests: everything it holds is read-only once built
    protected static MorphAnalyzer morph = null;

    protected static synchronized void init() throws IOException {
        if (morph == null) {
            morph = Jmorphy2TestsHelpers.newMorphAnalyzer("ru");
        }
    }

    // the terms and position increments the analyzer produces for the input - what lucene-test-framework's
    // BaseTokenStreamTestCase.assertAnalyzesTo(analyzer, input, output, posIncrements) compared. Its extra checks
    // (randomized consistency runs, reset/close contract) need RandomizedRunner, which is a JUnit 4 runner
    protected static void assertAnalyzesTo(Analyzer analyzer, String input, String[] output, int[] posIncrements)
        throws IOException
    {
        List<String> terms = new ArrayList<>();
        List<Integer> increments = new ArrayList<>();
        try (TokenStream stream = analyzer.tokenStream("field", input)) {
            CharTermAttribute term = stream.addAttribute(CharTermAttribute.class);
            PositionIncrementAttribute increment = stream.addAttribute(PositionIncrementAttribute.class);
            stream.reset();
            while (stream.incrementToken()) {
                terms.add(term.toString());
                increments.add(increment.getPositionIncrement());
            }
            stream.end();
        }
        assertEquals(Arrays.asList(output), terms, "terms of '" + input + "'");
        assertEquals(Arrays.stream(posIncrements).boxed().toList(), increments, "position increments of '" + input + "'");
    }
}

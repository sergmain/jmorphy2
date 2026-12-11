package company.evo.jmorphy2.nlp;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.util.List;

import java.util.ArrayList;
import java.util.Arrays;

import company.evo.jmorphy2.MorphAnalyzer;
import company.evo.jmorphy2.Jmorphy2TestsHelpers;


@Execution(ExecutionMode.CONCURRENT)
public class SimpleTaggerTest {
    private static MorphAnalyzer morph;
    private static SimpleTagger tagger;

    private static final String TAGGER_RULES_RESOURCE = "/tagger_rules.txt";

    @BeforeAll
    public static void setUp() throws IOException {
        morph = Jmorphy2TestsHelpers.newMorphAnalyzer("ru");
        tagger = new SimpleTagger(morph,
                                  new Ruleset(SimpleTaggerTest.class.getResourceAsStream(TAGGER_RULES_RESOURCE)));
    }

    @Test
    public void testTagger() throws IOException {
        assertSents(
                Arrays.asList(
                        "(TOP (ADJF,accs,inan,plur женские) (NOUN,inan,masc,nomn,plur сапоги))",
                        "(TOP (ADJF,accs,inan,plur женские) (NOUN,accs,inan,masc,plur сапоги))",
                        "(TOP (ADJF,nomn,plur женские) (NOUN,inan,masc,nomn,plur сапоги))",
                        "(TOP (ADJF,nomn,plur женские) (NOUN,accs,inan,masc,plur сапоги))"
                ),
                tagger.tagAll(new String[]{"женские", "сапоги"})
        );
        assertSents(
                Arrays.asList(
                        "(TOP (ADJF,accs,inan,plur женские) (NOUN,inan,masc,nomn,plur сапоги) (PREP на) (NOUN,accs,femn,inan,sing зиму))",
                        "(TOP (ADJF,accs,inan,plur женские) (NOUN,accs,inan,masc,plur сапоги) (PREP на) (NOUN,accs,femn,inan,sing зиму))",
                        "(TOP (ADJF,nomn,plur женские) (NOUN,inan,masc,nomn,plur сапоги) (PREP на) (NOUN,accs,femn,inan,sing зиму))",
                        "(TOP (ADJF,nomn,plur женские) (NOUN,accs,inan,masc,plur сапоги) (PREP на) (NOUN,accs,femn,inan,sing зиму))"
                ),
                tagger.tagAll(new String[]{"женские", "сапоги", "на", "зиму"})
        );
        assertSents(Arrays.asList("(TOP (NOUN,inan,masc,nomn,sing чехол) (PREP для) (LATN iphone) (LATN 4s))",
                                       "(TOP (NOUN,accs,inan,masc,sing чехол) (PREP для) (LATN iphone) (LATN 4s))"),
                    tagger.tagAll(new String[]{"чехол", "для", "iphone", "4s"}));
        // FIXME
        // assertSents(Lists.newArrayList("(TOP (NOUN,anim,masc,nomn,sing шуруповерт) (LATN Bosch))"),
        //             tagger.tagAll(new String[]{"шуруповерт", "Bosch"}));
    }

    private void assertSents(List<String> expected, List<Node.Top> sents) {
        List<String> stringSents = new ArrayList<>();
        for (Node sent : sents) {
            stringSents.add(sent.toString());
        }
        assertEquals(expected, stringSents);
    }
}

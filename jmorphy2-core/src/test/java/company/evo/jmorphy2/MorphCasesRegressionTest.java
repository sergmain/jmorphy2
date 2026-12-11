package company.evo.jmorphy2;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// The morphology a downstream application depends on, pinned so that a jmorphy2 change cannot silently change its results.
// The readable tests state the application's expectations through the jmorphy2 API. test_vocabulary_sameAsRelease_0_4_0
// compares every parse - and every parse's lexeme, which is what inflect() filters - of every word of the application's
// tests with what jmorphy2 0.4.0 produced (src/test/resources/company/evo/jmorphy2/morph-cases-0.4.0.tsv)
@Execution(ExecutionMode.CONCURRENT)
public class MorphCasesRegressionTest {
    private static final String CASES_RESOURCE = "/company/evo/jmorphy2/morph-cases-0.4.0.tsv";

    // one analyzer for the class, built the way the application builds it: cacheSize(0), ResourceFileLoader;
    // everything it holds is read-only once built, so concurrent parse() calls are safe
    private static MorphAnalyzer morph;

    @BeforeAll
    public static void setUp() throws IOException {
        morph = Jmorphy2TestsHelpers.newMorphAnalyzer("ru");
    }

    @Test
    public void test_vocabulary_sameAsRelease_0_4_0() throws IOException {
        final Map<String, List<String>> expected = readCases();
        assertEquals(328, expected.size(), "words in " + CASES_RESOURCE);

        final List<String> mismatches = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : expected.entrySet()) {
            final List<String> actual = caseLines(e.getKey());
            if (!actual.equals(e.getValue())) {
                mismatches.add(e.getKey() + "\n  expected: " + e.getValue() + "\n  actual:   " + actual);
            }
        }
        assertTrue(mismatches.isEmpty(), mismatches.size() + " of " + expected.size() + " words differ from jmorphy2 0.4.0, first ones:\n"
            + String.join("\n", mismatches.subList(0, Math.min(10, mismatches.size()))));
    }

    @Test
    public void test_grammemes_resolvedAtStartup() {
        // the application looks these up once, when it starts; a null one breaks every later call
        for (String value : List.of("NOUN", "PRTF", "ADJF", "ADVB", "sing", "plur", "neut", "nomn", "gent", "datv", "accs",
                                    "ablt", "loct", "anim", "inan", "masc", "femn", "Patr")) {
            assertNotNull(morph.getGrammeme(value), value);
        }
    }

    @Test
    public void test_normalForm_ofBestParse() throws IOException {
        assertEquals("редакция", bestParse("редакции").normalForm);
        assertEquals("пушка", bestParse("пушка").normalForm);
        assertEquals("постановление", bestParse("постановлений").normalForm);
        assertEquals("пар", bestParse("пар").normalForm);
        assertEquals("пара", bestParse("пары").normalForm);
    }

    @Test
    public void test_parse_lowerScoredReadingFollowsTheBestOne() throws IOException {
        // 'пушка' is also a form of 'пушок', which must stay behind 'пушка'
        final List<ParsedWord> parseds = morph.parse("пушка");
        assertEquals(List.of("пушка", "пушок"), parseds.stream().map(p -> p.normalForm).toList());
        assertTrue(parseds.get(0).score > parseds.get(1).score);
    }

    @Test
    public void test_parse_correctedWordIsNoun() throws IOException {
        // the application turns 'объем' into 'объём' before parsing, because the dictionary knows 'объем' only as a verb form
        assertTrue(morph.parse("объём").stream().anyMatch(p -> p.tag.getGrammemeValues().contains("NOUN")));
        assertTrue(morph.parse("объем").stream().noneMatch(p -> p.tag.getGrammemeValues().contains("NOUN")));
    }

    @Test
    public void test_patronymicGender() throws IOException {
        // the gender of a NOUN parse tagged Patr
        assertEquals("masc", patronymicGender("Алановича"));
        assertEquals("masc", patronymicGender("Борисовича"));
        assertEquals("femn", patronymicGender("Анатольевну"));
    }

    @Test
    public void test_parse_goduIsTheLocativeOfGod() throws IOException {
        // the application special-cases 'год' found as 'году' ('в очередном финансовом году')
        final ParsedWord best = morph.parse("году").getFirst();
        assertEquals("год", best.normalForm);
        assertEquals("году", best.foundWord);
        assertTrue(best.tag.contains("loc2"));
    }

    @Test
    public void test_inflect_noun() throws IOException {
        final ParsedWord treasury = firstWithPos("казначейство", "NOUN");
        assertEquals("казначейства", inflected(treasury, "sing", "gent"));
        assertEquals("казначейству", inflected(treasury, "sing", "datv"));
        assertEquals("казначейством", inflected(treasury, "sing", "ablt"));
        assertEquals("казначействе", inflected(treasury, "sing", "loct"));
        assertEquals("казначейства", inflected(treasury, "plur", "nomn"));
        assertEquals("казначейств", inflected(treasury, "plur", "gent"));
        assertEquals("казначействам", inflected(treasury, "plur", "datv"));
        assertEquals("казначействами", inflected(treasury, "plur", "ablt"));
        assertEquals("казначействах", inflected(treasury, "plur", "loct"));

        final ParsedWord person = firstWithPos("лицо", "NOUN");
        assertEquals("лица", inflected(person, "sing", "gent"));
        assertEquals("лицу", inflected(person, "sing", "datv"));
        assertEquals("лицом", inflected(person, "sing", "ablt"));
        assertEquals("лице", inflected(person, "sing", "loct"));
        assertEquals("лица", inflected(person, "plur", "nomn"));
        assertEquals("лиц", inflected(person, "plur", "gent"));
        assertEquals("лицам", inflected(person, "plur", "datv"));
        assertEquals("лицами", inflected(person, "plur", "ablt"));
        assertEquals("лицах", inflected(person, "plur", "loct"));
    }

    @Test
    public void test_inflect_adjective() throws IOException {
        final ParsedWord legal = firstWithPos("юридический", "ADJF");
        assertEquals("юридическое", inflected(legal, "neut", "sing", "nomn"));
        assertEquals("юридического", inflected(legal, "neut", "sing", "gent"));
        assertEquals("юридической", inflected(legal, "femn", "sing", "gent"));
        assertEquals("юридические", inflected(legal, "plur", "nomn"));
        assertEquals("юридических", inflected(legal, "plur", "gent"));
        assertEquals("юридическим", inflected(legal, "plur", "datv"));
        assertEquals("юридическими", inflected(legal, "plur", "ablt"));

        final ParsedWord student = firstWithPos("учащийся", "ADJF");
        assertEquals("учащегося", inflected(student, "masc", "sing", "gent"));
        assertEquals("учащемуся", inflected(student, "masc", "sing", "datv"));
        assertEquals("учащимся", inflected(student, "masc", "sing", "ablt"));
        assertEquals("учащемся", inflected(student, "masc", "sing", "loct"));
        assertEquals("учащиеся", inflected(student, "plur", "nomn"));
        assertEquals("учащихся", inflected(student, "plur", "gent"));
        assertEquals("учащимися", inflected(student, "plur", "ablt"));
    }

    @Test
    public void test_numeral_normalForms() throws IOException {
        // the application turns the normal form of the best parse of every word into a number and stops at the first
        // word that is not a numeral ('раздела')
        final Map<String, String> expected = new LinkedHashMap<>();
        expected.put("сотого", "сотый");
        expected.put("семьдесят", "семьдесят");
        expected.put("второго", "второй");
        expected.put("двести", "двести");
        expected.put("шестнадцатого", "шестнадцатый");
        expected.put("двадцать", "двадцать");
        expected.put("седьмого", "седьмой");
        expected.put("триста", "триста");
        expected.put("четырнадцатого", "четырнадцатый");
        expected.put("четыресто", "четыресто");
        expected.put("тридцать", "тридцать");
        expected.put("семь", "семь");
        expected.put("первый", "первый");
        expected.put("третий", "третий");
        expected.put("пятое", "пятый");
        expected.put("первого", "первый");
        expected.put("пятого", "пятый");
        expected.put("сто", "сто");
        expected.put("шестого", "шестой");
        expected.put("первом", "первый");
        expected.put("раздела", "раздел");
        for (Map.Entry<String, String> e : expected.entrySet()) {
            assertEquals(e.getValue(), bestParse(e.getKey()).normalForm, e.getKey());
        }
    }

    // the application's choice among the parses: plural parses are dropped when a singular parse exists, then the highest
    // score wins - the first one on a tie, as Stream.max keeps it
    private static ParsedWord bestParse(String word) throws IOException {
        final Grammeme plur = morph.getGrammeme("plur");
        final Grammeme sing = morph.getGrammeme("sing");
        final List<ParsedWord> parseds = new ArrayList<>(morph.parse(word));
        final List<ParsedWord> plurals = parseds.stream().filter(p -> p.tag.contains(plur)).collect(Collectors.toList());
        if (!plurals.isEmpty() && parseds.stream().anyMatch(p -> p.tag.contains(sing))) {
            parseds.removeAll(plurals);
        }
        assertFalse(parseds.isEmpty(), word);
        ParsedWord best = parseds.getFirst();
        for (ParsedWord p : parseds) {
            if (p.score > best.score) {
                best = p;
            }
        }
        return best;
    }

    private static String patronymicGender(String word) throws IOException {
        final Grammeme noun = morph.getGrammeme("NOUN");
        final ParsedWord patronymic = morph.parse(word).stream()
            .filter(p -> noun.equals(p.tag.POS) && p.tag.contains("Patr"))
            .findFirst()
            .orElseThrow(() -> new AssertionError("no NOUN,Patr parse of " + word));
        assertNotNull(patronymic.tag.gender, word);
        return patronymic.tag.gender.key;
    }

    private static ParsedWord firstWithPos(String word, String pos) throws IOException {
        final Grammeme grammeme = morph.getGrammeme(pos);
        return morph.parse(word).stream()
            .filter(p -> grammeme.equals(p.tag.POS))
            .findFirst()
            .orElseThrow(() -> new AssertionError("no " + pos + " parse of " + word));
    }

    private static String inflected(ParsedWord parsed, String... grammemes) {
        final List<ParsedWord> forms = parsed.inflect(Arrays.stream(grammemes).map(morph::getGrammeme).toList());
        assertFalse(forms.isEmpty(), parsed.word + " " + Arrays.toString(grammemes));
        return forms.getFirst().word;
    }

    private static Map<String, List<String>> readCases() throws IOException {
        final Map<String, List<String>> cases = new LinkedHashMap<>();
        try (InputStream in = Objects.requireNonNull(MorphCasesRegressionTest.class.getResourceAsStream(CASES_RESOURCE), CASES_RESOURCE);
             BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                cases.computeIfAbsent(line.substring(0, line.indexOf('\t')), k -> new ArrayList<>()).add(line);
            }
        }
        return cases;
    }

    // one line per parse, in the format of morph-cases-0.4.0.tsv
    private static List<String> caseLines(String word) throws IOException {
        final List<ParsedWord> parseds = morph.parse(word);
        final List<String> lines = new ArrayList<>(parseds.size());
        for (int i = 0; i < parseds.size(); i++) {
            final ParsedWord p = parseds.get(i);
            final List<ParsedWord> lexeme = p.getLexeme();
            lines.add(String.join("\t", word, String.valueOf(i), p.word, p.tag.toString(), p.normalForm, p.foundWord,
                String.valueOf(p.score), String.valueOf(lexeme.size()), sha256(lexeme)));
        }
        return lines;
    }

    private static String sha256(List<ParsedWord> lexeme) {
        try {
            final MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (ParsedWord p : lexeme) {
                md.update((p.word + "\t" + p.tag + "\t" + p.normalForm + "\t" + p.foundWord + "\t" + p.score + "\n")
                    .getBytes(StandardCharsets.UTF_8));
            }
            return HexFormat.of().formatHex(md.digest());
        }
        catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

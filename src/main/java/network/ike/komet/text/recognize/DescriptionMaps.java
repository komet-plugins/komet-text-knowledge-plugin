/*
 * Copyright © 2026 Knowledge Graphlet / IKE Network
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package network.ike.komet.text.recognize;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.CharArraySet;
import org.apache.lucene.analysis.LowerCaseFilter;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.Tokenizer;
import org.apache.lucene.analysis.en.EnglishAnalyzer;
import org.apache.lucene.analysis.standard.StandardTokenizer;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.analysis.tokenattributes.OffsetAttribute;
import org.apache.lucene.analysis.tokenattributes.PositionIncrementAttribute;
import org.apache.lucene.analysis.tokenattributes.TypeAttribute;
import org.apache.lucene.util.IntsRefBuilder;
import org.apache.lucene.util.fst.FST;
import org.apache.lucene.util.fst.FSTCompiler;
import org.apache.lucene.util.fst.PositiveIntOutputs;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The knowledge base's descriptions compiled into two maps, from a wording's sequence of words to
 * the descriptions that have, or have had, that wording. Wordings whose case is not significant go
 * in a map matched with case folded; wordings whose case is significant go in a second map matched
 * as written. Wordings and text pass through the same tokenizer, so they are normalized alike.
 *
 * <p>The maps are the same for every view. They contain every wording they are given, whatever
 * the status, module or path of the version that carries it, and for each wording the description
 * it is a version of; nothing in them says which wording is current, since that is one view's
 * answer (ike-lab-documents topic {@code dev-view-free-index}). A {@link Recognizer} asks a
 * {@link ViewCheck} about each match.</p>
 *
 * <p>Two kinds of wording are left out, since they would match ordinary text wherever it uses
 * their words ({@link Omission}). A wording made only of function words, such as "and", "in" or
 * "is a", is left out unless its case is significant and it is written with a capital, as the
 * operator "AND" is, which prose does not write; the function words are Lucene's English stop
 * words. A wording made only of numbers, such as "1" or "+1", is left out always, since the
 * tokenizer drops the sign and it would match every such number; numbers are read with their units
 * by the typed spans. The wordings left out are kept, with the reason, for the report.</p>
 *
 * <p>Each map is a Lucene finite-state transducer over the words, as Lucene's synonym map is. It
 * is walked here and not by Lucene's {@code SynonymGraphFilter}, which keeps only the longest
 * wording that matches at a word: with every wording in the maps, a long name that is retired for
 * a reader would hide a shorter one that is current for that reader. A walk gives every wording
 * that matches at a word, and the choice among them is made after the view's check. The wordings
 * are sorted before they are added, so the same wordings always build the same maps.</p>
 */
public final class DescriptionMaps {

    /** The function words: a wording made only of these is left out unless written with a capital and case significant. */
    static final CharArraySet FUNCTION_WORDS = EnglishAnalyzer.ENGLISH_STOP_WORDS_SET;

    /** The type the standard tokenizer gives a word made of digits, with any decimal point or separator. */
    static final String NUMBER_TYPE = StandardTokenizer.TOKEN_TYPES[StandardTokenizer.NUM];

    /** What stands between the words of a wording in a map; the tokenizer makes no word that contains it. */
    static final char WORD_SEPARATOR = '\u0000';

    private final NameMap folded;
    private final NameMap caseSignificant;
    private final Statistics statistics;
    private final List<Omitted> omitted;
    private final List<Description> included;

    /**
     * What building the maps took and gave.
     *
     * @param descriptions    wordings offered to the maps
     * @param folded          wordings added to the map matched with case folded
     * @param caseSignificant wordings added to the map matched as written
     * @param skipped         wordings whose words analyze to nothing, such as punctuation alone
     * @param functionWords   wordings left out because they are made only of function words
     * @param numbers         wordings left out because they are made only of numbers
     * @param ramBytes        bytes the two maps take in memory
     * @param buildMillis     milliseconds taken to build both maps
     */
    public record Statistics(int descriptions, int folded, int caseSignificant, int skipped, int functionWords,
                             int numbers, long ramBytes, long buildMillis) {
    }

    /**
     * A word of a text as a map is walked over it.
     *
     * @param start   the offset of its first character
     * @param end     the offset just past its last character
     * @param term    the word as the analyzer gives it
     * @param follows whether it comes directly after the word before it, with no word left out between
     */
    record Token(int start, int end, String term, boolean follows) {
    }

    /**
     * A wording found in a text.
     *
     * @param first the index of the first word matched
     * @param last  the index of the last word matched
     * @param key   the wording, as the map numbers it
     */
    record Match(int first, int last, int key) {
    }

    /**
     * One map: a transducer from a wording's words to the wording's number, and for each number
     * the descriptions that have or have had the wording.
     */
    static final class NameMap {

        private final FST<Long> fst;
        private final int[] starts;
        private final long[] descriptions;

        private NameMap(FST<Long> fst, int[] starts, long[] descriptions) {
            this.fst = fst;
            this.starts = starts;
            this.descriptions = descriptions;
        }

        /**
         * Every wording that matches in a text, at every word: all of them, and not the longest alone.
         *
         * @param tokens the text's words, in order
         * @return the matches, by first word and at one first word the shortest first
         * @throws IOException if the transducer cannot be read
         */
        List<Match> matches(List<Token> tokens) throws IOException {
            if (fst == null) {
                return List.of();
            }
            List<Match> found = new ArrayList<>();
            FST.BytesReader reader = fst.getBytesReader();
            FST.Arc<Long> arc = new FST.Arc<>();
            for (int first = 0; first < tokens.size(); first++) {
                fst.getFirstArc(arc);
                long output = 0L;
                for (int last = first; last < tokens.size(); last++) {
                    Token token = tokens.get(last);
                    if (last > first) {
                        if (!token.follows() || fst.findTargetArc(WORD_SEPARATOR, arc, arc, reader) == null) {
                            break;
                        }
                        output += arc.output();
                    }
                    long walked = walk(token.term(), arc, reader);
                    if (walked < 0) {
                        break;
                    }
                    output += walked;
                    if (arc.isFinal()) {
                        found.add(new Match(first, last, (int) (output + arc.nextFinalOutput()) - 1));
                    }
                }
            }
            return found;
        }

        /**
         * The number of a wording, by its words.
         *
         * @param words the wording's words, as the map's analyzer gives them
         * @return the wording's number, or a negative number when the map does not contain it
         * @throws IOException if the transducer cannot be read
         */
        int key(List<String> words) throws IOException {
            if (fst == null || words.isEmpty()) {
                return -1;
            }
            FST.BytesReader reader = fst.getBytesReader();
            FST.Arc<Long> arc = new FST.Arc<>();
            fst.getFirstArc(arc);
            long output = 0L;
            for (int i = 0; i < words.size(); i++) {
                if (i > 0) {
                    if (fst.findTargetArc(WORD_SEPARATOR, arc, arc, reader) == null) {
                        return -1;
                    }
                    output += arc.output();
                }
                long walked = walk(words.get(i), arc, reader);
                if (walked < 0) {
                    return -1;
                }
                output += walked;
            }
            return arc.isFinal() ? (int) (output + arc.nextFinalOutput()) - 1 : -1;
        }

        /**
         * The descriptions that have or have had a wording.
         *
         * @param key the wording's number
         * @return the descriptions' nids, in ascending order
         */
        long[] descriptions(int key) {
            long[] nids = new long[starts[key + 1] - starts[key]];
            System.arraycopy(descriptions, starts[key], nids, 0, nids.length);
            return nids;
        }

        long ramBytes() {
            return (fst == null ? 0L : fst.ramBytesUsed()) + 4L * starts.length + 8L * descriptions.length;
        }

        /** Follows one word's characters from an arc; gives the output passed, or a negative number when the word leads nowhere. */
        private long walk(String word, FST.Arc<Long> arc, FST.BytesReader reader) throws IOException {
            long output = 0L;
            for (int i = 0; i < word.length(); ) {
                int codePoint = word.codePointAt(i);
                if (fst.findTargetArc(codePoint, arc, arc, reader) == null) {
                    return -1L;
                }
                output += arc.output();
                i += Character.charCount(codePoint);
            }
            return output;
        }
    }

    /** A wording on its way into a map: its words joined, and the description it is a wording of. */
    private record Entry(String words, long descriptionNid) {
    }

    private DescriptionMaps(NameMap folded, NameMap caseSignificant, Statistics statistics,
                            List<Omitted> omitted, List<Description> included) {
        this.folded = folded;
        this.caseSignificant = caseSignificant;
        this.statistics = statistics;
        this.omitted = List.copyOf(omitted);
        this.included = List.copyOf(included);
    }

    /**
     * Builds the maps from wordings.
     *
     * @param descriptions the wordings to match, every one of every description when the maps are
     *                     to be right under every view; their order does not matter
     * @return the maps
     */
    public static DescriptionMaps build(List<Description> descriptions) {
        long began = System.nanoTime();
        List<Description> sorted = new ArrayList<>(descriptions);
        sorted.sort(Comparator.comparing(Description::matchText)
                .thenComparingLong(Description::conceptNid)
                .thenComparingLong(Description::descriptionNid)
                .thenComparing(Description::kind));
        List<Entry> foldedEntries = new ArrayList<>();
        List<Entry> caseEntries = new ArrayList<>();
        int skipped = 0;
        int functionWordCount = 0;
        int numberCount = 0;
        List<Omitted> omitted = new ArrayList<>();
        List<Description> included = new ArrayList<>();
        try (Analyzer foldedInput = inputAnalyzer(true); Analyzer caseInput = inputAnalyzer(false)) {
            for (Description description : sorted) {
                boolean significant = description.caseSignificant();
                List<String> words = words(significant ? caseInput : foldedInput, description.matchText());
                if (words.isEmpty()) {
                    skipped++;
                    continue;
                }
                if (hasDigit(description.matchText()) && onlyNumbers(foldedInput, description.matchText())) {
                    omitted.add(new Omitted(description, Omission.NUMBERS));
                    numberCount++;
                    continue;
                }
                if (onlyFunctionWords(foldedWords(foldedInput, words, significant))
                        && !(significant && hasCapital(description.matchText()))) {
                    omitted.add(new Omitted(description, Omission.FUNCTION_WORDS));
                    functionWordCount++;
                    continue;
                }
                Entry entry = new Entry(String.join(String.valueOf(WORD_SEPARATOR), words), description.descriptionNid());
                (significant ? caseEntries : foldedEntries).add(entry);
                included.add(description);
            }
            int foldedCount = foldedEntries.size();
            int caseCount = caseEntries.size();
            NameMap foldedMap = compile(foldedEntries);
            NameMap caseMap = compile(caseEntries);
            long ramBytes = foldedMap.ramBytes() + caseMap.ramBytes();
            long buildMillis = (System.nanoTime() - began) / 1_000_000L;
            return new DescriptionMaps(foldedMap, caseMap,
                    new Statistics(sorted.size(), foldedCount, caseCount, skipped, functionWordCount, numberCount,
                            ramBytes, buildMillis), omitted, included);
        } catch (IOException e) {
            throw new UncheckedIOException("building the description maps", e);
        }
    }

    /**
     * The map matched with case folded.
     *
     * @return the map
     */
    NameMap folded() {
        return folded;
    }

    /**
     * The map matched as written.
     *
     * @return the map
     */
    NameMap caseSignificant() {
        return caseSignificant;
    }

    /**
     * What building the maps took and gave.
     *
     * @return the statistics
     */
    public Statistics statistics() {
        return statistics;
    }

    /**
     * The wordings the maps contain: every wording offered that was neither skipped nor left
     * out, which is what a fingerprint of the wordings a run matched against is computed over.
     *
     * @return the wordings, in the order they were added
     */
    public List<Description> included() {
        return included;
    }

    /**
     * The wordings left out of the maps, each with the reason.
     *
     * @return the wordings left out, in the order they were considered
     */
    public List<Omitted> omitted() {
        return omitted;
    }

    /**
     * Compiles one map. The transducer takes its wordings in the order of their characters'
     * code points, each once; the descriptions of one wording are kept beside it, in ascending
     * order and each once.
     */
    private static NameMap compile(List<Entry> entries) throws IOException {
        entries.sort(Comparator.comparing(Entry::words, DescriptionMaps::compareCodePoints)
                .thenComparingLong(Entry::descriptionNid));
        FSTCompiler<Long> compiler = new FSTCompiler.Builder<>(FST.INPUT_TYPE.BYTE4,
                PositiveIntOutputs.getSingleton()).build();
        IntsRefBuilder input = new IntsRefBuilder();
        List<Integer> starts = new ArrayList<>();
        long[] descriptions = new long[entries.size()];
        int count = 0;
        Entry previous = null;
        for (Entry entry : entries) {
            if (previous != null && previous.equals(entry)) {
                continue;
            }
            if (previous == null || !previous.words().equals(entry.words())) {
                starts.add(count);
                input.clear();
                entry.words().codePoints().forEach(input::append);
                compiler.add(input.get(), (long) starts.size());
            }
            descriptions[count++] = entry.descriptionNid();
            previous = entry;
        }
        starts.add(count);
        FST.FSTMetadata<Long> metadata = compiler.compile();
        FST<Long> fst = metadata == null ? null : FST.fromFSTReader(metadata, compiler.getFSTReader());
        int[] startArray = new int[starts.size()];
        for (int i = 0; i < startArray.length; i++) {
            startArray[i] = starts.get(i);
        }
        long[] held = new long[count];
        System.arraycopy(descriptions, 0, held, 0, count);
        return new NameMap(fst, startArray, held);
    }

    /** Orders two texts by their code points, the order the transducer takes its input in. */
    static int compareCodePoints(String a, String b) {
        int i = 0;
        int j = 0;
        while (i < a.length() && j < b.length()) {
            int ca = a.codePointAt(i);
            int cb = b.codePointAt(j);
            if (ca != cb) {
                return Integer.compare(ca, cb);
            }
            i += Character.charCount(ca);
            j += Character.charCount(cb);
        }
        return Integer.compare(a.length() - i, b.length() - j);
    }

    private static List<String> foldedWords(Analyzer foldedInput, List<String> words, boolean significant)
            throws IOException {
        if (!significant) {
            return words;
        }
        return words(foldedInput, String.join(" ", words));
    }

    private static boolean hasCapital(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isUpperCase(text.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasDigit(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isDigit(text.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether every word the standard tokenizer makes of a text is a number. A sign, a percent mark
     * or other punctuation around the digits makes no word of its own, so "+1" and "10%" are numbers.
     *
     * @param analyzer an analyzer whose tokenizer is the standard tokenizer
     * @param text     the text
     * @return true when the text has at least one word and every word is a number
     * @throws IOException if the analyzer fails
     */
    static boolean onlyNumbers(Analyzer analyzer, String text) throws IOException {
        boolean any = false;
        try (TokenStream stream = analyzer.tokenStream("description", text)) {
            TypeAttribute type = stream.addAttribute(TypeAttribute.class);
            stream.reset();
            boolean all = true;
            while (stream.incrementToken()) {
                any = true;
                if (!NUMBER_TYPE.equals(type.type())) {
                    all = false;
                }
            }
            stream.end();
            return any && all;
        }
    }

    /**
     * Whether every word is a function word.
     *
     * @param words the words of a wording, case folded
     * @return true when the list is not empty and contains only function words
     */
    static boolean onlyFunctionWords(List<String> words) {
        for (String word : words) {
            if (!FUNCTION_WORDS.contains(word)) {
                return false;
            }
        }
        return !words.isEmpty();
    }

    /**
     * The analyzer a wording's words pass through before they are added to a map: the standard
     * tokenizer, then lower case unless the wording's case is significant. The recognizer reads
     * text through the same tokenizer and the same folding.
     *
     * @param fold whether to fold case
     * @return the analyzer; the caller closes it
     */
    static Analyzer inputAnalyzer(boolean fold) {
        return new Analyzer() {
            @Override
            protected TokenStreamComponents createComponents(String fieldName) {
                Tokenizer source = new StandardTokenizer();
                TokenStream stream = fold ? new LowerCaseFilter(source) : source;
                return new TokenStreamComponents(source, stream);
            }
        };
    }

    /**
     * The words an analyzer makes of a text.
     *
     * @param analyzer the analyzer
     * @param text     the text
     * @return the words, in order
     * @throws IOException if the analyzer fails
     */
    static List<String> words(Analyzer analyzer, String text) throws IOException {
        List<String> words = new ArrayList<>();
        for (Token token : tokens(analyzer, text)) {
            words.add(token.term());
        }
        return words;
    }

    /**
     * The words an analyzer makes of a text, each with its place in the text.
     *
     * @param analyzer the analyzer
     * @param text     the text
     * @return the words, in order
     * @throws IOException if the analyzer fails
     */
    static List<Token> tokens(Analyzer analyzer, String text) throws IOException {
        List<Token> tokens = new ArrayList<>();
        try (TokenStream stream = analyzer.tokenStream("text", text)) {
            CharTermAttribute term = stream.addAttribute(CharTermAttribute.class);
            OffsetAttribute offset = stream.addAttribute(OffsetAttribute.class);
            PositionIncrementAttribute increment = stream.addAttribute(PositionIncrementAttribute.class);
            stream.reset();
            while (stream.incrementToken()) {
                if (term.length() > 0) {
                    tokens.add(new Token(offset.startOffset(), offset.endOffset(), term.toString(),
                            increment.getPositionIncrement() == 1));
                }
            }
            stream.end();
        }
        return tokens;
    }
}

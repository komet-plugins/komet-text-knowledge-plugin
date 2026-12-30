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

import network.ike.komet.text.recognize.DescriptionMaps.Match;
import network.ike.komet.text.recognize.DescriptionMaps.NameMap;
import network.ike.komet.text.recognize.DescriptionMaps.Token;
import org.apache.lucene.analysis.Analyzer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reads a text for one view of the knowledge base, over description maps that are the same for
 * every view (ike-lab-documents topics {@code dev-conceptification-lucene} and
 * {@code dev-view-free-index}). A reading has three steps.
 *
 * <ol>
 * <li><em>Match.</em> The text passes through the tokenizer the wordings passed through, and each
 * map gives every wording that matches at each word, of any length. The text is read twice, with
 * case folded against the map of wordings whose case is not significant, and as written against
 * the map of wordings whose case is.</li>
 * <li><em>Check.</em> Each description that has or has had a matched wording is put to the
 * {@link ViewCheck}, the view's answer: whether the description is within the view, whether the
 * words matched are a wording it has within the view and the one it has there now, and whether it
 * and its concept are active under the view. Words that match a name current under the view
 * belong to the description stage. Words that match only names not current under it belong to the
 * retired-name stage. Words whose every match is outside the view, a description the view does
 * not contain or a wording only a version outside the view carries, are no match at all.</li>
 * <li><em>Choose.</em> The description stage keeps the longest current name at each word and
 * goes on from the word after it, as Lucene's synonym filter does; a shorter name inside it is
 * not offered. Since the choice comes after the check, a longer name that is not current never
 * hides a shorter one that is. The retired-name stage then keeps the longest of its names at each
 * word in the same way, passing over any whose every word a current name already covers.</li>
 * </ol>
 *
 * <p>So what the description stage finds in a text depends on the view alone, and never on what
 * history the maps contain beside it: the retired-name stage adds its recognitions and changes
 * none of the description stage's, nor the words the reading gives as uncovered.</p>
 *
 * <p>The same maps, the same view and the same text always give the same reading. A recognizer
 * may be shared between threads. It keeps the view's answers it has asked for, so it is made for
 * one view and one state of the knowledge base: after the knowledge base changes, or for another
 * view, make another recognizer over the same maps.</p>
 */
public final class Recognizer implements AutoCloseable {

    private final DescriptionMaps maps;
    private final ViewCheck check;
    private final Analyzer folded;
    private final Analyzer caseSignificant;
    private final Map<Long, List<Viewed>> viewed = new ConcurrentHashMap<>();

    /**
     * A recognizer over the given maps for one view.
     *
     * @param maps  the description maps to match
     * @param check the answer of the view the texts are read under
     */
    public Recognizer(DescriptionMaps maps, ViewCheck check) {
        this.maps = Objects.requireNonNull(maps, "maps");
        this.check = Objects.requireNonNull(check, "check");
        this.folded = DescriptionMaps.inputAnalyzer(true);
        this.caseSignificant = DescriptionMaps.inputAnalyzer(false);
    }

    /**
     * Reads a text.
     *
     * @param text the text, typically one sentence
     * @return the stretches that may name a concept and the words none covers
     */
    public Reading read(String text) {
        List<Token> foldedWords;
        List<Found> current = new ArrayList<>();
        List<Found> retired = new ArrayList<>();
        try {
            foldedWords = DescriptionMaps.tokens(folded, text);
            List<Token> writtenWords = DescriptionMaps.tokens(caseSignificant, text);
            List<Found> foldedNotCurrent = new ArrayList<>();
            List<Found> writtenNotCurrent = new ArrayList<>();
            current.addAll(longest(sort(maps.folded(), false, foldedWords, foldedNotCurrent)));
            current.addAll(longest(sort(maps.caseSignificant(), true, writtenWords, writtenNotCurrent)));
            retired.addAll(longest(notCovered(foldedNotCurrent, foldedWords, current)));
            retired.addAll(longest(notCovered(writtenNotCurrent, writtenWords, current)));
        } catch (IOException e) {
            throw new UncheckedIOException("reading a text", e);
        }
        List<Recognition> recognitions = new ArrayList<>();
        recognitions.addAll(recognitions(text, current, Stage.DESCRIPTION));
        recognitions.addAll(recognitions(text, retired, Stage.RETIRED_NAME));
        recognitions.sort(Comparator.comparingInt(Recognition::start)
                .thenComparing(Comparator.comparingInt(Recognition::end).reversed()));
        List<Reading.Word> uncovered = new ArrayList<>();
        for (Token word : foldedWords) {
            if (!covered(word, current)) {
                uncovered.add(new Reading.Word(word.start(), word.end(), word.term()));
            }
        }
        return new Reading(text, recognitions, uncovered);
    }

    /**
     * Releases the analyzers' resources.
     */
    @Override
    public void close() {
        folded.close();
        caseSignificant.close();
    }

    /**
     * Every wording of one map that matches in the text, each checked for the view. Those with a
     * name current under the view are returned; those with none current and at least one within
     * the view are added to {@code notCurrent}; the rest are dropped. Both lists keep the map's
     * order, by first word and at one first word the shortest first.
     */
    private List<Found> sort(NameMap map, boolean significant, List<Token> words, List<Found> notCurrent)
            throws IOException {
        List<Found> current = new ArrayList<>();
        for (Match match : map.matches(words)) {
            SortedMap<Long, Standing> now = new TreeMap<>();
            SortedMap<Long, Standing> past = new TreeMap<>();
            for (long descriptionNid : map.descriptions(match.key())) {
                for (Viewed answer : viewed(descriptionNid)) {
                    Optional<Standing> standing = answer.standing(significant, match.key());
                    if (standing.isPresent()) {
                        (standing.get() == Standing.CURRENT ? now : past)
                                .merge(answer.conceptNid(), standing.get(), (a, b) -> a.compareTo(b) <= 0 ? a : b);
                    }
                }
            }
            int start = words.get(match.first()).start();
            int end = words.get(match.last()).end();
            if (!now.isEmpty()) {
                current.add(new Found(match.first(), match.last(), start, end, now));
            } else if (!past.isEmpty()) {
                notCurrent.add(new Found(match.first(), match.last(), start, end, past));
            }
        }
        return current;
    }

    /**
     * The longest at each word, then on from the word after it, as Lucene's synonym filter
     * chooses. The list is by first word and at one first word the shortest first.
     */
    private static List<Found> longest(List<Found> found) {
        List<Found> chosen = new ArrayList<>();
        int free = 0;
        int i = 0;
        while (i < found.size()) {
            Found candidate = found.get(i);
            if (candidate.first() < free) {
                i++;
                continue;
            }
            while (i + 1 < found.size() && found.get(i + 1).first() == candidate.first()) {
                i++;
            }
            Found longest = found.get(i);
            chosen.add(longest);
            free = longest.last() + 1;
            i++;
        }
        return chosen;
    }

    /** The matches with at least one word that no chosen current name covers. */
    private static List<Found> notCovered(List<Found> found, List<Token> words, List<Found> current) {
        List<Found> open = new ArrayList<>();
        for (Found candidate : found) {
            for (int word = candidate.first(); word <= candidate.last(); word++) {
                if (!covered(words.get(word), current)) {
                    open.add(candidate);
                    break;
                }
            }
        }
        return open;
    }

    private static boolean covered(Token word, List<Found> current) {
        for (Found chosen : current) {
            if (word.start() >= chosen.start() && word.end() <= chosen.end()) {
                return true;
            }
        }
        return false;
    }

    /**
     * One recognition for each stretch of the text, the concepts found at one stretch by the two
     * maps together, in ascending order of nid.
     */
    private static List<Recognition> recognitions(String text, List<Found> found, Stage stage) {
        Map<Span, SortedMap<Long, Standing>> bySpan = new LinkedHashMap<>();
        for (Found one : found) {
            SortedMap<Long, Standing> concepts = bySpan.computeIfAbsent(new Span(one.start(), one.end()),
                    ignored -> new TreeMap<>());
            one.concepts().forEach((conceptNid, standing) ->
                    concepts.merge(conceptNid, standing, (a, b) -> a.compareTo(b) <= 0 ? a : b));
        }
        List<Recognition> recognitions = new ArrayList<>();
        bySpan.forEach((span, concepts) -> {
            List<Candidate> candidates = new ArrayList<>();
            concepts.forEach((conceptNid, standing) -> candidates.add(new Candidate(conceptNid, stage, standing)));
            recognitions.add(new Recognition(span.start(), span.end(), text.substring(span.start(), span.end()),
                    candidates));
        });
        return recognitions;
    }

    /** The view's answers for a description, asked once and kept. */
    private List<Viewed> viewed(long descriptionNid) {
        return viewed.computeIfAbsent(descriptionNid, nid -> {
            List<Viewed> answers = new ArrayList<>(1);
            for (ViewCheck.Checked checked : check.check(nid)) {
                Set<Long> within = new HashSet<>();
                for (Description wording : checked.wordings()) {
                    within.add(wording(wording));
                }
                long now = checked.name().map(this::wording).orElse(NOT_IN_THE_MAPS);
                within.remove(NOT_IN_THE_MAPS);
                answers.add(new Viewed(checked.conceptNid(), now, Set.copyOf(within), checked.active(),
                        checked.conceptActive()));
            }
            return List.copyOf(answers);
        });
    }

    /** A wording no map contains. */
    private static final long NOT_IN_THE_MAPS = -1L;

    /** A wording as its map numbers it, with which map that is; {@link #NOT_IN_THE_MAPS} when neither map contains it. */
    private long wording(Description wording) {
        boolean significant = wording.caseSignificant();
        try {
            int key = (significant ? maps.caseSignificant() : maps.folded())
                    .key(DescriptionMaps.words(significant ? caseSignificant : folded, wording.matchText()));
            return key < 0 ? NOT_IN_THE_MAPS : wording(significant, key);
        } catch (IOException e) {
            throw new UncheckedIOException("reading a description's wording under the view", e);
        }
    }

    private static long wording(boolean significant, int key) {
        return 2L * key + (significant ? 1L : 0L);
    }

    /**
     * A view's answer for a description, its wordings as the maps number them.
     *
     * @param conceptNid    the concept the description names
     * @param now           the wording the description has under the view now, or
     *                      {@link #NOT_IN_THE_MAPS} when the maps do not contain it or the latest
     *                      version is not a name
     * @param within        every wording the description has within the view
     * @param active        whether the description is active under the view
     * @param conceptActive whether the concept is active under the view
     */
    private record Viewed(long conceptNid, long now, Set<Long> within, boolean active, boolean conceptActive) {

        /**
         * How this description stands when the words matched are a wording of one map; empty when
         * the description does not have that wording within the view.
         */
        Optional<Standing> standing(boolean matchedSignificant, int matchedKey) {
            long matched = wording(matchedSignificant, matchedKey);
            if (!within.contains(matched)) {
                return Optional.empty();
            }
            if (!active) {
                return Optional.of(Standing.RETIRED_DESCRIPTION);
            }
            if (now != matched) {
                return Optional.of(Standing.EARLIER_WORDING);
            }
            return Optional.of(conceptActive ? Standing.CURRENT : Standing.RETIRED_CONCEPT);
        }
    }

    /**
     * A wording found in the text, with the concepts it may name.
     *
     * @param first    the index of its first word
     * @param last     the index of its last word
     * @param start    the offset of its first character
     * @param end      the offset just past its last character
     * @param concepts the concepts, each with how its name stands under the view
     */
    private record Found(int first, int last, int start, int end, SortedMap<Long, Standing> concepts) {
    }

    /** A stretch of the text, end exclusive. */
    private record Span(int start, int end) {
    }
}

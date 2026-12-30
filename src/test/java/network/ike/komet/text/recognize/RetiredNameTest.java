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

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * One set of description maps read under views written for the test, with no store: the maps
 * contain every wording, and what a text's words name depends on the view alone. A name that is
 * not current under the view is a candidate of the retired-name stage, never of the description
 * stage, and never hides or changes a current name.
 */
class RetiredNameTest {

    private static final long CHEST_PAIN = 101L;
    private static final long CHEST_PAIN_ON_EXERTION = 102L;
    private static final long HEPATIC_IMPAIRMENT = 103L;
    private static final long COMMON_COLD = 104L;
    private static final long COLD_SENSATION = 105L;
    private static final long AIDS = 106L;

    private static final Description PAIN = name(1L, CHEST_PAIN, "Chest pain", false);
    private static final Description PAIN_ON_EXERTION = name(2L, CHEST_PAIN_ON_EXERTION, "Chest pain on exertion", false);
    /** One description, worded "Liver impairment" first and "Hepatic impairment" after. */
    private static final Description LIVER = name(3L, HEPATIC_IMPAIRMENT, "Liver impairment", false);
    private static final Description HEPATIC = name(3L, HEPATIC_IMPAIRMENT, "Hepatic impairment", false);
    private static final Description COLD = name(4L, COMMON_COLD, "Cold", false);
    private static final Description COLD_FELT = name(5L, COLD_SENSATION, "Cold", false);
    /** One description, case significant at first and not after. */
    private static final Description AIDS_AS_WRITTEN = name(6L, AIDS, "AIDS", true);
    private static final Description AIDS_FOLDED = name(6L, AIDS, "AIDS", false);

    /** The maps of every wording; the same maps answer every view of these tests. */
    private static final DescriptionMaps MAPS = DescriptionMaps.build(List.of(PAIN, PAIN_ON_EXERTION, LIVER, HEPATIC,
            COLD, COLD_FELT, AIDS_AS_WRITTEN, AIDS_FOLDED));

    private static Description name(long descriptionNid, long conceptNid, String text, boolean caseSignificant) {
        return new Description(descriptionNid, conceptNid, text, DescriptionKind.REGULAR_NAME, caseSignificant);
    }

    private static Reading read(ViewCheck view, String text) {
        try (Recognizer recognizer = new Recognizer(MAPS, view)) {
            return recognizer.read(text);
        }
    }

    private static List<Candidate> candidates(Reading reading, String words) {
        return reading.recognitions().stream()
                .filter(recognition -> recognition.words().equalsIgnoreCase(words))
                .findFirst()
                .map(Recognition::candidates)
                .orElse(List.of());
    }

    @Test
    void theMapsContainEveryWording() {
        assertEquals(8, MAPS.statistics().descriptions());
        assertEquals(7, MAPS.statistics().folded());
        assertEquals(1, MAPS.statistics().caseSignificant());
    }

    @Test
    void aLongerNameThatIsRetiredDoesNotHideAShorterCurrentOne() {
        TestView view = new TestView().current(PAIN).retired(PAIN_ON_EXERTION);
        Reading reading = read(view, "Denies chest pain on exertion.");
        assertEquals(List.of(new Candidate(CHEST_PAIN, Stage.DESCRIPTION, Standing.CURRENT)),
                candidates(reading, "chest pain"));
        assertEquals(List.of(new Candidate(CHEST_PAIN_ON_EXERTION, Stage.RETIRED_NAME, Standing.RETIRED_DESCRIPTION)),
                candidates(reading, "chest pain on exertion"),
                "the retired name covers words no current name covers, so it is offered beside the current one");
        assertEquals(2, reading.recognitions().size());
        assertEquals(List.of("denies", "on", "exertion"), reading.uncovered().stream().map(Reading.Word::text).toList(),
                "a retired name leaves its words uncovered");
    }

    @Test
    void aRetiredNameIsNotOfferedWhereACurrentNameCoversItsWords() {
        TestView view = new TestView().retired(PAIN).current(PAIN_ON_EXERTION);
        Reading reading = read(view, "Denies chest pain on exertion.");
        assertEquals(1, reading.recognitions().size(), reading.toString());
        assertEquals(List.of(new Candidate(CHEST_PAIN_ON_EXERTION, Stage.DESCRIPTION, Standing.CURRENT)),
                candidates(reading, "chest pain on exertion"));
    }

    @Test
    void aRetiredNameAloneIsALeadAndNotAReference() {
        TestView view = new TestView().retired(HEPATIC);
        Reading reading = read(view, "Contraindicated in hepatic impairment.");
        assertEquals(List.of(new Candidate(HEPATIC_IMPAIRMENT, Stage.RETIRED_NAME, Standing.RETIRED_DESCRIPTION)),
                candidates(reading, "hepatic impairment"));
        assertFalse(reading.hasReference());
        assertEquals(List.of("contraindicated", "in", "hepatic", "impairment"),
                reading.uncovered().stream().map(Reading.Word::text).toList());
    }

    @Test
    void anEarlierWordingIsARetiredNameAndTheWordingNowIsCurrent() {
        TestView view = new TestView().reworded(HEPATIC, LIVER);
        assertEquals(List.of(new Candidate(HEPATIC_IMPAIRMENT, Stage.DESCRIPTION, Standing.CURRENT)),
                candidates(read(view, "Severe hepatic impairment."), "hepatic impairment"));
        assertEquals(List.of(new Candidate(HEPATIC_IMPAIRMENT, Stage.RETIRED_NAME, Standing.EARLIER_WORDING)),
                candidates(read(view, "Severe liver impairment."), "liver impairment"));
    }

    @Test
    void aWordingOnlyAVersionOutsideTheViewCarriesMatchesNothing() {
        TestView before = new TestView().current(LIVER);
        assertEquals(List.of(new Candidate(HEPATIC_IMPAIRMENT, Stage.DESCRIPTION, Standing.CURRENT)),
                candidates(read(before, "Severe liver impairment."), "liver impairment"));
        Reading later = read(before, "Severe hepatic impairment.");
        assertTrue(later.recognitions().isEmpty(), "the later wording is not within the earlier view: " + later);
    }

    @Test
    void aDescriptionTheViewDoesNotContainMatchesNothing() {
        Reading reading = read(new TestView(), "Chest pain on exertion, a cold and hepatic impairment.");
        assertTrue(reading.recognitions().isEmpty(), reading.toString());
        assertEquals(9, reading.uncovered().size());
    }

    @Test
    void aNameOfARetiredConceptIsARetiredName() {
        TestView view = new TestView().ofARetiredConcept(PAIN);
        assertEquals(List.of(new Candidate(CHEST_PAIN, Stage.RETIRED_NAME, Standing.RETIRED_CONCEPT)),
                candidates(read(view, "Chest pain at rest."), "chest pain"));
    }

    @Test
    void wordsThatNameACurrentConceptOfferNoRetiredOneBesideIt() {
        TestView view = new TestView().current(COLD).retired(COLD_FELT);
        Reading reading = read(view, "She has a cold.");
        assertEquals(1, reading.recognitions().size());
        assertEquals(List.of(new Candidate(COMMON_COLD, Stage.DESCRIPTION, Standing.CURRENT)), candidates(reading, "cold"));
    }

    @Test
    void severalRetiredNamesAtTheSameWordsAreOfferedTogether() {
        TestView view = new TestView().retired(COLD).ofARetiredConcept(COLD_FELT);
        assertEquals(List.of(new Candidate(COMMON_COLD, Stage.RETIRED_NAME, Standing.RETIRED_DESCRIPTION),
                        new Candidate(COLD_SENSATION, Stage.RETIRED_NAME, Standing.RETIRED_CONCEPT)),
                candidates(read(view, "She has a cold."), "cold"));
    }

    @Test
    void aChangeOfCaseSignificanceIsAChangeOfWording() {
        TestView foldedNow = new TestView().reworded(AIDS_FOLDED, AIDS_AS_WRITTEN);
        Reading reading = read(foldedNow, "History of AIDS.");
        assertEquals(1, reading.recognitions().size(), "the earlier wording adds nothing where the wording now matches");
        assertEquals(List.of(new Candidate(AIDS, Stage.DESCRIPTION, Standing.CURRENT)), candidates(reading, "aids"));
        assertEquals(List.of(new Candidate(AIDS, Stage.DESCRIPTION, Standing.CURRENT)),
                candidates(read(foldedNow, "Uses aids to daily living."), "aids"));

        TestView asWrittenNow = new TestView().reworded(AIDS_AS_WRITTEN, AIDS_FOLDED);
        assertEquals(List.of(new Candidate(AIDS, Stage.DESCRIPTION, Standing.CURRENT)),
                candidates(read(asWrittenNow, "History of AIDS."), "aids"));
        assertEquals(List.of(new Candidate(AIDS, Stage.RETIRED_NAME, Standing.EARLIER_WORDING)),
                candidates(read(asWrittenNow, "Uses aids to daily living."), "aids"),
                "in lower case the words match only the wording whose case did not matter");
    }

    @Test
    void contradictingLatestVersionsEachGiveTheirAnswer() {
        TestView view = new TestView().contradicting(PAIN.descriptionNid(),
                ViewCheck.Checked.current(PAIN),
                new ViewCheck.Checked(CHEST_PAIN, Optional.of(PAIN), List.of(PAIN), false, true));
        assertEquals(List.of(new Candidate(CHEST_PAIN, Stage.DESCRIPTION, Standing.CURRENT)),
                candidates(read(view, "Chest pain at rest."), "chest pain"),
                "a concept a current version names is current, whatever a contradicting version says");
    }

    @Test
    void theSameMapsAnswerTwoViewsEachTheSameWayEveryTime() {
        TestView now = new TestView().current(PAIN).retired(PAIN_ON_EXERTION).reworded(HEPATIC, LIVER);
        TestView before = new TestView().current(PAIN, PAIN_ON_EXERTION, LIVER);
        String text = "Chest pain on exertion with liver impairment.";
        Reading readNow = read(now, text);
        Reading readBefore = read(before, text);
        assertEquals(readNow, read(now, text));
        assertEquals(readBefore, read(before, text));
        assertEquals(List.of(Stage.RETIRED_NAME, Stage.DESCRIPTION, Stage.RETIRED_NAME),
                readNow.recognitions().stream().map(Recognition::stage).toList());
        assertEquals(List.of(Stage.DESCRIPTION, Stage.DESCRIPTION),
                readBefore.recognitions().stream().map(Recognition::stage).toList());
    }

    @Test
    void aCandidateOfTheRetiredNameStageIsNeverCurrent() {
        try {
            new Candidate(CHEST_PAIN, Stage.RETIRED_NAME, Standing.CURRENT);
            throw new AssertionError("a current candidate of the retired-name stage was accepted");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("retired-name"), expected.getMessage());
        }
        assertEquals(Stage.RETIRED_NAME, Stage.of("retired-name"));
        assertEquals("description 2, retired-name 1",
                network.ike.komet.text.matches.RunIdentity.stages(List.of(Stage.values())));
    }
}

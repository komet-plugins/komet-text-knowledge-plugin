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
package network.ike.komet.text.concordance;

import network.ike.komet.text.recognize.Description;
import network.ike.komet.text.recognize.DescriptionKind;
import network.ike.komet.text.recognize.DescriptionMaps;
import network.ike.komet.text.recognize.Recognizer;
import network.ike.komet.text.recognize.Stage;
import network.ike.komet.text.recognize.Standing;
import network.ike.komet.text.recognize.TestView;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The concordance report from readings of a small collection, with no store.
 */
class ConcordanceTest {

    private static final List<Description> DESCRIPTIONS = List.of(
            new Description(11L, 1L, "Hepatic impairment", DescriptionKind.REGULAR_NAME, false),
            new Description(12L, 2L, "Metformin", DescriptionKind.REGULAR_NAME, false),
            new Description(13L, 3L, "Cold", DescriptionKind.REGULAR_NAME, false),
            new Description(14L, 4L, "Cold", DescriptionKind.REGULAR_NAME, false),
            new Description(15L, 5L, "Lactic acidosis", DescriptionKind.REGULAR_NAME, false));

    /** Every description is current but "Lactic acidosis", which is retired under the view. */
    private static final TestView VIEW = new TestView()
            .current(DESCRIPTIONS.subList(0, 4).toArray(Description[]::new))
            .retired(DESCRIPTIONS.get(4));

    @Test
    void countsCoverageStagesBranchesAndGaps() {
        DescriptionMaps maps = DescriptionMaps.build(DESCRIPTIONS);
        Concordance concordance = new Concordance(conceptNid -> conceptNid == 2L ? "Substance" : "Finding");
        List<Sentence> sentences = List.of(
                new Sentence("a.adoc", 0, "", "Metformin is contraindicated in hepatic impairment."),
                new Sentence("a.adoc", 1, "", "Lactic acidosis is rare."),
                new Sentence("b.adoc", 0, "", "A cold with lactic acidosis."));
        try (Recognizer recognizer = new Recognizer(maps, VIEW)) {
            for (Sentence sentence : sentences) {
                concordance.add(sentence, recognizer.read(sentence.text()));
            }
        }
        Concordance.Report report = concordance.report(maps.statistics(), 10L, 10);
        assertEquals(2, report.documents());
        assertEquals(3, report.sentences());
        assertEquals(2, report.sentencesWithReference());
        assertEquals(5, report.recognitions());
        assertEquals(1, report.ambiguous());
        assertEquals(3, report.byStage().get(Stage.DESCRIPTION));
        assertEquals(2, report.byStage().get(Stage.RETIRED_NAME), "a retired name is counted apart");
        assertEquals(Map.of(Standing.RETIRED_DESCRIPTION, 2), report.notCurrent());
        assertEquals(List.of(new Concordance.Count("Finding", 2), new Concordance.Count("Substance", 1)),
                report.byBranch());
        assertEquals(new Concordance.Count("lactic acidosis", 2), report.gapList().getFirst());
        assertEquals(2.0 / 3.0, report.coverage(), 1e-9);
        String asciiDoc = Concordance.asciiDoc(report, "Test");
        assertTrue(asciiDoc.contains("| lactic acidosis | 2"), "a retired name leaves its words in the gap list");
        assertTrue(asciiDoc.contains("| RETIRED_NAME | 2"));
        assertTrue(asciiDoc.contains("| retired description | 2"));
    }

    @Test
    void anEmptyCollectionGivesAReport() {
        Concordance.Report report = new Concordance(conceptNid -> "Finding")
                .report(DescriptionMaps.build(List.of()).statistics(), 0L, 10);
        assertEquals(0, report.sentences());
        assertEquals(0.0, report.coverage());
        assertTrue(Concordance.asciiDoc(report, "Empty").contains("| DESCRIPTION | 0"));
    }

    @Test
    void gapRunsBreakAtStopWordsNumbersAndPunctuation() {
        try (Recognizer recognizer = new Recognizer(DescriptionMaps.build(DESCRIPTIONS), VIEW)) {
            assertEquals(List.of("severe renal failure", "dose adjustment"),
                    Concordance.gapRuns(recognizer.read("Severe renal failure, the 500 dose-adjustment")));
        }
    }
}

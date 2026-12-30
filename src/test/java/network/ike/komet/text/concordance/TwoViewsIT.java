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

import dev.ikm.tinkar.common.id.LongIds;
import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.id.PublicIds;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.coordinate.stamp.StampCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.ViewCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculatorWithCache;
import dev.ikm.tinkar.entity.builder.Stamp;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import dev.ikm.tinkar.importer.StoreWriter;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import dev.ikm.tinkar.terms.KernelConcept;
import network.ike.komet.text.recognize.Candidate;
import network.ike.komet.text.recognize.Description;
import network.ike.komet.text.recognize.DescriptionMaps;
import network.ike.komet.text.recognize.Descriptions;
import network.ike.komet.text.recognize.Reading;
import network.ike.komet.text.recognize.Recognition;
import network.ike.komet.text.recognize.Recognizer;
import network.ike.komet.text.recognize.Stage;
import network.ike.komet.text.recognize.StampCheck;
import network.ike.komet.text.recognize.Standing;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * One set of description maps answering several views of one knowledge base, without being built
 * again (ike-lab-documents topics {@code dev-view-free-index} and
 * {@code dev-text-lift-plan-verification}). The store contains the IKE starter set and a history
 * written for the test on the Development path, in words no starter-set name uses:
 * <ul>
 * <li>"Zorblat quimby", a name written in the base module and retired a month later in an
 * extension module;</li>
 * <li>"Quibblat norvex", a concept and its name written only in a document's module;</li>
 * <li>"Frobnitz telmar", a name reworded two months later to "Frobnitz telmarin";</li>
 * <li>"Wimblat corvane", the name of a concept retired two months later.</li>
 * </ul>
 * The maps are built once, from every wording, and each test reads them under views that differ
 * in their modules or their time. What is found differs by the view alone: the STAMP calculator
 * checks each match, by path precedence, for the view asked.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TwoViewsIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");

    private static final long WRITTEN = Instant.parse("2026-02-01T00:00:00Z").toEpochMilli();
    private static final long A_MONTH_LATER = Instant.parse("2026-03-01T00:00:00Z").toEpochMilli();
    private static final long TWO_MONTHS_LATER = Instant.parse("2026-04-01T00:00:00Z").toEpochMilli();

    private static final ConceptFacade BASE = KernelConcept.SOLOR_OVERLAY_MODULE;
    private static final EntityProxy.Concept EXTENSION = EntityProxy.Concept.make("Zorblat extension module",
            UUID.fromString("7e5700e1-0000-4000-8000-000000000001"));
    private static final EntityProxy.Concept DOCUMENT = EntityProxy.Concept.make("Quibblat document module",
            UUID.fromString("7e5700e1-0000-4000-8000-000000000002"));

    private static final PublicId QUIMBY = PublicIds.of("7e5700e1-0000-4000-8000-000000000011");
    private static final PublicId NORVEX = PublicIds.of("7e5700e1-0000-4000-8000-000000000012");
    private static final PublicId TELMAR = PublicIds.of("7e5700e1-0000-4000-8000-000000000013");
    private static final PublicId CORVANE = PublicIds.of("7e5700e1-0000-4000-8000-000000000014");
    private static final UUID QUIMBY_NAME = UUID.fromString("7e5700e1-0000-4000-8000-000000000021");
    private static final UUID NORVEX_NAME = UUID.fromString("7e5700e1-0000-4000-8000-000000000022");
    private static final UUID TELMAR_NAME = UUID.fromString("7e5700e1-0000-4000-8000-000000000023");
    private static final UUID CORVANE_NAME = UUID.fromString("7e5700e1-0000-4000-8000-000000000024");

    private List<Description> wordings;
    private DescriptionMaps maps;
    private StampCoordinateRecord latest;
    private StampCoordinateRecord withoutTheExtension;
    private StampCoordinateRecord withoutTheDocument;
    private StampCoordinateRecord aMonthLater;
    private StampCoordinateRecord beforeTheHistory;

    @TempDir
    Path folder;

    @BeforeAll
    void startStoreAndWriteTheHistory() {
        assertTrue(PB_STARTER_DATA.exists(), "Starter data must be present at " + PB_STARTER_DATA.getAbsolutePath());
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
        assertTrue(new LoadEntitiesFromProtobufFile(PB_STARTER_DATA).compute().getTotalCount() > 0);

        StoreWriter writer = new StoreWriter(Calculators.Stamp.DevelopmentLatest());
        Stamp written = stamp(WRITTEN, BASE);
        name(writer, written, EXTENSION.publicId(), UUID.fromString("7e5700e1-0000-4000-8000-000000000031"),
                "Zorblat extension module");
        name(writer, written, DOCUMENT.publicId(), UUID.fromString("7e5700e1-0000-4000-8000-000000000032"),
                "Quibblat document module");

        name(writer, written, QUIMBY, QUIMBY_NAME, "Zorblat quimby");
        assertTrue(writer.retire(stamp(A_MONTH_LATER, EXTENSION), PublicIds.of(QUIMBY_NAME)),
                "the extension retires the name");

        name(writer, stamp(A_MONTH_LATER, DOCUMENT), NORVEX, NORVEX_NAME, "Quibblat norvex");

        long telmar = name(writer, written, TELMAR, TELMAR_NAME, "Frobnitz telmar");
        writer.describe(stamp(TWO_MONTHS_LATER, BASE), telmar, TELMAR_NAME, "Frobnitz telmarin",
                KernelConcept.REGULAR_NAME_DESCRIPTION_TYPE);

        name(writer, written, CORVANE, CORVANE_NAME, "Wimblat corvane");
        writer.concept(Stamp.inactive(TWO_MONTHS_LATER, KernelConcept.USER, BASE, KernelConcept.DEVELOPMENT_PATH),
                CORVANE);

        // The maps are built once, under no view. Every test below reads these same maps.
        wordings = Descriptions.read();
        maps = DescriptionMaps.build(wordings);

        latest = Coordinates.Stamp.DevelopmentLatest();
        withoutTheExtension = latest.withExcludedModuleNids(LongIds.set.of(EXTENSION.nid()));
        withoutTheDocument = latest.withExcludedModuleNids(LongIds.set.of(DOCUMENT.nid()));
        aMonthLater = latest.withStampPositionTime(A_MONTH_LATER + 1);
        beforeTheHistory = latest.withStampPositionTime(WRITTEN - 1);
    }

    @AfterAll
    void stopStore() {
        PrimitiveData.stop();
    }

    @Test
    void theMapsContainEveryWordingWhateverItsStatusModuleOrTime() {
        assertTrue(texts(QUIMBY_NAME).contains("Zorblat quimby"), "a name retired in a module");
        assertTrue(texts(NORVEX_NAME).contains("Quibblat norvex"), "a name written only in a module");
        assertEquals(List.of("Frobnitz telmar", "Frobnitz telmarin"), texts(TELMAR_NAME),
                "each wording of one description, once, in the order of its versions");
        assertEquals(List.of("Zorblat quimby"), texts(QUIMBY_NAME),
                "the retired version repeats the wording, which is given once");
        assertEquals(List.of("Wimblat corvane"), texts(CORVANE_NAME), "a name of a retired concept");
    }

    @Test
    void aNameRetiredInAModuleIsCurrentOnlyUnderAViewWithoutThatModule() {
        String text = "The patient has zorblat quimby.";
        assertEquals(List.of(new Candidate(nid(QUIMBY), Stage.RETIRED_NAME, Standing.RETIRED_DESCRIPTION)),
                candidates(latest, text, "zorblat quimby"));
        assertFalse(read(latest, text).hasReference(), "a retired name gives the sentence no reference");
        assertEquals(List.of(new Candidate(nid(QUIMBY), Stage.DESCRIPTION, Standing.CURRENT)),
                candidates(withoutTheExtension, text, "zorblat quimby"));
        assertTrue(read(withoutTheExtension, text).hasReference());
    }

    @Test
    void aConceptAModuleAddsIsFoundOnlyUnderAViewWithThatModule() {
        String text = "The patient has quibblat norvex.";
        assertEquals(List.of(new Candidate(nid(NORVEX), Stage.DESCRIPTION, Standing.CURRENT)),
                candidates(latest, text, "quibblat norvex"));
        Reading without = read(withoutTheDocument, text);
        assertTrue(without.recognitions().stream().noneMatch(r -> r.words().contains("quibblat")
                || r.words().contains("norvex")), "nothing of the document's module is found: " + without);
        assertTrue(without.uncovered().stream().map(Reading.Word::text).toList().containsAll(List.of("quibblat", "norvex")));
    }

    @Test
    void aWordingIsCurrentUnderTheViewOfItsTimeAndAnEarlierWordingAfter() {
        assertEquals(List.of(new Candidate(nid(TELMAR), Stage.DESCRIPTION, Standing.CURRENT)),
                candidates(latest, "A case of frobnitz telmarin.", "frobnitz telmarin"));
        assertEquals(List.of(new Candidate(nid(TELMAR), Stage.RETIRED_NAME, Standing.EARLIER_WORDING)),
                candidates(latest, "A case of frobnitz telmar.", "frobnitz telmar"));

        assertEquals(List.of(new Candidate(nid(TELMAR), Stage.DESCRIPTION, Standing.CURRENT)),
                candidates(aMonthLater, "A case of frobnitz telmar.", "frobnitz telmar"));
        Reading later = read(aMonthLater, "A case of frobnitz telmarin.");
        assertTrue(later.recognitions().stream().noneMatch(r -> r.words().contains("frobnitz")),
                "a wording made after the view's time is not within the view: " + later);
    }

    @Test
    void aNameOfAConceptRetiredLaterIsCurrentBeforeAndARetiredNameAfter() {
        String text = "No wimblat corvane was seen.";
        assertEquals(List.of(new Candidate(nid(CORVANE), Stage.RETIRED_NAME, Standing.RETIRED_CONCEPT)),
                candidates(latest, text, "wimblat corvane"));
        assertEquals(List.of(new Candidate(nid(CORVANE), Stage.DESCRIPTION, Standing.CURRENT)),
                candidates(aMonthLater, text, "wimblat corvane"));
    }

    @Test
    void aViewBeforeTheHistoryFindsNoneOfIt() {
        Reading reading = read(beforeTheHistory,
                "Zorblat quimby, quibblat norvex, frobnitz telmar, frobnitz telmarin and wimblat corvane.");
        assertTrue(reading.recognitions().stream().noneMatch(r -> r.words().matches(
                        "(?i).*(zorblat|quimby|quibblat|norvex|frobnitz|telmar|wimblat|corvane).*")),
                reading.toString());
    }

    @Test
    void aViewsLimitToSomeConceptsIsAppliedByItsCheck() {
        long norvex = nid(NORVEX);
        String text = "Quibblat norvex with frobnitz telmarin.";
        try (Recognizer recognizer = new Recognizer(maps, new StampCheck(latest, conceptNid -> conceptNid == norvex,
                KernelConcept.LANGUAGE.nid()))) {
            Reading reading = recognizer.read(text);
            assertEquals(List.of("Quibblat norvex"), reading.recognitions().stream().map(Recognition::words).toList());
        }
    }

    @Test
    void theHeadlessRunMeasuresOneStoreUnderTwoViews() throws Exception {
        Path documents = Files.createDirectories(folder.resolve("documents"));
        Files.writeString(documents.resolve("note.adoc"), String.join("\n",
                "= A note",
                "",
                "Zorblat quimby."));

        Concordance.Report all = measure(latest, documents, folder.resolve("all"));
        assertEquals(1, all.byStage().getOrDefault(Stage.RETIRED_NAME, 0));
        assertEquals(Map.of(Standing.RETIRED_DESCRIPTION, 1), all.notCurrent());
        List<String> rows = Files.readAllLines(folder.resolve("all").resolve(ConcordanceRun.RECOGNITIONS_TABLE));
        assertTrue(rows.stream().anyMatch(row -> row.contains("\tZorblat quimby\tretired-name\t")
                && row.contains("(retired description)")), rows.toString());

        Concordance.Report without = measure(withoutTheExtension, documents, folder.resolve("without"));
        assertEquals(0, without.byStage().getOrDefault(Stage.RETIRED_NAME, 0));
        assertEquals(all.byStage().getOrDefault(Stage.DESCRIPTION, 0) + 1,
                without.byStage().getOrDefault(Stage.DESCRIPTION, 0),
                "the name is a reference under the view without the module that retired it");
        assertEquals(all.sentencesWithReference() + 1, without.sentencesWithReference());
        assertEquals(all.maps().folded(), without.maps().folded(), "the same wordings are in the maps for both views");
        assertEquals(all.maps().caseSignificant(), without.maps().caseSignificant());

        String line = ConcordanceRun.coordinate(withoutTheExtension);
        assertTrue(line.endsWith("; modules all except Zorblat extension module; statuses active, inactive"), line);
        assertFalse(line.contains("[") || line.contains("]"),
                "a square bracket would end the attribute line of the run's match table: " + line);
    }

    private Concordance.Report measure(StampCoordinateRecord stamps, Path documents, Path out) throws Exception {
        ViewCoordinateRecord coordinate = ViewCoordinateRecord.make(stamps, Coordinates.Language.UsEnglishRegularName(),
                Coordinates.Logic.ElPlusPlus(), Coordinates.Navigation.inferred(), Coordinates.Edit.Default());
        ViewCalculator view = ViewCalculatorWithCache.getCalculator(coordinate);
        return ConcordanceRun.measure(view, ConcordanceRun.domain(view, Optional.empty()),
                ConcordanceRun.Hierarchy.INFERRED, new ConcordanceRun.Source.Folder(documents), out);
    }

    /** Reads a text over the one set of maps, each match checked for a view. */
    private Reading read(StampCoordinateRecord view, String text) {
        try (Recognizer recognizer = new Recognizer(maps, new StampCheck(view))) {
            return recognizer.read(text);
        }
    }

    private List<Candidate> candidates(StampCoordinateRecord view, String text, String words) {
        Reading reading = read(view, text);
        return reading.recognitions().stream()
                .filter(recognition -> recognition.words().equalsIgnoreCase(words))
                .findFirst()
                .map(Recognition::candidates)
                .orElseThrow(() -> new AssertionError("'" + words + "' is not recognized in " + reading));
    }

    /** The texts of a description's wordings in the maps, in the order they were read. */
    private List<String> texts(UUID description) {
        long nid = PrimitiveData.nid(PublicIds.of(description));
        return wordings.stream().filter(wording -> wording.descriptionNid() == nid).map(Description::text).toList();
    }

    private static long nid(PublicId concept) {
        return PrimitiveData.nid(concept);
    }

    private static Stamp stamp(long time, ConceptFacade module) {
        return Stamp.active(time, KernelConcept.USER, module, KernelConcept.DEVELOPMENT_PATH);
    }

    /** Writes a concept and its regular name under one stamp; returns the concept's nid. */
    private static long name(StoreWriter writer, Stamp stamp, PublicId concept, UUID description, String text) {
        long nid = writer.concept(stamp, concept);
        writer.describe(stamp, nid, description, text, KernelConcept.REGULAR_NAME_DESCRIPTION_TYPE);
        return nid;
    }
}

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

import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.PatternEntity;
import dev.ikm.tinkar.entity.PatternEntityVersion;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.terms.EntityFacade;
import dev.ikm.tinkar.terms.KernelConcept;
import dev.ikm.tinkar.terms.KernelPattern;
import dev.ikm.tinkar.terms.State;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongPredicate;

/**
 * Reads the wordings the description stage matches from the store, for every view at once: the
 * text of every version of every description whose referenced component is a concept, whose
 * language is the one asked for, and whose type is a fully qualified name or a regular name. No
 * status, module or path keeps a text out, and no view is asked, so the maps built from what is
 * read here are right under every view (ike-lab-documents topic {@code dev-view-free-index}).
 * Only a canceled version, which was never committed, is passed over. Definitions are never read.
 *
 * <p>Which of these wordings is current for a reader is the answer of that reader's view, which
 * {@link ViewCheck} gives for each match.</p>
 */
public final class Descriptions {

    private Descriptions() {
    }

    /**
     * Where a version of the description pattern keeps what the stage reads, by field index; an
     * index is negative when the pattern has no such field.
     *
     * @param text             the description's text
     * @param type             its type, a fully qualified name, a regular name or a definition
     * @param language         its language
     * @param caseSignificance whether its case is significant
     */
    record Fields(int text, int type, int language, int caseSignificance) {

        /**
         * The fields of one version of the description pattern.
         *
         * @param pattern a version of the description pattern
         * @return where that version keeps each field
         */
        static Fields of(PatternEntityVersion pattern) {
            return new Fields(pattern.indexForMeaning(KernelConcept.TEXT_FOR_DESCRIPTION.nid()),
                    pattern.indexForMeaning(KernelConcept.DESCRIPTION_TYPE.nid()),
                    pattern.indexForMeaning(KernelConcept.LANGUAGE_CONCEPT_NID_FOR_DESCRIPTION.nid()),
                    pattern.indexForMeaning(KernelConcept.DESCRIPTION_CASE_SIGNIFICANCE.nid()));
        }
    }

    /**
     * Every wording of every description of a concept, in any language.
     *
     * @return the wordings
     * @throws IllegalStateException if the description pattern cannot be read the same way under
     *                               every view
     */
    public static List<Description> read() {
        return read(conceptNid -> true, KernelConcept.LANGUAGE.nid());
    }

    /**
     * Every wording of the descriptions of the concepts a filter admits, in one language.
     *
     * <p>The filter is there for a knowledge base whose every wording does not fit in memory. It
     * is applied while the maps are built, so it must admit the same concepts whatever view a
     * text is later read under: a list of concepts chosen in advance does, and the descendants of
     * a concept under one view do not, since another view may have another hierarchy. A limit
     * that depends on a view belongs in that view's {@link ViewCheck}.</p>
     *
     * @param concepts    which concepts' descriptions to read, by nid
     * @param languageNid the language concept's nid, or {@code KernelConcept.LANGUAGE}'s for any language
     * @return the wordings, each description's in the order of its versions, a wording that
     *         several versions share given once
     * @throws IllegalStateException if the description pattern cannot be read the same way under
     *                               every view
     */
    public static List<Description> read(LongPredicate concepts, long languageNid) {
        long patternNid = KernelPattern.DESCRIPTION_PATTERN.nid();
        Fields fields = fieldsUnderEveryView(patternNid);
        List<Description> found = new ArrayList<>();
        EntityService.get().forEachSemanticOfPattern(patternNid, description -> {
            long conceptNid = description.referencedComponentNid();
            if (!concepts.test(conceptNid) || !EntityHandle.get(conceptNid).isConcept()) {
                return;
            }
            Set<Description> wordings = new LinkedHashSet<>();
            for (SemanticEntityVersion version : description.versions()) {
                if (State.CANCELED.equals(version.state())) {
                    continue;
                }
                of(version, fields, languageNid).ifPresent(wordings::add);
            }
            synchronized (found) {
                found.addAll(wordings);
            }
        });
        return found;
    }

    /**
     * A version of a description as a wording, if the description stage matches it.
     *
     * @param version     a version of a description
     * @param fields      where the description pattern keeps each field
     * @param languageNid the language concept's nid, or {@code KernelConcept.LANGUAGE}'s for any language
     * @return the wording, or empty for a definition or any other type, a blank text, or another
     *         language than the one asked for
     */
    static Optional<Description> of(SemanticEntityVersion version, Fields fields, long languageNid) {
        Optional<Long> type = nidField(version, fields.type());
        if (type.isEmpty()) {
            return Optional.empty();
        }
        Optional<DescriptionKind> kind = DescriptionKind.of(type.get());
        if (kind.isEmpty()) {
            return Optional.empty();
        }
        if (languageNid != KernelConcept.LANGUAGE.nid()) {
            Optional<Long> language = nidField(version, fields.language());
            if (language.isEmpty() || language.get() != languageNid) {
                return Optional.empty();
            }
        }
        Optional<String> text = textField(version, fields.text());
        if (text.isEmpty() || text.get().isBlank()) {
            return Optional.empty();
        }
        Optional<Long> caseSignificance = nidField(version, fields.caseSignificance());
        boolean significant = caseSignificance.isPresent()
                && caseSignificance.get() == KernelConcept.DESCRIPTION_CASE_SENSITIVE.nid();
        return Optional.of(new Description(version.nid(), version.referencedComponentNid(), text.get(), kind.get(),
                significant));
    }

    /**
     * Where the description pattern keeps its fields, read from every version of the pattern and
     * not from the one a view would give. Every version must agree: were a field moved between
     * two versions of the pattern, a description's version would be read one way under one view
     * and another way under another, and no set of maps would be right under both.
     */
    private static Fields fieldsUnderEveryView(long patternNid) {
        PatternEntity<?> pattern = EntityHandle.get(patternNid)
                .expectPattern("the knowledge base has no description pattern");
        Fields fields = null;
        for (PatternEntityVersion version : pattern.versions()) {
            if (State.CANCELED.equals(version.state())) {
                continue;
            }
            Fields these = Fields.of(version);
            if (fields == null) {
                fields = these;
            } else if (!fields.equals(these)) {
                throw new IllegalStateException("the description pattern keeps its text, type, language or case "
                        + "significance in different fields in different versions of it (" + fields + " and " + these
                        + "), so its descriptions cannot be read the same way under every view");
            }
        }
        if (fields == null) {
            throw new IllegalStateException("the description pattern has no version");
        }
        return fields;
    }

    private static Optional<Long> nidField(SemanticEntityVersion version, int index) {
        if (index < 0 || index >= version.fieldValues().size()) {
            return Optional.empty();
        }
        Object value = version.fieldValues().get(index);
        if (value instanceof EntityFacade facade) {
            return Optional.of(facade.nid());
        }
        return Optional.empty();
    }

    private static Optional<String> textField(SemanticEntityVersion version, int index) {
        if (index < 0 || index >= version.fieldValues().size()) {
            return Optional.empty();
        }
        Object value = version.fieldValues().get(index);
        if (value instanceof String text) {
            return Optional.of(text);
        }
        return Optional.empty();
    }
}

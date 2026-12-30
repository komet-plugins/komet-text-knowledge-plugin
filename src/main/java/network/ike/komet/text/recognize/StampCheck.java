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

import dev.ikm.tinkar.coordinate.stamp.StampCoordinate;
import dev.ikm.tinkar.coordinate.stamp.StateSet;
import dev.ikm.tinkar.coordinate.stamp.calculator.Latest;
import dev.ikm.tinkar.coordinate.stamp.calculator.StampCalculatorWithCache;
import dev.ikm.tinkar.entity.EntityVersion;
import dev.ikm.tinkar.entity.PatternEntityVersion;
import dev.ikm.tinkar.entity.SemanticEntity;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.StampEntity;
import dev.ikm.tinkar.terms.KernelConcept;
import dev.ikm.tinkar.terms.KernelPattern;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongPredicate;

/**
 * A view's answer for a description, given by the STAMP calculator: the version of the
 * description that is latest at the view's position, by path precedence and within the view's
 * modules, and whether that version and the description's concept are active there.
 *
 * <p>The check asks at the view's position and modules with both active and retired versions
 * allowed, whatever statuses the view itself shows, since it must tell a description that is
 * retired under the view from one that is not within the view at all. A description whose latest
 * version is withdrawn is not within the view.</p>
 *
 * <p>A version is within the view when the calculator has it on the view's route: on the view's
 * path or a path that path began from, no later than the view reads it, and in the view's
 * modules. The wordings of those versions are the wordings the description has within the view;
 * the latest version is the one path precedence puts last among them.</p>
 */
public final class StampCheck implements ViewCheck {

    private final StampCalculatorWithCache stamps;
    private final LongPredicate concepts;
    private final long languageNid;

    /**
     * A check for a view, offering every concept in any language.
     *
     * @param view the STAMP coordinate of the view a text is read under
     */
    public StampCheck(StampCoordinate view) {
        this(view, conceptNid -> true, KernelConcept.LANGUAGE.nid());
    }

    /**
     * A check for a view that offers only some concepts.
     *
     * @param view        the STAMP coordinate of the view a text is read under
     * @param concepts    which concepts are offered, by nid; a limit that depends on the view,
     *                    such as the descendants of a concept under it, belongs here and not in
     *                    the maps
     * @param languageNid the language concept's nid, or {@code KernelConcept.LANGUAGE}'s for any language
     */
    public StampCheck(StampCoordinate view, LongPredicate concepts, long languageNid) {
        Objects.requireNonNull(view, "view");
        this.stamps = StampCalculatorWithCache.getCalculator(
                view.toStampCoordinateRecord().withAllowedStates(StateSet.ACTIVE_AND_INACTIVE));
        this.concepts = Objects.requireNonNull(concepts, "concepts");
        this.languageNid = languageNid;
    }

    @Override
    public List<Checked> check(long descriptionNid) {
        Latest<SemanticEntityVersion> latest = stamps.latest(descriptionNid);
        if (latest.isAbsent()) {
            return List.of();
        }
        Latest<PatternEntityVersion> pattern = stamps.latest(KernelPattern.DESCRIPTION_PATTERN.nid());
        Optional<Descriptions.Fields> fields = pattern.isPresent()
                ? Optional.of(Descriptions.Fields.of(pattern.get()))
                : Optional.empty();
        List<Checked> answers = new ArrayList<>(1);
        List<Description> wordings = null;
        for (SemanticEntityVersion version : latest.getWithContradictions()) {
            long conceptNid = version.referencedComponentNid();
            if (!concepts.test(conceptNid)) {
                continue;
            }
            Latest<EntityVersion> concept = stamps.latest(conceptNid);
            if (concept.isAbsent()) {
                continue;
            }
            if (wordings == null) {
                wordings = wordingsWithin(version.chronology(), fields);
            }
            Optional<Description> name = fields.flatMap(where -> Descriptions.of(version, where, languageNid));
            answers.add(new Checked(conceptNid, name, wordings, version.active(), anyActive(concept)));
        }
        return answers;
    }

    /** The wordings of a description's versions that are within the view, each once, in the order of the versions. */
    private List<Description> wordingsWithin(SemanticEntity<?> description, Optional<Descriptions.Fields> fields) {
        if (fields.isEmpty()) {
            return List.of();
        }
        Set<Description> wordings = new LinkedHashSet<>();
        for (SemanticEntityVersion version : description.versions()) {
            StampEntity<?> stamp = version.stamp();
            if (stamp == null || stamp.time() == Long.MIN_VALUE || !(version.active() || version.inactive())
                    || !stamps.onRoute(stamp)) {
                continue;
            }
            Descriptions.of(version, fields.get(), languageNid).ifPresent(wordings::add);
        }
        return List.copyOf(wordings);
    }

    /** Whether a version that is latest under the view is active; when they contradict, whether any is. */
    private static boolean anyActive(Latest<EntityVersion> latest) {
        for (EntityVersion version : latest.getWithContradictions()) {
            if (version.active()) {
                return true;
            }
        }
        return false;
    }
}

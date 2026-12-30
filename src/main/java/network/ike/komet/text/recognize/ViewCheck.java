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

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The answer of one view for a description. The description maps are the same for every view and
 * contain every wording of every description; whether a wording that matched is current, retired
 * or not there at all for a reader is that reader's view's answer, which is asked for each match
 * and never kept in the maps (ike-lab-documents topics {@code dev-view-free-index} and
 * {@code dev-view-free-index-answers}). {@link StampCheck} gives the answer from the STAMP
 * calculator.
 *
 * <p>The answer names the wordings the description has within the view, since the maps also
 * contain wordings no version within the view carries: one made later than the view's position,
 * on a path the view does not read, or in a module it leaves out. Words that match only such a
 * wording match nothing under the view.</p>
 */
@FunctionalInterface
public interface ViewCheck {

    /**
     * What the view says of a description.
     *
     * @param descriptionNid the nid of a description the maps name
     * @return nothing when the description or its concept has no version within the view, or the
     *         concept is not one the check offers; one answer as a rule; several when the view's
     *         latest versions of the description contradict one another
     */
    List<Checked> check(long descriptionNid);

    /**
     * A description under a view: its latest version there, and the wordings it has within the view.
     *
     * @param conceptNid    the nid of the concept the description names
     * @param name          the latest version as a wording, or empty when that version is not a
     *                      name the description stage matches, as a definition is not
     * @param wordings      the wordings of the description's versions within the view, the latest
     *                      version's among them and the versions it replaced
     * @param active        whether the latest version is active
     * @param conceptActive whether the concept is active under the view
     */
    record Checked(long conceptNid, Optional<Description> name, List<Description> wordings, boolean active,
                   boolean conceptActive) {

        /**
         * Validates the answer and copies its wordings.
         *
         * @throws NullPointerException if {@code name} or {@code wordings} is null
         */
        public Checked {
            Objects.requireNonNull(name, "name");
            wordings = List.copyOf(wordings);
        }

        /**
         * A description that is active under a view with one wording, its concept active.
         *
         * @param name the description's wording under the view
         * @return the answer
         */
        public static Checked current(Description name) {
            return new Checked(name.conceptNid(), Optional.of(name), List.of(name), true, true);
        }
    }
}

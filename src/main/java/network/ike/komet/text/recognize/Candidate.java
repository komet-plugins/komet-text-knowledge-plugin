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

import java.util.Objects;

/**
 * A concept a stretch of words may name, with the stage that proposed it and how the name that
 * matched stands under the view the text is read under.
 *
 * @param conceptNid the nid of the concept
 * @param stage      the stage that proposed it
 * @param standing   how the name stands under the view: current, unless the stage is
 *                   {@link Stage#RETIRED_NAME}
 */
public record Candidate(long conceptNid, Stage stage, Standing standing) {

    /**
     * Validates the candidate.
     *
     * @throws NullPointerException     if {@code stage} or {@code standing} is null
     * @throws IllegalArgumentException if a candidate of the retired-name stage is current, or a
     *                                  candidate of another stage is not
     */
    public Candidate {
        Objects.requireNonNull(stage, "stage");
        Objects.requireNonNull(standing, "standing");
        if ((stage == Stage.RETIRED_NAME) == (standing == Standing.CURRENT)) {
            throw new IllegalArgumentException("a candidate of the stage " + stage.word() + " cannot be "
                    + standing.words());
        }
    }
}

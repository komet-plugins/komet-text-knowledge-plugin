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

/**
 * What the recognizer found in one text: the stretches that may name a concept, and the words no
 * current name covers, which the concordance report gathers into its gap list.
 *
 * <p>A stretch that matches only a name that is not current under the view, a recognition of the
 * stage {@link Stage#RETIRED_NAME}, is a lead and not a reference: the knowledge base does not
 * name those words under the view. So such a recognition does not make its words covered, and
 * does not by itself give the text a reference. What the description stage reports of a text is
 * therefore the same whatever history the knowledge base contains.</p>
 *
 * @param text         the text that was read
 * @param recognitions the stretches that may name a concept, by start, the longest first at a start
 * @param uncovered    the words no recognition of a current name covers, in order, case folded
 */
public record Reading(String text, List<Recognition> recognitions, List<Word> uncovered) {

    /**
     * A word of the text, with its character offsets, end exclusive.
     *
     * @param start the offset of its first character
     * @param end   the offset just past its last character
     * @param text  the word, case folded
     */
    public record Word(int start, int end, String text) {
    }

    /**
     * Validates the reading and copies its lists.
     *
     * @throws NullPointerException if any component is null
     */
    public Reading {
        Objects.requireNonNull(text, "text");
        recognitions = List.copyOf(recognitions);
        uncovered = List.copyOf(uncovered);
    }

    /**
     * Whether the text has at least one recognition of a name that is current under the view.
     *
     * @return true when a current name was recognized
     */
    public boolean hasReference() {
        for (Recognition recognition : recognitions) {
            if (recognition.stage() != Stage.RETIRED_NAME) {
                return true;
            }
        }
        return false;
    }
}

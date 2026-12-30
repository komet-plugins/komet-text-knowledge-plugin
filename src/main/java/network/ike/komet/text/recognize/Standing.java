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

/**
 * How a name that matched stands under the view its text is read under. The description maps
 * contain every wording of every description, so a match alone says nothing of the view; the
 * STAMP calculator's check of the match gives its standing ({@link ViewCheck}).
 *
 * <p>The order is from the most current to the least: when one concept is named at the same
 * words by several descriptions, the first of their standings is the concept's.</p>
 */
public enum Standing {

    /**
     * The description is active under the view, the words matched are its wording under the
     * view, and its concept is active under the view.
     */
    CURRENT,

    /**
     * The description is active under the view, and the words matched are a wording it had
     * within the view before the one it has there now.
     */
    EARLIER_WORDING,

    /** The description is retired under the view, and the words matched are a wording it had within the view. */
    RETIRED_DESCRIPTION,

    /**
     * The description is active under the view and worded as matched, and the concept it names is
     * retired under the view.
     */
    RETIRED_CONCEPT;

    /**
     * The standing in words, as a report writes it.
     *
     * @return the name in lower case with spaces, {@code earlier wording}
     */
    public String words() {
        return name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
    }
}

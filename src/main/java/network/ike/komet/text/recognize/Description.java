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
 * One wording of a description: the text of one of its versions, with what that version says of
 * the text. A description that was reworded has a wording for each text it has had. The
 * description maps contain every wording, whatever the status, module or path of the versions that
 * carry it, and name the description it is a wording of, so one set of maps is right under every
 * view (ike-lab-documents topic {@code dev-view-free-index}).
 *
 * @param descriptionNid  the nid of the description the text is a version of
 * @param conceptNid      the nid of the concept the description names
 * @param text            the text as the knowledge base contains it
 * @param kind            whether the version is a fully qualified name or a regular name
 * @param caseSignificant whether the text's case must be matched as written; a wording whose case
 *                        is not significant is matched with case folded
 */
public record Description(long descriptionNid, long conceptNid, String text, DescriptionKind kind,
                          boolean caseSignificant) {

    /**
     * Validates the wording.
     *
     * @throws NullPointerException if {@code text} or {@code kind} is null
     */
    public Description {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(kind, "kind");
    }

    /**
     * The words the description stage matches: the text, without the semantic tag that ends a
     * fully qualified name, so "Pupil (body structure)" is matched as "Pupil".
     *
     * @return the words to match
     */
    public String matchText() {
        if (kind == DescriptionKind.FULLY_QUALIFIED_NAME) {
            return withoutSemanticTag(text);
        }
        return text;
    }

    /**
     * A fully qualified name without its semantic tag: the text before the last " (" when the
     * text ends with ")". A name with no tag is returned unchanged.
     *
     * @param fullyQualifiedName the fully qualified name
     * @return the name without its semantic tag
     */
    public static String withoutSemanticTag(String fullyQualifiedName) {
        String trimmed = fullyQualifiedName.strip();
        if (!trimmed.endsWith(")")) {
            return trimmed;
        }
        int open = trimmed.lastIndexOf(" (");
        if (open <= 0) {
            return trimmed;
        }
        return trimmed.substring(0, open).strip();
    }
}

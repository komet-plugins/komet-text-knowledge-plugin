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
package network.ike.komet.text.matches;

import dev.ikm.tinkar.common.id.PublicId;
import network.ike.komet.text.recognize.Description;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.function.LongFunction;

/**
 * A fingerprint of the wordings a matcher read: two runs with equal fingerprints matched against
 * the same wordings of the same descriptions, whatever their data versions say (ike-lab-documents
 * topic {@code dev-conceptification-match-provenance}).
 *
 * <p>It is a SHA-256 digest over one line per wording, its text as matched, its kind, whether its
 * case is significant, its description's public ids and its concept's public ids, the lines
 * sorted, so neither the order the wordings were read in nor the nids a store gave the
 * descriptions and concepts changes it. The maps contain every wording whatever the view, so the
 * fingerprint is of the knowledge base's descriptions through all their history, and the view a
 * run read them under is named beside it.</p>
 */
public final class DescriptionFingerprint {

    /** The prefix that names the digest. */
    public static final String PREFIX = "sha256:";

    private DescriptionFingerprint() {
    }

    /**
     * The fingerprint of a set of wordings.
     *
     * @param descriptions the wordings the matcher read
     * @param publicIdOf   the public id of a description or a concept, by the nid a wording gives
     * @return {@code sha256:} and the digest in hexadecimal
     */
    public static String of(Collection<Description> descriptions, LongFunction<PublicId> publicIdOf) {
        List<String> lines = new ArrayList<>(descriptions.size());
        for (Description description : descriptions) {
            lines.add(description.matchText() + '\t' + description.kind().name() + '\t'
                    + description.caseSignificant() + '\t' + ids(publicIdOf.apply(description.descriptionNid()))
                    + '\t' + ids(publicIdOf.apply(description.conceptNid())));
        }
        lines.sort(null);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (String line : lines) {
                digest.update(line.getBytes(StandardCharsets.UTF_8));
                digest.update((byte) '\n');
            }
            return PREFIX + HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("every Java platform provides SHA-256", e);
        }
    }

    /** A public id's UUIDs, sorted and joined by commas. */
    private static String ids(PublicId publicId) {
        UUID[] uuids = publicId.asUuidArray();
        String[] ids = new String[uuids.length];
        for (int i = 0; i < uuids.length; i++) {
            ids[i] = uuids[i].toString();
        }
        Arrays.sort(ids);
        return String.join(",", ids);
    }
}

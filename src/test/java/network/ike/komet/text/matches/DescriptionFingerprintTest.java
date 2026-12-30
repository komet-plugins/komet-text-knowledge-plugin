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
import dev.ikm.tinkar.common.id.PublicIds;
import network.ike.komet.text.recognize.Description;
import network.ike.komet.text.recognize.DescriptionKind;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.function.LongFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The fingerprint of the wordings a matcher read: the same for the same wordings of the same
 * descriptions, whatever their order or nids, and different when any wording differs, also when
 * only the description it is a wording of does.
 */
class DescriptionFingerprintTest {

    private static final PublicId LIVER = PublicIds.of("6111dc03-0000-4000-8000-000000000001");
    private static final PublicId KIDNEY = PublicIds.of("6111dc03-0000-4000-8000-000000000002");
    private static final PublicId LIVER_NAME = PublicIds.of("6111dc03-0000-4000-8000-000000000011");
    private static final PublicId KIDNEY_NAME = PublicIds.of("6111dc03-0000-4000-8000-000000000012");
    private static final PublicId LIVER_OTHER_NAME = PublicIds.of("6111dc03-0000-4000-8000-000000000013");

    @Test
    void theOrderAndTheNidsDoNotChangeIt() {
        Description a = new Description(11, 1, "Hepatic impairment", DescriptionKind.REGULAR_NAME, false);
        Description b = new Description(12, 2, "Renal impairment", DescriptionKind.REGULAR_NAME, false);
        String one = DescriptionFingerprint.of(List.of(a, b),
                ids(Map.of(1L, LIVER, 2L, KIDNEY, 11L, LIVER_NAME, 12L, KIDNEY_NAME)));
        Description c = new Description(120, 20, "Renal impairment", DescriptionKind.REGULAR_NAME, false);
        Description d = new Description(110, 10, "Hepatic impairment", DescriptionKind.REGULAR_NAME, false);
        assertEquals(one, DescriptionFingerprint.of(List.of(c, d),
                ids(Map.of(10L, LIVER, 20L, KIDNEY, 110L, LIVER_NAME, 120L, KIDNEY_NAME))));
        assertTrue(one.startsWith(DescriptionFingerprint.PREFIX));
        assertEquals(DescriptionFingerprint.PREFIX.length() + 64, one.length());
    }

    @Test
    void anyDifferenceInADescriptionChangesIt() {
        LongFunction<PublicId> ids = ids(Map.of(1L, LIVER, 2L, KIDNEY, 11L, LIVER_NAME, 13L, LIVER_OTHER_NAME));
        String base = DescriptionFingerprint.of(List.of(new Description(11, 1, "Hepatic impairment", DescriptionKind.REGULAR_NAME, false)), ids);
        assertNotEquals(base, DescriptionFingerprint.of(List.of(new Description(11, 1, "Hepatic impairments", DescriptionKind.REGULAR_NAME, false)), ids));
        assertNotEquals(base, DescriptionFingerprint.of(List.of(new Description(11, 1, "Hepatic impairment", DescriptionKind.FULLY_QUALIFIED_NAME, false)), ids));
        assertNotEquals(base, DescriptionFingerprint.of(List.of(new Description(11, 1, "Hepatic impairment", DescriptionKind.REGULAR_NAME, true)), ids));
        assertNotEquals(base, DescriptionFingerprint.of(List.of(new Description(11, 2, "Hepatic impairment", DescriptionKind.REGULAR_NAME, false)), ids));
        assertNotEquals(base, DescriptionFingerprint.of(List.of(new Description(13, 1, "Hepatic impairment", DescriptionKind.REGULAR_NAME, false)), ids),
                "the same words of the same concept, as a wording of another description");
    }

    @Test
    void anEarlierWordingOfADescriptionChangesIt() {
        LongFunction<PublicId> ids = ids(Map.of(1L, LIVER, 11L, LIVER_NAME));
        Description now = new Description(11, 1, "Hepatic impairment", DescriptionKind.REGULAR_NAME, false);
        Description before = new Description(11, 1, "Liver impairment", DescriptionKind.REGULAR_NAME, false);
        assertNotEquals(DescriptionFingerprint.of(List.of(now), ids), DescriptionFingerprint.of(List.of(now, before), ids));
    }

    private static LongFunction<PublicId> ids(Map<Long, PublicId> byNid) {
        return byNid::get;
    }
}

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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A view written out by a test: what the view says of each description, stated one description
 * at a time, with no store. A description the test says nothing of is not within the view.
 */
public final class TestView implements ViewCheck {

    private final Map<Long, List<Checked>> answers = new HashMap<>();

    /**
     * A view in which every wording given is its description's wording now, each description and
     * each concept active.
     *
     * @param names the wordings, one for each description
     * @return the view
     */
    public static TestView allCurrent(List<Description> names) {
        return new TestView().current(names.toArray(Description[]::new));
    }

    /**
     * States that descriptions are active under the view with one wording each, their concepts active.
     *
     * @param names each description's wording
     * @return this view
     */
    public TestView current(Description... names) {
        for (Description name : names) {
            answers.put(name.descriptionNid(), List.of(Checked.current(name)));
        }
        return this;
    }

    /**
     * States that a description is retired under the view.
     *
     * @param name the wording of its latest version, which is inactive
     * @return this view
     */
    public TestView retired(Description name) {
        answers.put(name.descriptionNid(),
                List.of(new Checked(name.conceptNid(), Optional.of(name), List.of(name), false, true)));
        return this;
    }

    /**
     * States that a description is active under the view and was worded otherwise within it before.
     *
     * @param now    its wording under the view now
     * @param before the wordings it had within the view before
     * @return this view
     */
    public TestView reworded(Description now, Description... before) {
        List<Description> wordings = new ArrayList<>(List.of(before));
        wordings.add(now);
        answers.put(now.descriptionNid(),
                List.of(new Checked(now.conceptNid(), Optional.of(now), wordings, true, true)));
        return this;
    }

    /**
     * States that a description is active under the view and its concept is retired under it.
     *
     * @param name the description's wording
     * @return this view
     */
    public TestView ofARetiredConcept(Description name) {
        answers.put(name.descriptionNid(),
                List.of(new Checked(name.conceptNid(), Optional.of(name), List.of(name), true, false)));
        return this;
    }

    /**
     * States that the view's latest versions of a description contradict one another.
     *
     * @param descriptionNid the description
     * @param each           what each of the latest versions says
     * @return this view
     */
    public TestView contradicting(long descriptionNid, Checked... each) {
        answers.put(descriptionNid, List.of(each));
        return this;
    }

    @Override
    public List<Checked> check(long descriptionNid) {
        return answers.getOrDefault(descriptionNid, List.of());
    }
}

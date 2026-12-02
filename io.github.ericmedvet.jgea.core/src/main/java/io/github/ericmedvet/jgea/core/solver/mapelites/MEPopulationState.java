/*-
 * ========================LICENSE_START=================================
 * jgea-core
 * %%
 * Copyright (C) 2018 - 2026 Eric Medvet
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * =========================LICENSE_END==================================
 */
package io.github.ericmedvet.jgea.core.solver.mapelites;

import io.github.ericmedvet.jgea.core.order.PartialComparator;
import io.github.ericmedvet.jgea.core.order.PartiallyOrderedCollection;
import io.github.ericmedvet.jgea.core.problem.QualityBasedProblem;
import io.github.ericmedvet.jgea.core.solver.Individual;
import io.github.ericmedvet.jgea.core.solver.POCPopulationState;
import io.github.ericmedvet.jgea.core.solver.State;
import io.github.ericmedvet.jgea.core.solver.mapelites.archive.NumericalKeyArchive;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.function.Predicate;

public interface MEPopulationState<G, S, Q, I extends Individual<G, S, Q>, P extends QualityBasedProblem<S, Q>> extends POCPopulationState<I, G, S, Q, P> {
  NumericalKeyArchive<I, I> archive();

  static <G, S, Q, I extends Individual<G, S, Q>, P extends QualityBasedProblem<S, Q>> MEPopulationState<G, S, Q, I, P> empty(
      P problem,
      Predicate<State<?, ?>> stopCondition,
      NumericalKeyArchive<I, I> archive
  ) {
    return of(
        LocalDateTime.now(),
        0,
        0,
        problem,
        stopCondition,
        0,
        0,
        archive
    );
  }

  static <G, S, Q, I extends Individual<G, S, Q>, P extends QualityBasedProblem<S, Q>> MEPopulationState<G, S, Q, I, P> of(
      LocalDateTime startingDateTime,
      long elapsedMillis,
      long nOfIterations,
      P problem,
      Predicate<State<?, ?>> stopCondition,
      long nOfBirths,
      long nOfQualityEvaluations,
      NumericalKeyArchive<I, I> archive
  ) {
    PartialComparator<? super I> comparator = problem.qualityComparator()
        .comparing(Individual::quality);
    record HardState<G, S, Q, I extends Individual<G, S, Q>, P extends QualityBasedProblem<S, Q>>(
        LocalDateTime startingDateTime,
        long elapsedMillis,
        long nOfIterations,
        P problem,
        Predicate<State<?, ?>> stopCondition,
        long nOfBirths,
        long nOfQualityEvaluations,
        PartiallyOrderedCollection<I> pocPopulation,
        NumericalKeyArchive<I, I> archive
    ) implements MEPopulationState<G, S, Q, I, P> {}
    return new HardState<>(
        startingDateTime,
        elapsedMillis,
        nOfIterations,
        problem,
        stopCondition,
        nOfBirths,
        nOfQualityEvaluations,
        PartiallyOrderedCollection.from(archive.contents(), comparator),
        archive
    );
  }

  default MEPopulationState<G, S, Q, I, P> updatedWithIteration(
      long nOfNewBirths,
      long nOfNewQualityEvaluations,
      NumericalKeyArchive<I, I> archive
  ) {
    return of(
        startingDateTime(),
        ChronoUnit.MILLIS.between(startingDateTime(), LocalDateTime.now()),
        nOfIterations() + 1,
        problem(),
        stopCondition(),
        nOfBirths() + nOfNewBirths,
        nOfQualityEvaluations() + nOfNewQualityEvaluations,
        archive
    );
  }

  @Override
  default MEPopulationState<G, S, Q, I, P> updatedWithProblem(P problem) {
    return of(
        startingDateTime(),
        elapsedMillis(),
        nOfIterations(),
        problem,
        stopCondition(),
        nOfBirths(),
        nOfQualityEvaluations(),
        archive()
    );
  }
}
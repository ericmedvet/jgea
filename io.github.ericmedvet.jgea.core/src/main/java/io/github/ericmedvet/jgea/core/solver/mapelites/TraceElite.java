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

import io.github.ericmedvet.jgea.core.Factory;
import io.github.ericmedvet.jgea.core.operator.Mutation;
import io.github.ericmedvet.jgea.core.order.PartialComparator;
import io.github.ericmedvet.jgea.core.order.PartialComparator.PartialComparatorOutcome;
import io.github.ericmedvet.jgea.core.problem.QualityBasedProblem;
import io.github.ericmedvet.jgea.core.solver.AbstractPopulationBasedIterativeSolver;
import io.github.ericmedvet.jgea.core.solver.Individual;
import io.github.ericmedvet.jgea.core.solver.SolverException;
import io.github.ericmedvet.jgea.core.solver.mapelites.archive.NumericalKeyArchive;
import io.github.ericmedvet.jgea.core.solver.mapelites.archive.NumericalKeyArchive.Provider;
import io.github.ericmedvet.jgea.core.util.Misc;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;
import java.util.stream.IntStream;

public class TraceElite<G, S, Q> extends AbstractPopulationBasedIterativeSolver<MEPopulationState<G, S, Q, Individual<G, S, Q>, QualityBasedProblem<S, Q>>, QualityBasedProblem<S, Q>, Individual<G, S, Q>, G, S, Q> {

  private final int populationSize;
  private final Mutation<G> mutation;
  private final Function<Individual<G, S, Q>, Collection<List<Number>>> descriptor;
  private final NumericalKeyArchive.Provider archiveProvider;

  public TraceElite(
      Function<? super G, ? extends S> solutionMapper,
      Factory<? extends G> genotypeFactory,
      Predicate<? super MEPopulationState<G, S, Q, Individual<G, S, Q>, QualityBasedProblem<S, Q>>> stopCondition,
      Mutation<G> mutation,
      int populationSize,
      Function<Individual<G, S, Q>, Collection<List<Number>>> descriptor,
      Provider archiveProvider,
      List<PartialComparator<? super Individual<G, S, Q>>> additionalIndividualComparators
  ) {
    super(solutionMapper, genotypeFactory, stopCondition, false, additionalIndividualComparators);
    this.populationSize = populationSize;
    this.mutation = mutation;
    this.descriptor = descriptor;
    this.archiveProvider = archiveProvider;
  }

  @Override
  public MEPopulationState<G, S, Q, Individual<G, S, Q>, QualityBasedProblem<S, Q>> init(
      QualityBasedProblem<S, Q> problem,
      RandomGenerator random,
      Executor executor
  ) throws SolverException {
    //build one individual for getting the arity of the descriptor for building the archive
    Individual<G, S, Q> sampleIndividual = Individual.from(
        new ChildGenotype<>(0, genotypeFactory.independent().build(random), List.of()),
        solutionMapper,
        problem.qualityFunction(),
        0
    );
    Collection<List<Number>> descriptorPoints = descriptor.apply(sampleIndividual);
    if (descriptorPoints.isEmpty()) {
      throw new SolverException(
          "Unable to find descriptor point dimension: no descriptor points from the sample genotype"
      );
    }
    List<Number> point = Misc.first(descriptorPoints);
    //instantiate archive
    NumericalKeyArchive<Individual<G, S, Q>, Individual<G, S, Q>> archive = archiveProvider.provide(
        point.size(),
        partialComparator(problem).firstIs(PartialComparatorOutcome.BEFORE)
    );
    if (archive.arity() != point.size()) {
      throw new SolverException(
          "Archive and descriptor point dimension do not matches: %d vs. %d".formatted(
              archive.arity(),
              point.size()
          )
      );
    }
    MEPopulationState<G, S, Q, Individual<G, S, Q>, QualityBasedProblem<S, Q>> newState = MEPopulationState.empty(
        problem,
        stopCondition(),
        archive
    );
    // create new population
    AtomicLong counter = new AtomicLong(0);
    Collection<DescriptedIndividual<G, S, Q>> newDescriptedIndividuals = Misc.parallelCall(
        Misc.triMapTasks(
            genotypeFactory.build(populationSize, random)
                .stream()
                .map(g -> new ChildGenotype<>(counter.getAndIncrement(), g, List.of()))
                .toList(),
            (cg, s, _) -> {
              Individual<G, S, Q> individual = Individual.from(
                  cg,
                  solutionMapper,
                  s.problem().qualityFunction(),
                  s.nOfIterations()
              );
              return new DescriptedIndividual<>(
                  individual,
                  descriptor.apply(individual)
                      .stream()
                      .map(ps -> ps.stream().map(Number::doubleValue).toList())
                      .toList()
              );
            },
            newState,
            random
        ),
        executor
    );
    // update archive
    BiPredicate<? super Individual<G, S, Q>, ? super Individual<G, S, Q>> predicate = partialComparator(
        problem
    ).secondIs(PartialComparatorOutcome.BEFORE).negate();
    newDescriptedIndividuals
        .forEach(
            di -> di.descriptorPoints
                .forEach(dp -> newState.archive().putIf(dp, di.individual, predicate))
        );
    return newState.updatedWithIteration(
        populationSize,
        populationSize,
        newState.archive()
    );
  }

  @Override
  public MEPopulationState<G, S, Q, Individual<G, S, Q>, QualityBasedProblem<S, Q>> update(
      RandomGenerator random,
      Executor executor,
      MEPopulationState<G, S, Q, Individual<G, S, Q>, QualityBasedProblem<S, Q>> state
  ) throws SolverException {
    AtomicLong counter = new AtomicLong(state.nOfBirths());
    // create offspring
    Collection<Individual<G, S, Q>> individuals = state.archive().contents();
    Collection<DescriptedIndividual<G, S, Q>> newDescriptedIndividuals = Misc.parallelCall(
        Misc.triMapTasks(
            IntStream.range(0, populationSize)
                .mapToObj(j -> Misc.pickRandomly(individuals, random))
                .map(
                    p -> new ChildGenotype<>(
                        counter.getAndIncrement(),
                        mutation.mutate(p.genotype(), random),
                        List.of(p.id())
                    )
                )
                .toList(),
            (cg, s, _) -> {
              Individual<G, S, Q> individual = Individual.from(
                  cg,
                  solutionMapper,
                  s.problem().qualityFunction(),
                  s.nOfIterations()
              );
              return new DescriptedIndividual<>(
                  individual,
                  descriptor.apply(individual)
                      .stream()
                      .map(ps -> ps.stream().map(Number::doubleValue).toList())
                      .toList()
              );
            },
            state,
            random
        ),
        executor
    );
    // update archive
    BiPredicate<? super Individual<G, S, Q>, ? super Individual<G, S, Q>> predicate = partialComparator(
        state.problem()
    ).secondIs(PartialComparatorOutcome.BEFORE).negate();
    newDescriptedIndividuals
        .forEach(
            di -> di.descriptorPoints
                .forEach(dp -> state.archive().putIf(dp, di.individual, predicate))
        );
    return state.updatedWithIteration(
        populationSize,
        populationSize,
        state.archive()
    );

  }

  private record DescriptedIndividual<G, S, Q>(
      Individual<G, S, Q> individual, Collection<List<Double>> descriptorPoints
  ) {

  }
}
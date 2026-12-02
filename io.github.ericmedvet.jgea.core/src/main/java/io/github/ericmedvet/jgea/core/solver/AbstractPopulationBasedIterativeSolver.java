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

package io.github.ericmedvet.jgea.core.solver;

import io.github.ericmedvet.jgea.core.Factory;
import io.github.ericmedvet.jgea.core.order.PartialComparator;
import io.github.ericmedvet.jgea.core.problem.QualityBasedProblem;
import io.github.ericmedvet.jgea.core.problem.TotalOrderQualityBasedProblem;
import io.github.ericmedvet.jgea.core.util.Misc;
import io.github.ericmedvet.jnb.datastructure.TriFunction;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;
import java.util.stream.Stream;

public abstract class AbstractPopulationBasedIterativeSolver<T extends POCPopulationState<I, G, S, Q, P>, P extends QualityBasedProblem<S, Q>, I extends Individual<G, S, Q>, G, S, Q> implements IterativeSolver<T, P, S> {

  protected final Function<? super G, ? extends S> solutionMapper;
  protected final Factory<? extends G> genotypeFactory;
  protected final boolean remap;
  protected final List<PartialComparator<? super I>> additionalIndividualComparators;
  private final Predicate<? super T> stopCondition;

  public AbstractPopulationBasedIterativeSolver(
      Function<? super G, ? extends S> solutionMapper,
      Factory<? extends G> genotypeFactory,
      Predicate<? super T> stopCondition,
      boolean remap,
      List<PartialComparator<? super I>> additionalIndividualComparators
  ) {
    this.solutionMapper = solutionMapper;
    this.genotypeFactory = genotypeFactory;
    this.stopCondition = stopCondition;
    this.remap = remap;
    this.additionalIndividualComparators = additionalIndividualComparators;
  }

  protected static <P extends TotalOrderQualityBasedProblem<?, Q>, I extends Individual<?, ?, Q>, Q> Comparator<? super I> comparator(
      P problem
  ) {
    return (i1, i2) -> problem.totalOrderComparator().compare(i1.quality(), i2.quality());
  }

  protected static <T extends POCPopulationState<I, G, S, Q, P>, P extends QualityBasedProblem<S, Q>, I extends Individual<G, S, Q>, G, S, Q> Collection<Callable<I>> mapTasks(
      Collection<ChildGenotype<G>> childGenotypes,
      TriFunction<ChildGenotype<G>, T, RandomGenerator, I> mapper,
      T state,
      RandomGenerator random
  ) {
    return childGenotypes.stream()
        .map(tmg -> (Callable<I>) () -> mapper.apply(tmg, state, random))
        .toList();
  }

  protected static <T extends POCPopulationState<I, G, S, Q, P>, P extends QualityBasedProblem<S, Q>, I extends Individual<G, S, Q>, G, S, Q> Collection<Callable<I>> remapTasks(
      Collection<I> individuals,
      TriFunction<I, T, RandomGenerator, I> mapper,
      T state,
      RandomGenerator random
  ) {
    return individuals.stream()
        .map(i -> (Callable<I>) () -> mapper.apply(i, state, random))
        .toList();
  }

  @Override
  public Collection<S> extractSolutions(
      P problem,
      RandomGenerator random,
      Executor executor,
      T state
  ) {
    return state.pocPopulation().firsts().stream().map(Individual::solution).toList();
  }

  protected Collection<I> mapAll(
      Collection<ChildGenotype<G>> childGenotypes,
      TriFunction<ChildGenotype<G>, T, RandomGenerator, I> mapper,
      Collection<I> individuals,
      TriFunction<I, T, RandomGenerator, I> remapper,
      T state,
      RandomGenerator random,
      Executor executor
  ) throws SolverException {
    if (!remap) {
      return Stream.concat(
          Misc.parallelCall(mapTasks(childGenotypes, mapper, state, random), executor).stream(),
          individuals.stream()
      )
          .toList();
    }
    return Misc.parallelCall(
        Stream.concat(
            mapTasks(childGenotypes, mapper, state, random).stream(),
            remapTasks(individuals, remapper, state, random).stream()
        )
            .toList(),
        executor
    );
  }

  protected PartialComparator<? super I> partialComparator(
      P problem
  ) {
    PartialComparator<? super I> basePC = problem.qualityComparator().comparing(Individual::quality);
    if (additionalIndividualComparators.isEmpty()) {
      return basePC;
    }
    List<PartialComparator<? super I>> allPCs = Stream.concat(
        Stream.of(basePC),
        additionalIndividualComparators.stream()
    ).toList();
    return PartialComparator.from(allPCs);
  }

  protected Predicate<State<?, ?>> stopCondition() {
    //noinspection unchecked
    return (Predicate<State<?, ?>>) stopCondition;
  }

  @Override
  public boolean terminate(RandomGenerator random, Executor executor, T state) {
    return stopCondition.test(state);
  }

  public record ChildGenotype<G>(long id, G genotype, Collection<Long> parentIds) {

  }
}
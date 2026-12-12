/*-
 * ========================LICENSE_START=================================
 * jgea-experimenter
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

package io.github.ericmedvet.jgea.experimenter.builders;

import io.github.ericmedvet.jgea.core.InvertibleMapper;
import io.github.ericmedvet.jgea.core.order.PartialComparator;
import io.github.ericmedvet.jgea.core.order.PartialComparator.PartialComparatorOutcome;
import io.github.ericmedvet.jgea.core.problem.BehaviorBasedProblem;
import io.github.ericmedvet.jgea.core.problem.MultiTargetProblem;
import io.github.ericmedvet.jgea.core.problem.Problem;
import io.github.ericmedvet.jgea.core.problem.QualityBasedProblem;
import io.github.ericmedvet.jgea.core.representation.programsynthesis.ttpn.Network;
import io.github.ericmedvet.jgea.core.representation.sequence.bit.BitString;
import io.github.ericmedvet.jgea.core.representation.sequence.integer.IntString;
import io.github.ericmedvet.jgea.core.representation.tree.bool.BooleanTreeUtils;
import io.github.ericmedvet.jgea.core.representation.tree.numeric.Element;
import io.github.ericmedvet.jgea.core.representation.tree.numeric.Element.Variable;
import io.github.ericmedvet.jgea.core.representation.tree.numeric.NumericTreeUtils;
import io.github.ericmedvet.jgea.core.representation.tree.numeric.TreeBasedUnivariateRealFunction;
import io.github.ericmedvet.jgea.core.solver.Individual;
import io.github.ericmedvet.jgea.core.solver.MultiFidelityPOCPopulationState;
import io.github.ericmedvet.jgea.core.solver.POCPopulationState;
import io.github.ericmedvet.jgea.core.solver.State;
import io.github.ericmedvet.jgea.core.solver.cabea.GridPopulationState;
import io.github.ericmedvet.jgea.core.solver.mapelites.CoMEPopulationState;
import io.github.ericmedvet.jgea.core.solver.mapelites.MAMEPopulationState;
import io.github.ericmedvet.jgea.core.solver.mapelites.MEIndividual;
import io.github.ericmedvet.jgea.core.solver.mapelites.MEPopulationState;
import io.github.ericmedvet.jgea.core.solver.mapelites.MultiFidelityMEPopulationState;
import io.github.ericmedvet.jgea.core.solver.mapelites.MultiFidelityMEPopulationState.LocalState;
import io.github.ericmedvet.jgea.core.solver.mapelites.archive.Archive;
import io.github.ericmedvet.jgea.core.solver.mapelites.archive.NumericalKeyArchive;
import io.github.ericmedvet.jgea.core.solver.mapelites.archive.TwoDKeyArchive;
import io.github.ericmedvet.jgea.core.util.Misc;
import io.github.ericmedvet.jgea.core.util.Progress;
import io.github.ericmedvet.jgea.core.util.TextPlotter;
import io.github.ericmedvet.jgea.experimenter.Experiment;
import io.github.ericmedvet.jgea.experimenter.Run;
import io.github.ericmedvet.jgea.experimenter.listener.GlobalProgressMonitor;
import io.github.ericmedvet.jnb.core.Alias;
import io.github.ericmedvet.jnb.core.Cacheable;
import io.github.ericmedvet.jnb.core.Discoverable;
import io.github.ericmedvet.jnb.core.Param;
import io.github.ericmedvet.jnb.datastructure.*;
import io.github.ericmedvet.jsdynsym.core.numerical.MultivariateRealFunction;
import io.github.ericmedvet.jsdynsym.core.numerical.named.NamedUnivariateRealFunction;
import io.github.ericmedvet.jviz.core.geometry.Polygon;
import java.util.*;
import java.util.Map.Entry;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

@Discoverable(prefixTemplate = "ea.function|f")
public class Functions {

  private Functions() {
  }

  @Cacheable
  public static <X, I extends Individual<G, S, Q>, G, S, Q> NamedFunction<X, Collection<I>> all(
      @Param(value = "of", dNPM = "f.identity()") Function<X, POCPopulationState<I, G, S, Q, ?>> beforeF
  ) {
    Function<POCPopulationState<I, G, S, Q, ?>, Collection<I>> f = state -> state.pocPopulation()
        .all();
    return NamedFunction.from(f, "all").compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Double> archiveAreaCoverage(
      @Param(value = "of", dNPM = "f.identity()") Function<X, TwoDKeyArchive<?, ?>> beforeF,
      @Param(value = "format", dS = "%4.2f") String format,
      @Param(value = "name", iS = "area.coverage") String name,
      @Param(value = "unique", dB = true) boolean unique
  ) {
    Function<TwoDKeyArchive<?, ?>, Double> f;
    if (unique) {
      f = archive -> {
        double distinctNonEmpty = archive.localizedContents()
            .entrySet()
            .stream()
            .filter(e -> e.getValue() != null)
            .collect(
                Collectors.groupingBy(
                    Entry::getValue,
                    Collectors.averagingDouble(e -> e.getKey().area())
                )
            )
            .values()
            .stream()
            .mapToDouble(v -> v)
            .sum();
        double all = archive.localizedContents().keySet().stream().mapToDouble(Polygon::area).sum();
        return distinctNonEmpty / all;
      };
    } else {
      f = TwoDKeyArchive::areaCoverage;
    }
    return FormattedNamedFunction.from(f, format, name).compose(beforeF);
  }

  @Cacheable
  public static <X, T> FormattedNamedFunction<X, Collection<T>> archiveContents(
      @Param(value = "of", dNPM = "f.identity()") Function<X, Archive<?, ?, T>> beforeF,
      @Param(value = "format", dS = "%4.2f") String format
  ) {
    Function<Archive<?, ?, T>, Collection<T>> f = Archive::contents;
    return FormattedNamedFunction.from(f, format, "contents").compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Double> archiveCoverage(
      @Param(value = "of", dNPM = "f.identity()") Function<X, Archive<?, ?, ?>> beforeF,
      @Param(value = "format", dS = "%4.2f") String format,
      @Param(value = "name", iS = "coverage") String name,
      @Param(value = "unique", dB = true) boolean unique
  ) {
    Function<Archive<?, ?, ?>, Double> f;
    if (unique) {
      f = archive -> (double) archive.contents().stream().distinct().count() / (double) archive.capacity();
    } else {
      f = Archive::coverage;
    }
    return FormattedNamedFunction.from(f, format, name).compose(beforeF);
  }

  @Cacheable
  public static <X, T> NamedFunction<X, Map<Polygon, T>> archiveToPolygons(
      @Param(value = "of", dNPM = "f.identity()") Function<X, TwoDKeyArchive<?, T>> beforeF
  ) {
    Function<TwoDKeyArchive<?, T>, Map<Polygon, T>> f = TwoDKeyArchive::localizedContents;
    return NamedFunction.from(f, "polygons").compose(beforeF);
  }

  @Cacheable
  public static <X, C> FormattedNamedFunction<X, Double> areaQdScore(
      @Param(value = "of", dNPM = "f.identity()") Function<X, TwoDKeyArchive<?, C>> beforeF,
      @Param(value = "qFunction", dNPM = "ea.f.quality()") Function<C, Double> qFunction,
      @Param(value = "format", dS = "%f") String format,
      @Param(value = "name", iS = "area.qd.score[{qFunction.name}]") String name,
      @Param(value = "unique", dB = true) boolean unique
  ) {
    Function<TwoDKeyArchive<?, C>, Double> f = archive -> {
      double totArea = archive.localizedContents()
          .keySet()
          .stream()
          .mapToDouble(Polygon::area)
          .sum();
      double sum;
      if (unique) {
        sum = archive.localizedContents()
            .entrySet()
            .stream()
            .filter(e -> e.getValue() != null)
            .collect(
                Collectors.groupingBy(
                    Entry::getValue,
                    Collectors.averagingDouble(e -> e.getKey().area())
                )
            )
            .entrySet()
            .stream()
            .mapToDouble(e -> qFunction.apply(e.getKey()) * e.getValue())
            .sum();
      } else {
        sum = archive.localizedContents()
            .entrySet()
            .stream()
            .mapToDouble(e -> e.getKey().area() * qFunction.apply(e.getValue()))
            .sum();
      }
      return sum / totArea;
    };
    return FormattedNamedFunction.from(
        f,
        format.equals("%f") ? FormattedFunction.format(qFunction) : format,
        name
    ).compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Double> asDouble(
      @Param(value = "of", dNPM = "f.identity()") Function<X, String> beforeF,
      @Param(value = "format", dS = "%s") String format
  ) {
    Function<String, Double> f = Double::parseDouble;
    return FormattedNamedFunction.from(f, format, NamedFunction.UNNAMED_NAME).compose(beforeF);
  }

  @Cacheable
  public static <X, B> FormattedNamedFunction<X, B> behavior(
      @Param(value = "of", dNPM = "f.identity()") Function<X, BehaviorBasedProblem.Outcome<B, ?>> beforeF,
      @Param(value = "format", dS = "%s") String format
  ) {
    Function<BehaviorBasedProblem.Outcome<B, ?>, B> f = BehaviorBasedProblem.Outcome::behavior;
    return FormattedNamedFunction.from(f, format, "behavior").compose(beforeF);
  }

  @Cacheable
  public static <X, BQ> FormattedNamedFunction<X, BQ> behaviorQuality(
      @Param(value = "of", dNPM = "f.identity()") Function<X, BehaviorBasedProblem.Outcome<?, BQ>> beforeF,
      @Param(value = "format", dS = "%s") String format
  ) {
    Function<BehaviorBasedProblem.Outcome<?, BQ>, BQ> f = BehaviorBasedProblem.Outcome::behaviorQuality;
    return FormattedNamedFunction.from(f, format, "behavior.quality").compose(beforeF);
  }

  @Cacheable
  public static <X, I extends Individual<G, S, Q>, G, S, Q> NamedFunction<X, I> best(
      @Param(value = "of", dNPM = "f.identity()") Function<X, POCPopulationState<I, G, S, Q, ?>> beforeF
  ) {
    Function<POCPopulationState<I, G, S, Q, ?>, I> f = state -> state.pocPopulation()
        .firsts()
        .iterator()
        .next();
    return NamedFunction.from(f, "best").compose(beforeF);
  }

  @Cacheable
  public static <X> NamedFunction<X, BitString> bsSlice(
      @Param("from") double from,
      @Param("to") double to,
      @Param(value = "relative", dB = true) boolean relative,
      @Param(value = "of", dNPM = "f.identity()") Function<X, BitString> beforeF,
      @Param(value = "name", iS = "[{from}-{to}]") String name
  ) {
    Function<BitString, BitString> f = bs -> bs.slice(
        (int) Math.clamp(relative ? (from * bs.size()) : from, 0, bs.size() - 1),
        (int) Math.clamp(relative ? (to * bs.size()) : to, 0, bs.size())
    );
    return NamedFunction.from(f, name).compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Integer> bsToInt(
      @Param(value = "of", dNPM = "f.identity()") Function<X, BitString> beforeF,
      @Param(value = "name", iS = "to.int") String name,
      @Param(value = "format", dS = "%d") String format
  ) {
    Function<BitString, Integer> f = BitString::toInt;
    return FormattedNamedFunction.from(f, name, format).compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Double> bsToUnitDouble(
      @Param(value = "of", dNPM = "f.identity()") Function<X, BitString> beforeF,
      @Param(value = "name", iS = "to.unit.double") String name,
      @Param(value = "format", dS = "%.3f") String format
  ) {
    Function<BitString, Double> f = BitString::toUnitDouble;
    return FormattedNamedFunction.from(f, name, format).compose(beforeF);
  }

  @Cacheable
  public static <X, G, S, Q> NamedFunction<X, NumericalKeyArchive<? extends MEIndividual<G, S, Q>, ? extends MEIndividual<G, S, Q>>> coMeArchive1(
      @Param(value = "of", dNPM = "f.identity()") Function<X, CoMEPopulationState<G, ?, S, ?, ?, Q, ?>> beforeF
  ) {
    Function<CoMEPopulationState<G, ?, S, ?, ?, Q, ?>, NumericalKeyArchive<? extends MEIndividual<G, S, Q>, ? extends MEIndividual<G, S, Q>>> f = CoMEPopulationState::archive1;
    return NamedFunction.from(f, "archive1").compose(beforeF);
  }

  @Cacheable
  public static <X, G, S, Q> NamedFunction<X, NumericalKeyArchive<? extends MEIndividual<G, S, Q>, ? extends MEIndividual<G, S, Q>>> coMeArchive2(
      @Param(value = "of", dNPM = "f.identity()") Function<X, CoMEPopulationState<?, G, ?, S, ?, Q, ?>> beforeF
  ) {
    Function<CoMEPopulationState<?, G, ?, S, ?, Q, ?>, NumericalKeyArchive<? extends MEIndividual<G, S, Q>, ? extends MEIndividual<G, S, Q>>> f = CoMEPopulationState::archive2;
    return NamedFunction.from(f, "archive2").compose(beforeF);
  }

  @Cacheable
  public static <X> NamedFunction<X, Map<List<Double>, List<Double>>> coMeStrategy1Field(
      @Param(value = "of", dNPM = "f.identity()") Function<X, CoMEPopulationState<?, ?, ?, ?, ?, ?, ?>> beforeF,
      @Param(value = "relative", dB = true) boolean relative
  ) {
    Function<CoMEPopulationState<?, ?, ?, ?, ?, ?, ?>, Map<List<Double>, List<Double>>> f = state -> state.strategy1()
        .asField(state.archive1().valuedKeys(), relative);
    return NamedFunction.from(f, "coMe.strategy1.field").compose(beforeF);
  }

  @Cacheable
  public static <X> NamedFunction<X, Map<List<Double>, List<Double>>> coMeStrategy2Field(
      @Param(value = "of", dNPM = "f.identity()") Function<X, CoMEPopulationState<?, ?, ?, ?, ?, ?, ?>> beforeF,
      @Param(value = "relative", dB = true) boolean relative
  ) {
    Function<CoMEPopulationState<?, ?, ?, ?, ?, ?, ?>, Map<List<Double>, List<Double>>> f = state -> state.strategy2()
        .asField(state.archive2().valuedKeys(), relative);
    return NamedFunction.from(f, "coMe.strategy2.field").compose(beforeF);
  }

  @Cacheable
  public static <X, G, S, Q, I extends Individual<G, S, Q>> NamedFunction<X, NumericalKeyArchive<MEIndividual<G, S, Q>, MEIndividual<G, S, Q>>> computedArchive(
      @Param(value = "of", dNPM = "f.identity()") Function<X, Collection<I>> beforeF,
      @Param("descriptors") List<Function<Individual<G, S, Q>, Number>> descriptors,
      @Param("archive") NumericalKeyArchive.Provider archiveProvider,
      @Param(value = "qComparator", dNPM = "ea.f.qualityComparator(of = ea.f.problem())") Function<X, PartialComparator<? super Q>> qPartialComparatorFunction
  ) {
    Function<X, NumericalKeyArchive<MEIndividual<G, S, Q>, MEIndividual<G, S, Q>>> f = x -> {
      Collection<I> is = beforeF.apply(x);
      PartialComparator<MEIndividual<G, S, Q>> partialComparator = qPartialComparatorFunction.apply(
          x
      ).comparing(Individual::quality);
      NumericalKeyArchive<MEIndividual<G, S, Q>, MEIndividual<G, S, Q>> archive = archiveProvider.provide(
          descriptors.size(),
          partialComparator.firstIs(PartialComparatorOutcome.BEFORE)
      );
      is.stream()
          .map(i -> MEIndividual.from(i, descriptors))
          .forEach(
              i -> archive.putIf(
                  i.descriptorValues(),
                  i,
                  partialComparator.secondIs(PartialComparatorOutcome.BEFORE).negate()
              )
          );
      return archive;
    };
    return NamedFunction.from(f, "computed.archive");
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Double> crossEpistasis(
      @Param(value = "of", dNPM = "f.identity()") Function<X, IntString> beforeF,
      @Param(value = "startOffset", dI = 0) int startOffset,
      @Param(value = "endOffset", dI = 0) int endOffset,
      @Param(value = "splitOffset", dI = 0) int splitOffset,
      @Param(value = "format", dS = "%5.3f") String format
  ) {
    Function<IntString, Double> f = is -> {
      List<Integer> indexes = is.genes().subList(startOffset, is.genes().size() - endOffset);
      List<Integer> leftIndexes = indexes.subList(0, splitOffset);
      List<Integer> rightIndexes = indexes.subList(splitOffset, indexes.size());
      Set<Integer> commonIndexes = new HashSet<>(leftIndexes);
      commonIndexes.retainAll(rightIndexes);
      double leftRate = (double) commonIndexes.size() / (double) leftIndexes.size();
      double rightRate = (double) commonIndexes.size() / (double) rightIndexes.size();
      return (leftRate + rightRate) / 2d;
    };
    return FormattedNamedFunction.from(
        f,
        format,
        "cross.epistasis[%d;%d;%d]".formatted(startOffset, endOffset, splitOffset)
    ).compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Double> cumulativeFidelity(
      @Param(value = "of", dNPM = "f.identity()") Function<X, POCPopulationState<?, ?, ?, ?, ?>> beforeF,
      @Param(value = "format", dS = "%8.1f") String format
  ) {
    Function<POCPopulationState<?, ?, ?, ?, ?>, Double> f = s -> {
      if (s instanceof MultiFidelityPOCPopulationState<?, ?, ?, ?, ?> mfS) {
        return mfS.cumulativeFidelity();
      }
      return (double) s.nOfQualityEvaluations();
    };
    return FormattedNamedFunction.from(f, format, "cumulative.individualFidelity").compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Double> elapsedSecs(
      @Param(value = "of", dNPM = "f.identity()") Function<X, State<?, ?>> beforeF,
      @Param(value = "format", dS = "%6.1f") String format
  ) {
    Function<State<?, ?>, Double> f = s -> s.elapsedMillis() / 1000d;
    return FormattedNamedFunction.from(f, format, "elapsed.secs").compose(beforeF);
  }

  @Cacheable
  public static <X, I extends Individual<G, S, Q>, G, S, Q> NamedFunction<X, Collection<I>> firsts(
      @Param(value = "of", dNPM = "f.identity()") Function<X, POCPopulationState<I, G, S, Q, ?>> beforeF
  ) {
    Function<POCPopulationState<I, G, S, Q, ?>, Collection<I>> f = state -> state.pocPopulation()
        .firsts();
    return NamedFunction.from(f, "firsts").compose(beforeF);
  }

  public static <X, G, S> FormattedNamedFunction<X, S> fromMapper(
      @Param(value = "of", dNPM = "f.identity()") Function<X, G> beforeF,
      @Param("mapper") InvertibleMapper<G, S> mapper,
      @Param("example") S example,
      @Param(value = "name", iS = "{mapper.name}") String name,
      @Param(value = "format", dS = "%s") String format
  ) {
    NamedFunction<G, S> f = NamedFunction.from(mapper.mapperFor(example));
    return FormattedNamedFunction.from(f, format, name).compose(beforeF);
  }

  public static <X, S, Q> FormattedNamedFunction<X, Q> fromProblem(
      @Param(value = "of", dNPM = "f.identity()") Function<X, S> beforeF,
      @Param("problem") QualityBasedProblem<S, Q> problem,
      @Param(value = "name", iS = "{problem.name}") String name,
      @Param(value = "format", dS = "%s") String format
  ) {
    return FormattedNamedFunction.from(problem, format, name).compose(beforeF);
  }

  @Cacheable
  public static <X, G> FormattedNamedFunction<X, G> genotype(
      @Param(value = "of", dNPM = "f.identity()") Function<X, Individual<G, ?, ?>> beforeF,
      @Param(value = "format", dS = "%s") String format
  ) {
    Function<Individual<G, ?, ?>, G> f = Individual::genotype;
    return FormattedNamedFunction.from(f, format, "genotype").compose(beforeF);
  }

  @Cacheable
  public static FormattedNamedFunction<Object, TextPlotter.Miniplot> globalProgress(
      @Param(value = "name", dS = "global.progress") String name,
      @Param(value = "l", dI = 8) int l
  ) {
    return FormattedNamedFunction.from(
        o -> TextPlotter.horizontalBar(GlobalProgressMonitor.get().progress().rate(), 0, 1, l),
        "%" + l + "s",
        name
    );
  }

  @Cacheable
  public static FormattedNamedFunction<Object, Double> globalProgressRate(
      @Param(value = "name", dS = "global.progress.rate") String name,
      @Param(value = "format", dS = "%4.2f") String format
  ) {
    return FormattedNamedFunction.from(
        o -> GlobalProgressMonitor.get().progress().rate(),
        format,
        name
    );
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, TextPlotter.Miniplot> hist(
      @Param(value = "nOfBins", dI = 8) int nOfBins,
      @Param(value = "of", dNPM = "f.identity()") Function<X, Collection<Number>> beforeF
  ) {
    Function<Collection<Number>, TextPlotter.Miniplot> f = vs -> TextPlotter.histogram(
        vs.stream().toList(),
        nOfBins
    );
    return FormattedNamedFunction.from(f, "%" + nOfBins + "s", "hist").compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Double> hypervolume2D(
      @Param("minReference") List<Double> minReference,
      @Param("maxReference") List<Double> maxReference,
      @Param(value = "of", dNPM = "f.identity()") Function<X, Collection<List<Double>>> beforeF,
      @Param(value = "format", dS = "%.2f") String format
  ) {
    Function<Collection<List<Double>>, Double> f = ps -> Misc.hypervolume2D(
        ps,
        minReference,
        maxReference
    );
    return FormattedNamedFunction.from(f, format, "hv").compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Long> id(
      @Param(value = "of", dNPM = "f.identity()") Function<X, Individual<?, ?, ?>> beforeF,
      @Param(value = "format", dS = "%6d") String format
  ) {
    Function<Individual<?, ?, ?>, Long> f = Individual::id;
    return FormattedNamedFunction.from(f, format, "id").compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Double> isCrossRedundancy(
      @Param(value = "of", dNPM = "f.identity()") Function<X, IntString> beforeF,
      @Param(value = "startOffset", dI = 0) int startOffset,
      @Param(value = "endOffset", dI = 0) int endOffset,
      @Param(value = "splitOffset", dI = 0) int splitOffset,
      @Param(value = "format", dS = "%5.3f") String format
  ) {
    Function<IntString, Double> f = is -> {
      List<Integer> indexes = is.genes().subList(startOffset, is.genes().size() - endOffset);
      List<Integer> leftIndexes = indexes.subList(0, splitOffset);
      List<Integer> rightIndexes = indexes.subList(splitOffset, indexes.size());
      Set<Integer> commonIndexes = new HashSet<>(leftIndexes);
      commonIndexes.retainAll(rightIndexes);
      double leftRate = (double) commonIndexes.size() / (double) leftIndexes.size();
      double rightRate = (double) commonIndexes.size() / (double) rightIndexes.size();
      return (leftRate + rightRate) / 2d;
    };
    return FormattedNamedFunction.from(
        f,
        format,
        "is.cross.redundancy[%d;%d;%d]".formatted(startOffset, endOffset, splitOffset)
    ).compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Integer> isLb(
      @Param(value = "name", iS = "is.lower.bound") String name,
      @Param(value = "of", dNPM = "f.identity()") Function<X, IntString> beforeF,
      @Param(value = "format", dS = "%2d") String format
  ) {
    Function<IntString, Integer> f = IntString::lowerBound;
    return FormattedNamedFunction.from(
        f,
        format,
        name
    ).compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Integer> isParameter(
      @Param(value = "name", iS = "is.{parameter}") String name,
      @Param(value = "of", dNPM = "f.identity()") Function<X, IntString> beforeF,
      @Param(value = "parameter", dS = "size") String parameter,
      @Param(value = "format", dS = "%2d") String format
  ) {
    Function<IntString, Integer> f = is -> {
      Integer value = null;
      switch (parameter) {
        case "size" -> value = is.size();
        case "lowerBound" -> value = is.lowerBound();
        case "upperBound" -> value = is.upperBound();
      }
      return value;
    };
    return FormattedNamedFunction.from(
        f,
        format,
        name
    ).compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Double> isRedundancy(
      @Param(value = "of", dNPM = "f.identity()") Function<X, IntString> beforeF,
      @Param(value = "startOffset", dI = 0) int startOffset,
      @Param(value = "endOffset", dI = 0) int endOffset,
      @Param(value = "format", dS = "%5.3f") String format
  ) {
    Function<IntString, Double> f = is -> 1d - (double) is.genes()
        .subList(startOffset, is.genes().size() - endOffset)
        .stream()
        .distinct()
        .count() / (double) (is.size() - startOffset - endOffset);
    return FormattedNamedFunction.from(
        f,
        format,
        "is.redundancy[%d;%d]".formatted(startOffset, endOffset)
    )
        .compose(
            beforeF
        );
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, IntString> isToBoundedSumPhenotype(
      @Param(value = "name", iS = "bounded.sum.phenotype") String name,
      @Param(value = "of", dNPM = "f.identity()") Function<X, IntString> beforeF,
      @Param(value = "format", dS = "%3d") String format
  ) {
    Function<IntString, IntString> f = is -> {
      int[] phenotype = new int[is.upperBound()];
      for (int gene : is.genes()) {
        if (gene >= 0 && gene < is.upperBound()) {
          phenotype[gene]++;
        }
      }
      return new IntString(Arrays.stream(phenotype).boxed().toList(), 0, is.size());
    };
    return FormattedNamedFunction.from(
        f,
        format,
        name
    ).compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, List<Integer>> isToList(
      @Param(value = "name", iS = "is.list") String name,
      @Param(value = "of", dNPM = "f.identity()") Function<X, IntString> beforeF,
      @Param(value = "format", dS = "%3d") String format
  ) {
    Function<IntString, List<Integer>> f = is -> is.genes().stream().toList();
    return FormattedNamedFunction.from(
        f,
        format,
        name
    ).compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Integer> isUb(
      @Param(value = "name", iS = "is.upper.bound") String name,
      @Param(value = "of", dNPM = "f.identity()") Function<X, IntString> beforeF,
      @Param(value = "format", dS = "%2d") String format
  ) {
    Function<IntString, Integer> f = IntString::upperBound;
    return FormattedNamedFunction.from(
        f,
        format,
        name
    ).compose(beforeF);
  }

  @Cacheable
  public static <X, I extends Individual<G, S, Q>, G, S, Q> NamedFunction<X, Collection<I>> lasts(
      @Param(value = "of", dNPM = "f.identity()") Function<X, POCPopulationState<I, G, S, Q, ?>> beforeF
  ) {
    Function<POCPopulationState<I, G, S, Q, ?>, Collection<I>> f = state -> state.pocPopulation()
        .lasts();
    return NamedFunction.from(f, "lasts").compose(beforeF);
  }

  @Cacheable
  public static <X, G, S, Q> NamedFunction<X, NumericalKeyArchive<MEIndividual<G, S, Q>, MEIndividual<G, S, Q>>> maMeArchive(
      @Param(value = "of", dNPM = "f.identity()") Function<X, MAMEPopulationState<G, S, Q, ?>> beforeF,
      @Param("n") int n
  ) {
    Function<MAMEPopulationState<G, S, Q, ?>, NumericalKeyArchive<MEIndividual<G, S, Q>, MEIndividual<G, S, Q>>> f = s -> s
        .archives()
        .get(n);
    return NamedFunction.from(f, "archive[%d]".formatted(n)).compose(beforeF);
  }

  @Cacheable
  public static <X, G, S, Q, I extends Individual<G, S, Q>> NamedFunction<X, NumericalKeyArchive<I, I>> meArchive(
      @Param(value = "of", dNPM = "f.identity()") Function<X, MEPopulationState<G, S, Q, I, ?>> beforeF
  ) {
    Function<MEPopulationState<G, S, Q, I, ?>, NumericalKeyArchive<I, I>> f = MEPopulationState::archive;
    return NamedFunction.from(f, "archive").compose(beforeF);
  }

  @Cacheable
  public static <X, G, S, Q> NamedFunction<X, NumericalKeyArchive<LocalState<G, S, Q>, LocalState<G, S, Q>>> mfMeFidelityArchive(
      @Param(value = "of", dNPM = "f.identity()") Function<X, MultiFidelityMEPopulationState<G, S, Q, ?>> beforeF
  ) {
    Function<MultiFidelityMEPopulationState<G, S, Q, ?>, NumericalKeyArchive<LocalState<G, S, Q>, LocalState<G, S, Q>>> f = MultiFidelityMEPopulationState::stateArchive;
    return NamedFunction.from(f, "individualFidelity.archive").compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Double> mfMeLsCumulativeFidelity(
      @Param(value = "of", dNPM = "f.identity()") Function<X, MultiFidelityMEPopulationState.LocalState<?, ?, ?>> beforeF,
      @Param(value = "format", dS = "%5.3f") String format
  ) {
    Function<MultiFidelityMEPopulationState.LocalState<?, ?, ?>, Double> f = MultiFidelityMEPopulationState.LocalState::cumulativeFidelity;
    return FormattedNamedFunction.from(f, format, "cumulative.individualFidelity").compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Double> mfMeLsFidelity(
      @Param(value = "of", dNPM = "f.identity()") Function<X, MultiFidelityMEPopulationState.LocalState<?, ?, ?>> beforeF,
      @Param(value = "format", dS = "%5.3f") String format
  ) {
    Function<MultiFidelityMEPopulationState.LocalState<?, ?, ?>, Double> f = MultiFidelityMEPopulationState.LocalState::individualFidelity;
    return FormattedNamedFunction.from(f, format, "individualFidelity").compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Long> mfMeLsNOfEvals(
      @Param(value = "of", dNPM = "f.identity()") Function<X, MultiFidelityMEPopulationState.LocalState<?, ?, ?>> beforeF,
      @Param(value = "format", dS = "%4d") String format
  ) {
    Function<MultiFidelityMEPopulationState.LocalState<?, ?, ?>, Long> f = MultiFidelityMEPopulationState.LocalState::nOfQualityEvaluations;
    return FormattedNamedFunction.from(f, format, "n.evals").compose(beforeF);
  }

  @Cacheable
  public static <X, I extends Individual<G, S, Q>, G, S, Q> NamedFunction<X, Collection<I>> mids(
      @Param(value = "of", dNPM = "f.identity()") Function<X, POCPopulationState<I, G, S, Q, ?>> beforeF
  ) {
    Function<POCPopulationState<I, G, S, Q, ?>, Collection<I>> f = state -> state.pocPopulation()
        .mids();
    return NamedFunction.from(f, "mids").compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Long> nOfBirths(
      @Param(value = "of", dNPM = "f.identity()") Function<X, POCPopulationState<?, ?, ?, ?, ?>> beforeF,
      @Param(value = "format", dS = "%5d") String format
  ) {
    Function<POCPopulationState<?, ?, ?, ?, ?>, Long> f = POCPopulationState::nOfBirths;
    return FormattedNamedFunction.from(f, format, "n.births").compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Long> nOfEvals(
      @Param(value = "of", dNPM = "f.identity()") Function<X, POCPopulationState<?, ?, ?, ?, ?>> beforeF,
      @Param(value = "format", dS = "%5d") String format
  ) {
    Function<POCPopulationState<?, ?, ?, ?, ?>, Long> f = POCPopulationState::nOfQualityEvaluations;
    return FormattedNamedFunction.from(f, format, "n.evals").compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Long> nOfIterations(
      @Param(value = "of", dNPM = "f.identity()") Function<X, State<?, ?>> beforeF,
      @Param(value = "format", dS = "%4d") String format
  ) {
    Function<State<?, ?>, Long> f = State::nOfIterations;
    return FormattedNamedFunction.from(f, format, "n.iterations").compose(beforeF);
  }

  @Cacheable
  public static <X, Z> FormattedNamedFunction<X, Double> numExpr(
      @Param(value = "name", iS = "[{expr}]") String name,
      @Param(value = "of", dNPM = "f.identity()") Function<X, Z> beforeF,
      @Param(value = "args", dNPMs = "f.identity()") List<Function<Z, ? extends Number>> args,
      @Param("expr") String expr,
      @Param(value = "format", dS = "%s") String format
  ) {
    Tree<Element> t = Element.stringParser(true).parse(expr);
    NamedUnivariateRealFunction exprF = new TreeBasedUnivariateRealFunction(
        t,
        "y",
        true
    );
    if (exprF.nOfInputs() > args.size()) {
      throw new IllegalArgumentException(
          "Wrong number of arguments in expr: %d found, <=%d expected".formatted(
              exprF.nOfOutputs(),
              args.size()
          )
      );
    }
    List<String> xVarNames = exprF.xVarNames().stream().sorted().toList();
    Function<Z, Double> f = z -> exprF.computeAsDouble(
        IntStream.range(0, xVarNames.size())
            .boxed()
            .collect(
                Collectors.toMap(
                    xVarNames::get,
                    i -> args.get(i).apply(z).doubleValue()
                )
            )
    );
    return FormattedNamedFunction.from(f, format, name).compose(beforeF);
  }

  @Cacheable
  public static <X, P extends MultiTargetProblem<S>, S> FormattedNamedFunction<X, Double> overallTargetDistance(
      @Param(value = "of", dNPM = "f.identity()") Function<X, POCPopulationState<?, ?, S, ?, P>> beforeF,
      @Param(value = "format", dS = "%.2f") String format
  ) {
    Function<POCPopulationState<?, ?, S, ?, P>, Double> f = state -> state.problem()
        .targets()
        .stream()
        .mapToDouble(
            ts -> state.pocPopulation()
                .all()
                .stream()
                .mapToDouble(s -> state.problem().distance().apply(s.solution(), ts))
                .min()
                .orElseThrow()
        )
        .average()
        .orElseThrow();
    return FormattedNamedFunction.from(f, format, "overall.target.distance").compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Collection<Long>> parentIds(
      @Param(value = "of", dNPM = "f.identity()") Function<X, Individual<?, ?, ?>> beforeF,
      @Param(value = "format", dS = "%s") String format
  ) {
    Function<Individual<?, ?, ?>, Collection<Long>> f = Individual::parentIds;
    return FormattedNamedFunction.from(f, format, "parent.ids").compose(beforeF);
  }

  @Cacheable
  public static <X, P extends MultiTargetProblem<S>, S> FormattedNamedFunction<X, List<Double>> popTargetDistances(
      @Param(value = "of", dNPM = "f.identity()") Function<X, POCPopulationState<?, ?, S, ?, P>> beforeF,
      @Param(value = "format", dS = "%.2f") String format
  ) {
    Function<POCPopulationState<?, ?, S, ?, P>, List<Double>> f = state -> state.problem()
        .targets()
        .stream()
        .mapToDouble(
            ts -> state.pocPopulation()
                .all()
                .stream()
                .mapToDouble(s -> state.problem().distance().apply(s.solution(), ts))
                .min()
                .orElseThrow()
        )
        .boxed()
        .toList();
    return FormattedNamedFunction.from(f, format, "pop.target.distances").compose(beforeF);
  }

  @Cacheable
  public static <X, P extends Problem<S>, S> NamedFunction<X, P> problem(
      @Param(value = "of", dNPM = "f.identity()") Function<X, State<P, S>> beforeF
  ) {
    Function<State<P, S>, P> f = State::problem;
    return NamedFunction.from(f, "problem").compose(beforeF);
  }

  @Cacheable
  public static <X> NamedFunction<X, Progress> progress(
      @Param(value = "of", dNPM = "f.identity()") Function<X, State<?, ?>> beforeF
  ) {
    Function<State<?, ?>, Progress> f = State::progress;
    return NamedFunction.from(f, "progress").compose(beforeF);
  }

  @Cacheable
  public static <X, C> FormattedNamedFunction<X, Double> qdScore(
      @Param(value = "of", dNPM = "f.identity()") Function<X, Archive<?, ?, C>> beforeF,
      @Param(value = "qFunction", dNPM = "ea.f.quality()") Function<C, Double> qFunction,
      @Param(value = "format", dS = "%f") String format,
      @Param(value = "name", iS = "qd.score[{qFunction.name}]") String name,
      @Param(value = "unique", dB = true) boolean unique,
      @Param(value = "relative", dB = true) boolean relative
  ) {
    Function<Archive<?, ?, C>, Double> f = archive -> {
      double sum = (unique ? archive.contents().stream().distinct() : archive.contents().stream()).mapToDouble(
          qFunction::apply
      ).sum();
      if (relative) {
        sum = sum / (double) archive.capacity();
      }
      return sum;
    };
    return FormattedNamedFunction.from(
        f,
        format.equals("%f") ? FormattedFunction.format(qFunction) : format,
        name
    ).compose(beforeF);
  }

  @Cacheable
  public static <X, Q> FormattedNamedFunction<X, Q> quality(
      @Param(value = "of", dNPM = "f.identity()") Function<X, Individual<?, ?, Q>> beforeF,
      @Param(value = "format", dS = "%s") String format
  ) {
    Function<Individual<?, ?, Q>, Q> f = Individual::quality;
    return FormattedNamedFunction.from(f, format, "quality").compose(beforeF);
  }

  @Cacheable
  public static <X, Q> FormattedNamedFunction<X, PartialComparator<Q>> qualityComparator(
      @Param(value = "of", dNPM = "f.identity()") Function<X, QualityBasedProblem<?, Q>> beforeF,
      @Param(value = "format", dS = "%s") String format
  ) {
    Function<QualityBasedProblem<?, Q>, PartialComparator<Q>> f = QualityBasedProblem::qualityComparator;
    return FormattedNamedFunction.from(f, format, "quality.comparator").compose(beforeF);
  }

  @Cacheable
  public static <X, S, Q, P extends QualityBasedProblem<S, Q>> NamedFunction<X, Function<S, Q>> qualityFunction(
      @Param(value = "of", dNPM = "f.identity()") Function<X, P> beforeF
  ) {
    Function<P, Function<S, Q>> f = QualityBasedProblem::qualityFunction;
    return NamedFunction.from(f, "quality").compose(beforeF);
  }

  @Cacheable
  public static <X> NamedFunction<X, Double> rate(
      @Param(value = "of", dNPM = "f.identity()") Function<X, Progress> beforeF
  ) {
    Function<Progress, Double> f = Progress::rate;
    return NamedFunction.from(f, "rate").compose(beforeF);
  }

  @Cacheable
  public static <X> NamedFunction<X, List<Run<?, ?, ?, ?>>> runs(
      @Param(value = "of", dNPM = "f.identity()") Function<X, Experiment> beforeF,
      @Param(value = "name", dS = "runs") String name,
      @Param(value = "format", dS = "%s") String format
  ) {
    Function<Experiment, List<Run<?, ?, ?, ?>>> f = Experiment::runs;
    return NamedFunction.from(f, "runs").compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Tree<io.github.ericmedvet.jgea.core.representation.tree.bool.Element>> simplifiedBTree(
      @Param(value = "name", dS = "simplified") String name,
      @Param(value = "of", dNPM = "f.identity()") Function<X, Tree<io.github.ericmedvet.jgea.core.representation.tree.bool.Element>> beforeF,
      @Param(value = "format", dS = "%s") String format
  ) {
    Function<Tree<io.github.ericmedvet.jgea.core.representation.tree.bool.Element>, Tree<io.github.ericmedvet.jgea.core.representation.tree.bool.Element>> f = BooleanTreeUtils::simplify;
    return FormattedNamedFunction.from(f, format, name).compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Tree<Element>> simplifiedSrTree(
      @Param(value = "name", dS = "simplified") String name,
      @Param(value = "of", dNPM = "f.identity()") Function<X, Tree<Element>> beforeF,
      @Param(value = "format", dS = "%s") String format
  ) {
    Function<Tree<Element>, Tree<Element>> f = NumericTreeUtils::simplify;
    return FormattedNamedFunction.from(f, format, name).compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Integer> size(
      @Param(value = "of", dNPM = "f.identity()") Function<X, Object> beforeF,
      @Param(value = "format", dS = "%d") String format
  ) {
    Function<Object, Integer> f = o -> switch (o) {
      case Sized sized -> sized.size();
      case String string -> string.length();
      case Collection<?> collection -> collection.size();
      default -> throw new IllegalArgumentException(
          "Cannot compute size of %s".formatted(o.getClass().getSimpleName())
      );
    };
    return FormattedNamedFunction.from(f, format, "size").compose(beforeF);
  }

  @Cacheable
  public static <X, S> FormattedNamedFunction<X, S> solution(
      @Param(value = "of", dNPM = "f.identity()") Function<X, Individual<?, S, ?>> beforeF,
      @Param(value = "format", dS = "%s") String format
  ) {
    Function<Individual<?, S, ?>, S> f = Individual::solution;
    return FormattedNamedFunction.from(f, format, "solution").compose(beforeF);
  }

  @Alias(name = "srTreeShortVarName", value = """
      srTreeVarNameChange(
        findRegex = "(([a-zA-Z])[a-z]++_?)";
        replaceExpr ="$2"
      )
      """)
  @Cacheable
  public static <X> FormattedNamedFunction<X, Tree<Element>> srTreeVarNameChange(
      @Param(value = "name", iS = "var.name.change") String name,
      @Param(value = "of", dNPM = "f.identity()") Function<X, Tree<Element>> beforeF,
      @Param(value = "format", dS = "s") String format,
      @Param(value = "map", dNPM = "m.sMap()") Map<String, String> map,
      @Param(value = "findRegex", dS = "") String findRegex,
      @Param(value = "replaceExpr", dS = "") String replaceExpr
  ) {
    Function<Tree<Element>, Tree<Element>> f = t -> t.map(
        e -> switch (e) {
          case Variable v ->
            new Variable(map.getOrDefault(v.name(), v.name()).replaceAll(findRegex, replaceExpr));
          default -> e;
        }
    );
    return FormattedNamedFunction.from(f, format, name).compose(beforeF);
  }

  @Cacheable
  public static <X, G, S, Q> NamedFunction<X, Grid<Individual<G, S, Q>>> stateGrid(
      @Param(value = "of", dNPM = "f.identity()") Function<X, GridPopulationState<G, S, Q, ?>> beforeF
  ) {
    Function<GridPopulationState<G, S, Q, ?>, Grid<Individual<G, S, Q>>> f = GridPopulationState::gridPopulation;
    return NamedFunction.from(f, "grid").compose(beforeF);
  }

  @Cacheable
  public static <X, Z> NamedFunction<X, Z> supplied(
      @Param(value = "of", dNPM = "f.identity()") Function<X, Supplier<Z>> beforeF
  ) {
    Function<Supplier<Z>, Z> f = Supplier::get;
    return NamedFunction.from(f, "supplied").compose(beforeF);
  }

  @Cacheable
  public static <X, P extends MultiTargetProblem<S>, S> FormattedNamedFunction<X, List<Double>> targetDistances(
      @Param("problem") P problem,
      @Param(value = "of", dNPM = "f.identity()") Function<X, Individual<?, S, ?>> beforeF,
      @Param(value = "format", dS = "%.2f") String format
  ) {
    Function<Individual<?, S, ?>, List<Double>> f = i -> problem.targets()
        .stream()
        .map(t -> problem.distance().apply(i.solution(), t))
        .toList();
    return FormattedNamedFunction.from(f, format, "target.distances").compose(beforeF);
  }

  @Cacheable
  public static <X, Z> NamedFunction<X, List<Double>> toDoubleString(
      @Param(value = "of", dNPM = "f.identity()") Function<X, Z> beforeF
  ) {
    Function<Z, List<Double>> f = z -> {
      if (z instanceof IntString is) {
        return is.asDoubleString();
      }
      if (z instanceof BitString bs) {
        return bs.asDoubleString();
      }
      if (z instanceof List<?> list) {
        return list.stream()
            .map(i -> {
              if (i instanceof Number n) {
                return n.doubleValue();
              }
              throw new IllegalArgumentException(
                  "Cannot convert %s to double"
                      .formatted(i.getClass().getSimpleName())
              );
            })
            .toList();
      }
      throw new IllegalArgumentException(
          "Cannot convert %s to double string".formatted(z.getClass().getSimpleName())
      );
    };
    return NamedFunction.from(f, "to.double.string").compose(beforeF);
  }

  @Cacheable
  public static <X, C> FormattedNamedFunction<X, Integer> treeHeight(
      @Param(value = "of", dNPM = "f.identity()") Function<X, Tree<C>> beforeF,
      @Param(value = "format", dS = "%3d") String format
  ) {
    Function<Tree<C>, Integer> f = Tree::height;
    return FormattedNamedFunction.from(f, format, "tree.height").compose(beforeF);
  }

  @Cacheable
  public static <X, C> FormattedNamedFunction<X, List<C>> treeLabels(
      @Param(value = "of", dNPM = "f.identity()") Function<X, Tree<C>> beforeF,
      @Param(value = "format", dS = "%s") String format
  ) {
    Function<Tree<C>, List<C>> f = Tree::depthFirstLabels;
    return FormattedNamedFunction.from(f, format, "tree.labels").compose(beforeF);
  }

  @Cacheable
  public static <X, C> FormattedNamedFunction<X, List<C>> treeLeafLabels(
      @Param(value = "of", dNPM = "f.identity()") Function<X, Tree<C>> beforeF,
      @Param(value = "format", dS = "%s") String format
  ) {
    Function<Tree<C>, List<C>> f = Tree::leafLabels;
    return FormattedNamedFunction.from(f, format, "tree.leaf.labels").compose(beforeF);
  }

  @Cacheable
  public static <X, C> FormattedNamedFunction<X, Integer> treeSize(
      @Param(value = "of", dNPM = "f.identity()") Function<X, Tree<C>> beforeF,
      @Param(value = "format", dS = "%3d") String format
  ) {
    Function<Tree<C>, Integer> f = Tree::size;
    return FormattedNamedFunction.from(f, format, "tree.size").compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Double> ttpnDeadGatesRate(
      @Param(value = "of", dNPM = "f.identity()") Function<X, Network> beforeF,
      @Param(value = "format", dS = "%5.3f") String format
  ) {
    Function<Network, Double> f = n -> (double) n.deadGates().size() / (double) n.gates().size();
    return FormattedNamedFunction.from(f, format, "ttpn.dead.gates.rate").compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Double> ttpnDeadOrIUnwiredOutputGatesRate(
      @Param(value = "of", dNPM = "f.identity()") Function<X, Network> beforeF,
      @Param(value = "format", dS = "%5.3f") String format
  ) {
    Function<Network, Double> f = n -> (double) n.deadOrIUnwiredOutputGates().size() / (double) n.gates().size();
    return FormattedNamedFunction.from(f, format, "ttpn.deadOrIUnwired.output.gates.rate")
        .compose(beforeF);
  }

  @Cacheable
  public static <X> FormattedNamedFunction<X, Integer> ttpnNOfTypes(
      @Param(value = "of", dNPM = "f.identity()") Function<X, Network> beforeF,
      @Param(value = "format", dS = "%5.3f") String format
  ) {
    Function<Network, Integer> f = n -> (int) n.wires()
        .stream()
        .map(w -> n.concreteOutputType(w.src()))
        .distinct()
        .count();
    return FormattedNamedFunction.from(f, format, "ttpn.n.types").compose(beforeF);
  }

  @Cacheable
  public static <X> NamedFunction<X, Map<List<Double>, List<Double>>> uniformSample(
      @Param(value = "of", dNPM = "f.identity()") Function<X, MultivariateRealFunction> beforeF,
      @Param(value = "name", iS = "uniform.sample") String name,
      @Param("ranges") List<DoubleRange> ranges,
      @Param(value = "nOfPoints", dI = 10) int nOfPoints
  ) {
    Function<MultivariateRealFunction, Map<List<Double>, List<Double>>> f = nds -> {
      List<List<Double>> sampledRanges = ranges
          .stream()
          .map(r -> r.points(nOfPoints).boxed().toList())
          .toList();
      List<List<Double>> points = Misc.cartesian(sampledRanges);
      return points.stream()
          .collect(
              Collectors.toMap(
                  p -> p,
                  p -> Arrays.stream(nds.apply(p.stream().mapToDouble(d -> d).toArray()))
                      .boxed()
                      .toList()
              )
          );
    };
    return NamedFunction.from(f, name).compose(beforeF);
  }

  @Cacheable
  public static <X, I extends Individual<?, S, Q>, S, Q, P extends QualityBasedProblem<S, Q>> FormattedNamedFunction<X, Q> validationQuality(
      @Param(value = "of", dNPM = "f.identity()") Function<X, POCPopulationState<?, ?, S, Q, P>> beforeF,
      @Param(value = "individual", dNPM = "ea.f.best()") Function<POCPopulationState<?, ?, S, Q, P>, Individual<?, S, Q>> individualF,
      @Param(value = "format", dS = "%s") String format
  ) {
    Function<POCPopulationState<?, ?, S, Q, P>, Q> f = state -> state.problem()
        .validationQualityFunction()
        .apply(individualF.apply(state).solution());
    return FormattedNamedFunction.from(
        f,
        format,
        NamedFunction.composeNames(NamedFunction.name(individualF), "validation.quality")
    )
        .compose(beforeF);
  }

  @Cacheable
  public static <X, S, Q, P extends QualityBasedProblem<S, Q>> NamedFunction<X, Function<S, Q>> validationQualityFunction(
      @Param(value = "of", dNPM = "f.identity()") Function<X, P> beforeF
  ) {
    Function<P, Function<S, Q>> f = QualityBasedProblem::validationQualityFunction;
    return NamedFunction.from(f, "validation.quality").compose(beforeF);
  }

}
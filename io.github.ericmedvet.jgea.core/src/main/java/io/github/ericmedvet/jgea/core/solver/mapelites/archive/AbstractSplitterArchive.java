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
package io.github.ericmedvet.jgea.core.solver.mapelites.archive;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;

public abstract class AbstractSplitterArchive<K, H, V, C> extends AbstractDynamicHasherArchive<K, H, V, C> {

  public interface Strategy<K, H, V, C> {

    boolean shouldSplit(
        H hash,
        V value,
        AbstractHasherArchive<? extends K, ? extends H, ? extends V, ? extends C> archive
    );

    enum Type { BEST, RANDOM };

    static <V, C> Supplier<Strategy<Object, Object, V, C>> comparison(
        BiPredicate<? super V, ? super C> isBetterThan
    ) {
      return () -> {
        final Set<Object> bestHashes = new HashSet<>();
        return (hash, value, archive) -> {
          Set<Object> toRemoveHashes = new HashSet<>();
          boolean isToAdd = true;
          for (Object bestHash : bestHashes) {
            if (!archive.map.containsKey(bestHash)) {
              toRemoveHashes.add(bestHash);
              continue;
            }
            if (isBetterThan.test(value, archive.map.get(bestHash))) {
              toRemoveHashes.add(bestHash);
            } else {
              isToAdd = false;
            }
          }
          toRemoveHashes.forEach(bestHashes::remove);
          if (isToAdd) {
            bestHashes.add(hash);
            return true;
          }
          return false;
        };
      };
    }

    static Supplier<Strategy<Object, Object, Object, Object>> random(double p, RandomGenerator randomGenerator) {
      return () -> (_, _, _) -> randomGenerator.nextDouble() <= p;
    }
  }

  private final Strategy<? super K, ? super H, ? super V, ? super C> strategy;
  private long nOfPuts;
  protected Map<H, Long> ageMap;

  public AbstractSplitterArchive(
      Function<V, C> contentInitializer,
      BiFunction<C, V, C> contentUpdater,
      Strategy<? super K, ? super H, ? super V, ? super C> strategy
  ) {
    super(contentInitializer, contentUpdater);
    this.strategy = strategy;
    nOfPuts = 0;
    ageMap = new HashMap<>();
  }

  protected abstract boolean updateHashingState(K key, H hash, V value);

  @Override
  public void put(K key, V value) {
    H hash = hash(key);
    if (updateState(key, hash, value)) {
      hash = hash(key);
    }
    map.compute(hash, (_, c) -> Objects.isNull(c) ? contentInitializer.apply(value) : contentUpdater.apply(c, value));
    ageMap.put(hash, nOfPuts);
  }

  @Override
  protected boolean updateState(K key, H hash, V value) {
    nOfPuts = nOfPuts + 1;
    if (strategy.shouldSplit(hash, value, this)) {
      return updateHashingState(key, hash, value);
    }
    return false;
  }
}
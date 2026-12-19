/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.util;

import java.util.Iterator;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

/**
 * Tests for {@link LinkedCaseInsensitiveMap}.
 *
 * @author Juergen Hoeller
 * @author Phillip Webb
 * @author Yanming Zhou
 * @author Chengang Guan
 */
class LinkedCaseInsensitiveMapTests {

	private final LinkedCaseInsensitiveMap<String> map = new LinkedCaseInsensitiveMap<>();


	@Test
	void putAndGet() {
		assertThat(map.put("key", "value1")).isNull();
		assertThat(map.put("key", "value2")).isEqualTo("value1");
		assertThat(map.put("key", "value3")).isEqualTo("value2");
		assertThat(map).hasSize(1);
		assertThat(map.get("key")).isEqualTo("value3");
		assertThat(map.get("KEY")).isEqualTo("value3");
		assertThat(map.get("Key")).isEqualTo("value3");
		assertThat(map.containsKey("key")).isTrue();
		assertThat(map.containsKey("KEY")).isTrue();
		assertThat(map.containsKey("Key")).isTrue();
		assertThat(map.keySet().contains("key")).isTrue();
		assertThat(map.keySet().contains("KEY")).isTrue();
		assertThat(map.keySet().contains("Key")).isTrue();
	}

	@Test
	void putWithOverlappingKeys() {
		assertThat(map.put("key", "value1")).isNull();
		assertThat(map.put("KEY", "value2")).isEqualTo("value1");
		assertThat(map.put("Key", "value3")).isEqualTo("value2");
		assertThat(map).hasSize(1);
		assertThat(map.get("key")).isEqualTo("value3");
		assertThat(map.get("KEY")).isEqualTo("value3");
		assertThat(map.get("Key")).isEqualTo("value3");
		assertThat(map.containsKey("key")).isTrue();
		assertThat(map.containsKey("KEY")).isTrue();
		assertThat(map.containsKey("Key")).isTrue();
		assertThat(map.keySet().contains("key")).isTrue();
		assertThat(map.keySet().contains("KEY")).isTrue();
		assertThat(map.keySet().contains("Key")).isTrue();
	}

	@Test
	void getOrDefault() {
		assertThat(map.put("key", "value1")).isNull();
		assertThat(map.put("KEY", "value2")).isEqualTo("value1");
		assertThat(map.put("Key", "value3")).isEqualTo("value2");
		assertThat(map.getOrDefault("key", "N")).isEqualTo("value3");
		assertThat(map.getOrDefault("KEY", "N")).isEqualTo("value3");
		assertThat(map.getOrDefault("Key", "N")).isEqualTo("value3");
		assertThat(map.getOrDefault("keeeey", "N")).isEqualTo("N");
		assertThat(map.getOrDefault(new Object(), "N")).isEqualTo("N");
	}

	@Test
	void getOrDefaultWithNullValue() {
		assertThat(map.put("key", null)).isNull();
		assertThat(map.put("KEY", null)).isNull();
		assertThat(map.put("Key", null)).isNull();
		assertThat(map.getOrDefault("key", "N")).isNull();
		assertThat(map.getOrDefault("KEY", "N")).isNull();
		assertThat(map.getOrDefault("Key", "N")).isNull();
		assertThat(map.getOrDefault("keeeey", "N")).isEqualTo("N");
		assertThat(map.getOrDefault(new Object(), "N")).isEqualTo("N");
	}

	@Test
	void computeIfAbsentWithExistingValue() {
		assertThat(map.putIfAbsent("key", "value1")).isNull();
		assertThat(map.putIfAbsent("KEY", "value2")).isEqualTo("value1");
		assertThat(map.put("Key", "value3")).isEqualTo("value1");
		assertThat(map.computeIfAbsent("key", key2 -> "value1")).isEqualTo("value3");
		assertThat(map.computeIfAbsent("KEY", key1 -> "value2")).isEqualTo("value3");
		assertThat(map.computeIfAbsent("Key", key -> "value3")).isEqualTo("value3");

		assertThat(map.put("null", null)).isNull();
		assertThat(map.putIfAbsent("NULL", "value")).isNull();
		assertThat(map.put("null", null)).isEqualTo("value");
		assertThat(map.computeIfAbsent("NULL", s -> "value")).isEqualTo("value");
		assertThat(map.get("null")).isEqualTo("value");
		assertThat(map.keySet()).containsExactly("Key", "null");
	}

	@Test
	void computeIfAbsentWithComputedValue() {
		assertThat(map.computeIfAbsent("key", key2 -> "value1")).isEqualTo("value1");
		assertThat(map.computeIfAbsent("KEY", key1 -> "value2")).isEqualTo("value1");
		assertThat(map.computeIfAbsent("Key", key -> "value3")).isEqualTo("value1");
	}

	@Test
	void computeIfAbsentWithNullComputedValue() {
		assertThat(map.computeIfAbsent("Key", key -> null)).isNull();
		assertThat(map).isEmpty();
		assertThat(map.containsKey("key")).isFalse();
	}

	@Test
	void computeIfAbsentAfterNullComputedValueUsesGivenKey() {
		assertThat(map.computeIfAbsent("Key", key -> null)).isNull();
		assertThat(map.computeIfAbsent("KEY", key -> "value")).isEqualTo("value");
		assertThat(map.keySet()).containsExactly("KEY");
	}

	@Test
	void computeIfAbsentWithFailingMappingFunction() {
		assertThatIllegalStateException().isThrownBy(() ->
				map.computeIfAbsent("Key", key -> { throw new IllegalStateException(); }));
		assertThat(map).isEmpty();
		assertThat(map.containsKey("key")).isFalse();
	}

	@Test
	void computeIfAbsentWithNullComputedValueForExistingNullValue() {
		assertThat(map.put("Key", null)).isNull();
		assertThat(map.computeIfAbsent("KEY", key -> null)).isNull();
		assertThat(map).hasSize(1);
		assertThat(map.containsKey("key")).isTrue();
		assertThat(map.keySet()).containsExactly("Key");
	}

	@Test
	void computeIfAbsentWithImmediatelyEvictedEntry() {
		LinkedCaseInsensitiveMap<String> evictingMap = new LinkedCaseInsensitiveMap<>() {
			@Override
			protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
				return true;
			}
		};
		assertThat(evictingMap.computeIfAbsent("Key", key -> "value")).isEqualTo("value");
		assertThat(evictingMap).isEmpty();
		assertThat(evictingMap.containsKey("key")).isFalse();
	}

	@Test
	void mapClone() {
		assertThat(map.put("key", "value1")).isNull();
		LinkedCaseInsensitiveMap<String> copy = map.clone();

		assertThat(copy.getLocale()).isEqualTo(map.getLocale());
		assertThat(map.get("key")).isEqualTo("value1");
		assertThat(map.get("KEY")).isEqualTo("value1");
		assertThat(map.get("Key")).isEqualTo("value1");
		assertThat(copy.get("key")).isEqualTo("value1");
		assertThat(copy.get("KEY")).isEqualTo("value1");
		assertThat(copy.get("Key")).isEqualTo("value1");

		copy.put("Key", "value2");
		assertThat(map).hasSize(1);
		assertThat(copy).hasSize(1);
		assertThat(map.get("key")).isEqualTo("value1");
		assertThat(map.get("KEY")).isEqualTo("value1");
		assertThat(map.get("Key")).isEqualTo("value1");
		assertThat(copy.get("key")).isEqualTo("value2");
		assertThat(copy.get("KEY")).isEqualTo("value2");
		assertThat(copy.get("Key")).isEqualTo("value2");
	}


	@Test
	void mapCloneKeySetIsNotAffectedByChangesToOriginal() {
		map.put("Key", "value1");
		LinkedCaseInsensitiveMap<String> copy = map.clone();

		map.remove("key");
		map.put("Other", "value2");

		assertThat(copy.keySet().contains("Key")).isTrue();
		assertThat(copy.keySet().contains("KEY")).isTrue();
		assertThat(copy.keySet().contains("Other")).isFalse();
		assertThat(copy.keySet().contains("OTHER")).isFalse();
		assertThat(map.keySet().contains("Key")).isFalse();
		assertThat(map.keySet().contains("Other")).isTrue();
	}

	@Test
	void mapCloneKeySetReflectsChangesToClone() {
		map.put("Key", "value1");
		LinkedCaseInsensitiveMap<String> copy = map.clone();

		copy.remove("KEY");
		copy.put("Other", "value2");

		assertThat(copy.keySet().contains("Key")).isFalse();
		assertThat(copy.keySet().contains("key")).isFalse();
		assertThat(copy.keySet().contains("Other")).isTrue();
		assertThat(copy.keySet().contains("other")).isTrue();
		assertThat(map).hasSize(1);
		assertThat(map.get("key")).isEqualTo("value1");
		assertThat(map.keySet().contains("Key")).isTrue();
		assertThat(map.keySet().contains("Other")).isFalse();
	}

	@Test
	void mapCloneOfCloneKeySetIsIndependent() {
		map.put("Key", "value1");
		LinkedCaseInsensitiveMap<String> copy = map.clone();
		LinkedCaseInsensitiveMap<String> copyOfCopy = copy.clone();

		map.remove("key");
		copyOfCopy.put("Other", "value2");

		assertThat(copyOfCopy.keySet().contains("Key")).isTrue();
		assertThat(copyOfCopy.keySet().contains("OTHER")).isTrue();
		assertThat(copy.keySet().contains("Key")).isTrue();
		assertThat(copy.keySet().contains("Other")).isFalse();
		assertThat(copy).hasSize(1);
	}


	@Test
	void clearFromKeySet() {
		map.put("key", "value");
		map.keySet().clear();
		map.computeIfAbsent("key", k -> "newvalue");
		assertThat(map.get("key")).isEqualTo("newvalue");
	}

	@Test
	void removeFromKeySet() {
		map.put("key", "value");
		map.keySet().remove("key");
		map.computeIfAbsent("key", k -> "newvalue");
		assertThat(map.get("key")).isEqualTo("newvalue");
	}

	@Test  // gh-37737
	void removeFromKeySetWithNullValue() {
		map.put("key", null);
		assertThat(map.keySet().remove("KEY")).isTrue();
		assertThat(map).isEmpty();
		assertThat(map.keySet().remove("key")).isFalse();
		map.computeIfAbsent("key", k -> "newvalue");
		assertThat(map.get("key")).isEqualTo("newvalue");
	}

	@Test  // gh-37737
	void removeAllFromKeySetWithNullValues() {
		map.put("key1", null);
		map.put("key2", null);
		assertThat(map.keySet().removeAll(Set.of("KEY1"))).isTrue();
		assertThat(map.keySet()).containsExactly("key2");
		assertThat(map.keySet().removeAll(Set.of("KEY1"))).isFalse();
		assertThat(map.keySet()).containsExactly("key2");
	}

	@Test
	void removeAllFromKeySetWithCollectionSizeGreaterThanOrEqualMapSize() {
		map.put("key1", "v1");
		map.put("key2", "v2");
		assertThat(map.keySet().removeAll(Set.of("KEY1", "KEY2"))).isTrue();
		assertThat(map.keySet()).isEmpty();

		map.put("key1", "v1");
		map.put("key2", "v2");
		assertThat(map.keySet().removeAll(Set.of("KEY1", "KEY3", "KEY4"))).isTrue();
		assertThat(map.keySet()).containsExactly("key2");
	}

	@Test
	void removeAllFromKeySetWithOwnKeySet() {
		map.put("key1", "v1");
		map.put("key2", "v2");
		assertThat(map.keySet().removeAll(map.keySet())).isTrue();
		assertThat(map).isEmpty();
	}

	@Test
	void removeAllFromKeySetWithNullValueAndCollectionSizeGreaterThanOrEqualMapSize() {
		map.put("key1", null);
		map.put("key2", "v2");
		assertThat(map.keySet().removeAll(Set.of("KEY1", "KEY3"))).isTrue();
		assertThat(map.keySet()).containsExactly("key2");
	}

	@Test
	void removeFromKeySetViaIterator() {
		map.put("key", "value");
		nextAndRemove(map.keySet().iterator());
		assertThat(map).isEmpty();
		map.computeIfAbsent("key", k -> "newvalue");
		assertThat(map.get("key")).isEqualTo("newvalue");
	}

	@Test
	void clearFromValues() {
		map.put("key", "value");
		map.values().clear();
		assertThat(map).isEmpty();
		map.computeIfAbsent("key", k -> "newvalue");
		assertThat(map.get("key")).isEqualTo("newvalue");
	}

	@Test
	void removeFromValues() {
		map.put("key", "value");
		map.values().remove("value");
		assertThat(map).isEmpty();
		map.computeIfAbsent("key", k -> "newvalue");
		assertThat(map.get("key")).isEqualTo("newvalue");
	}

	@Test
	void removeFromValuesViaIterator() {
		map.put("key", "value");
		nextAndRemove(map.values().iterator());
		assertThat(map).isEmpty();
		map.computeIfAbsent("key", k -> "newvalue");
		assertThat(map.get("key")).isEqualTo("newvalue");
	}

	@Test
	void clearFromEntrySet() {
		map.put("key", "value");
		map.entrySet().clear();
		assertThat(map).isEmpty();
		map.computeIfAbsent("key", k -> "newvalue");
		assertThat(map.get("key")).isEqualTo("newvalue");
	}

	@Test
	void removeFromEntrySet() {
		map.put("key", "value");
		map.entrySet().remove(map.entrySet().iterator().next());
		assertThat(map).isEmpty();
		map.computeIfAbsent("key", k -> "newvalue");
		assertThat(map.get("key")).isEqualTo("newvalue");
	}

	@Test
	void removeFromEntrySetViaIterator() {
		map.put("key", "value");
		nextAndRemove(map.entrySet().iterator());
		assertThat(map).isEmpty();
		map.computeIfAbsent("key", k -> "newvalue");
		assertThat(map.get("key")).isEqualTo("newvalue");
	}

	@Test
	void removeAllFromEntrySetWithCollectionSizeGreaterThanOrEqualMapSize() {
		map.put("key1", "v1");
		map.put("key2", "v2");
		Set<Map.Entry<String, String>> toRemove = Set.of(Map.entry("KEY1", "v1"), Map.entry("KEY2", "v2"));
		assertThat(map.entrySet().removeAll(toRemove)).isTrue();
		assertThat(map).isEmpty();

		map.put("key1", "v1");
		map.put("key2", "v2");
		toRemove = Set.of(Map.entry("KEY1", "v1"), Map.entry("KEY3", "v3"), Map.entry("KEY4", "v"));
		assertThat(map.entrySet().removeAll(toRemove)).isTrue();
		assertThat(map).containsExactly(Map.entry("key2", "v2"));
	}

	@Test
	void removeAllFromEntrySetWithOwnEntrySet() {
		map.put("key1", "v1");
		map.put("key2", "v2");
		assertThat(map.entrySet().removeAll(map.entrySet())).isTrue();
		assertThat(map).isEmpty();
	}

	@Test
	void entrySetContainsIsCaseInsensitive() {
		map.put("Key", "value");
		assertThat(map.entrySet().contains(Map.entry("KEY", "value"))).isTrue();
		assertThat(map.entrySet().contains(Map.entry("key", "value"))).isTrue();
		assertThat(map.entrySet().contains(Map.entry("Key", "value"))).isTrue();
	}

	@Test
	void entrySetRemoveIsCaseInsensitive() {
		map.put("Key", "value");
		assertThat(map.entrySet().remove(Map.entry("KEY", "value"))).isTrue();
		assertThat(map).isEmpty();
	}

	@Test
	void containsValue() {
		assertThat(map.containsValue("value")).isFalse();

		map.put("key", "value");
		assertThat(map.containsValue("value")).isTrue();
		assertThat(map.containsValue("VALUE")).isFalse();
	}

	@Test
	void containsNullValue() {
		assertThat(map.containsValue(null)).isFalse();

		map.put("key", null);
		assertThat(map.containsValue(null)).isTrue();
	}

	private void nextAndRemove(Iterator<?> iterator) {
		iterator.next();
		iterator.remove();
	}

}

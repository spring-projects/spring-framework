/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.aop.support;

import java.lang.reflect.Method;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import org.springframework.aop.ClassFilter;
import org.springframework.aop.IntroductionAwareMethodMatcher;
import org.springframework.aop.MethodMatcher;
import org.springframework.beans.testfixture.beans.IOther;
import org.springframework.beans.testfixture.beans.ITestBean;
import org.springframework.beans.testfixture.beans.TestBean;
import org.springframework.core.testfixture.io.SerializationTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * @author Juergen Hoeller
 * @author Chris Beams
 */
class MethodMatchersTests {

	private static final Method TEST_METHOD = mock(Method.class);

	private final Method EXCEPTION_GETMESSAGE;

	private final Method ITESTBEAN_SETAGE;

	private final Method ITESTBEAN_GETAGE;

	private final Method IOTHER_ABSQUATULATE;


	public MethodMatchersTests() throws Exception {
		EXCEPTION_GETMESSAGE = Exception.class.getMethod("getMessage");
		ITESTBEAN_GETAGE = ITestBean.class.getMethod("getAge");
		ITESTBEAN_SETAGE = ITestBean.class.getMethod("setAge", int.class);
		IOTHER_ABSQUATULATE = IOther.class.getMethod("absquatulate");
	}


	@Test
	void defaultMatchesAll() {
		MethodMatcher defaultMm = MethodMatcher.TRUE;
		assertThat(defaultMm.matches(EXCEPTION_GETMESSAGE, Exception.class)).isTrue();
		assertThat(defaultMm.matches(ITESTBEAN_SETAGE, TestBean.class)).isTrue();
	}

	@Test
	void methodMatcherTrueSerializable() throws Exception {
		assertThat(MethodMatcher.TRUE).isSameAs(SerializationTestUtils.serializeAndDeserialize(MethodMatcher.TRUE));
	}

	@Test
	void single() {
		MethodMatcher defaultMm = MethodMatcher.TRUE;
		assertThat(defaultMm.matches(EXCEPTION_GETMESSAGE, Exception.class)).isTrue();
		assertThat(defaultMm.matches(ITESTBEAN_SETAGE, TestBean.class)).isTrue();
		defaultMm = MethodMatchers.intersection(defaultMm, new StartsWithMatcher("get"));

		assertThat(defaultMm.matches(EXCEPTION_GETMESSAGE, Exception.class)).isTrue();
		assertThat(defaultMm.matches(ITESTBEAN_SETAGE, TestBean.class)).isFalse();
	}


	@Test
	void dynamicAndStaticMethodMatcherIntersection() {
		MethodMatcher mm1 = MethodMatcher.TRUE;
		MethodMatcher mm2 = new TestDynamicMethodMatcherWhichMatches();
		MethodMatcher intersection = MethodMatchers.intersection(mm1, mm2);
		assertThat(intersection.isRuntime()).as("Intersection is a dynamic matcher").isTrue();
		assertThat(intersection.matches(ITESTBEAN_SETAGE, TestBean.class)).as("2Matched setAge method").isTrue();
		assertThat(intersection.matches(ITESTBEAN_SETAGE, TestBean.class, 5)).as("3Matched setAge method").isTrue();
		// Knock out dynamic part
		intersection = MethodMatchers.intersection(intersection, new TestDynamicMethodMatcherWhichDoesNotMatch());
		assertThat(intersection.isRuntime()).as("Intersection is a dynamic matcher").isTrue();
		assertThat(intersection.matches(ITESTBEAN_SETAGE, TestBean.class)).as("2Matched setAge method").isTrue();
		assertThat(intersection.matches(ITESTBEAN_SETAGE, TestBean.class, 5)).as("3 - not Matched setAge method").isFalse();
	}

	@Test
	void staticMethodMatcherUnion() {
		MethodMatcher getterMatcher = new StartsWithMatcher("get");
		MethodMatcher setterMatcher = new StartsWithMatcher("set");
		MethodMatcher union = MethodMatchers.union(getterMatcher, setterMatcher);

		assertThat(union.isRuntime()).as("Union is a static matcher").isFalse();
		assertThat(union.matches(ITESTBEAN_SETAGE, TestBean.class)).as("Matched setAge method").isTrue();
		assertThat(union.matches(ITESTBEAN_GETAGE, TestBean.class)).as("Matched getAge method").isTrue();
		assertThat(union.matches(IOTHER_ABSQUATULATE, TestBean.class)).as("Didn't matched absquatulate method").isFalse();
	}

	@Test
	void dynamicAndStaticMethodMatcherUnion() {
		MethodMatcher union = MethodMatchers.union(
				new StartsWithMatcher("get"), new TestDynamicMethodMatcherWhichDoesNotMatch());
		assertThat(union.isRuntime()).as("Union is a dynamic matcher").isTrue();
		assertThat(union.matches(ITESTBEAN_GETAGE, TestBean.class, 5)).as("Matched getAge method").isTrue();
		assertThat(union.matches(ITESTBEAN_SETAGE, TestBean.class, 5)).as("Didn't match setAge method").isFalse();

		// Dynamic part must only be evaluated for methods that it matches statically
		union = MethodMatchers.union(
				new TestDynamicMethodMatcherWhichDoesNotMatch(), new TestDynamicGetterMatcherWhichMatches());
		assertThat(union.matches(ITESTBEAN_GETAGE, TestBean.class, 5)).as("Matched getAge method").isTrue();
		assertThat(union.matches(ITESTBEAN_SETAGE, TestBean.class, 5)).as("Didn't match setAge method").isFalse();
	}

	@Test
	void dynamicMethodMatcherUnionWithClassFilters() {
		MethodMatcher union = MethodMatchers.union(
				new TestDynamicMethodMatcherWhichDoesNotMatch(), ClassFilter.TRUE,
				new TestDynamicMethodMatcherWhichMatches(), clazz -> false);
		assertThat(union.matches(ITESTBEAN_SETAGE, TestBean.class, 5)).as("Didn't match setAge method").isFalse();
	}

	@Test
	void dynamicIntroductionAwareMethodMatcherUnion() {
		// Dynamic, introduction-aware part only matches statically if there are introductions
		MethodMatcher union = MethodMatchers.union(
				new TestDynamicIntroductionAwareMethodMatcher(), new StartsWithMatcher("get"));
		assertDynamicIntroductionAwareUnionMatches(union);

		union = MethodMatchers.union(
				new StartsWithMatcher("get"), ClassFilter.TRUE,
				new TestDynamicIntroductionAwareMethodMatcher(), ClassFilter.TRUE);
		assertDynamicIntroductionAwareUnionMatches(union);
	}

	private void assertDynamicIntroductionAwareUnionMatches(MethodMatcher union) {
		assertThat(union).isInstanceOf(IntroductionAwareMethodMatcher.class);
		assertThat(union.isRuntime()).as("Union is a dynamic matcher").isTrue();
		assertThat(MethodMatchers.matches(union, ITESTBEAN_SETAGE, TestBean.class, false))
				.as("Didn't match setAge method without introductions").isFalse();
		assertThat(MethodMatchers.matches(union, ITESTBEAN_SETAGE, TestBean.class, true))
				.as("Matched setAge method with introductions").isTrue();
		assertThat(union.matches(ITESTBEAN_SETAGE, TestBean.class, 5)).as("Matched setAge method").isTrue();
		assertThat(union.matches(ITESTBEAN_GETAGE, TestBean.class)).as("Matched getAge method").isTrue();
	}

	@Test
	void unionEquals() {
		MethodMatcher first = MethodMatchers.union(MethodMatcher.TRUE, MethodMatcher.TRUE);
		MethodMatcher second = new ComposablePointcut(MethodMatcher.TRUE).union(new ComposablePointcut(MethodMatcher.TRUE)).getMethodMatcher();
		assertThat(first).isEqualTo(second);
		assertThat(second).isEqualTo(first);
	}

	@Test
	void negateMethodMatcher() {
		MethodMatcher getterMatcher = new StartsWithMatcher("get");
		MethodMatcher negate = MethodMatchers.negate(getterMatcher);
		assertThat(negate.matches(ITESTBEAN_SETAGE, int.class)).isTrue();
	}

	@Test
	void negateTrueMethodMatcher() {
		MethodMatcher negate = MethodMatchers.negate(MethodMatcher.TRUE);
		assertThat(negate.matches(TEST_METHOD, String.class)).isFalse();
		assertThat(negate.matches(TEST_METHOD, Object.class)).isFalse();
		assertThat(negate.matches(TEST_METHOD, Integer.class)).isFalse();
	}

	@Test
	void negateTrueMethodMatcherAppliedTwice() {
		MethodMatcher negate = MethodMatchers.negate(MethodMatchers.negate(MethodMatcher.TRUE));
		assertThat(negate.matches(TEST_METHOD, String.class)).isTrue();
		assertThat(negate.matches(TEST_METHOD, Object.class)).isTrue();
		assertThat(negate.matches(TEST_METHOD, Integer.class)).isTrue();
	}

	@Test
	void negateIsNotEqualsToOriginalMatcher() {
		MethodMatcher original = MethodMatcher.TRUE;
		MethodMatcher negate = MethodMatchers.negate(original);
		assertThat(original).isNotEqualTo(negate);
	}

	@Test
	void negateOnSameMatcherIsEquals() {
		MethodMatcher original = MethodMatcher.TRUE;
		MethodMatcher first = MethodMatchers.negate(original);
		MethodMatcher second = MethodMatchers.negate(original);
		assertThat(first).isEqualTo(second);
	}

	@Test
	void negateHasNotSameHashCodeAsOriginalMatcher() {
		MethodMatcher original = MethodMatcher.TRUE;
		MethodMatcher negate = MethodMatchers.negate(original);
		assertThat(original).doesNotHaveSameHashCodeAs(negate);
	}

	@Test
	void negateOnSameMatcherHasSameHashCode() {
		MethodMatcher original = MethodMatcher.TRUE;
		MethodMatcher first = MethodMatchers.negate(original);
		MethodMatcher second = MethodMatchers.negate(original);
		assertThat(first).hasSameHashCodeAs(second);
	}

	@Test
	void toStringIncludesRepresentationOfOriginalMatcher() {
		MethodMatcher original = MethodMatcher.TRUE;
		assertThat(MethodMatchers.negate(original)).hasToString("Negate " + original);
	}


	public static class StartsWithMatcher extends StaticMethodMatcher {

		private final String prefix;

		public StartsWithMatcher(String s) {
			this.prefix = s;
		}

		@Override
		public boolean matches(Method m, @Nullable Class<?> targetClass) {
			return m.getName().startsWith(prefix);
		}
	}


	private static class TestDynamicMethodMatcherWhichMatches extends DynamicMethodMatcher {

		@Override
		public boolean matches(Method m, @Nullable Class<?> targetClass, Object... args) {
			return true;
		}
	}


	private static class TestDynamicGetterMatcherWhichMatches extends TestDynamicMethodMatcherWhichMatches {

		@Override
		public boolean matches(Method m, @Nullable Class<?> targetClass) {
			return m.getName().startsWith("get");
		}
	}


	private static class TestDynamicIntroductionAwareMethodMatcher extends TestDynamicMethodMatcherWhichMatches
			implements IntroductionAwareMethodMatcher {

		@Override
		public boolean matches(Method m, @Nullable Class<?> targetClass) {
			return matches(m, targetClass, false);
		}

		@Override
		public boolean matches(Method m, @Nullable Class<?> targetClass, boolean hasIntroductions) {
			return hasIntroductions;
		}
	}


	private static class TestDynamicMethodMatcherWhichDoesNotMatch extends DynamicMethodMatcher {

		@Override
		public boolean matches(Method m, @Nullable Class<?> targetClass, Object... args) {
			return false;
		}
	}

}

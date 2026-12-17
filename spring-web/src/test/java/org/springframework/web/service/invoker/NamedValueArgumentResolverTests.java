/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.web.service.invoker;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.apache.groovy.util.Maps;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import org.springframework.core.MethodParameter;
import org.springframework.core.annotation.AliasFor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.NumberFormat;
import org.springframework.format.support.DefaultFormattingConversionService;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.ObjectUtils;
import org.springframework.web.bind.annotation.ValueConstants;
import org.springframework.web.service.annotation.GetExchange;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/**
 * Tests for {@link AbstractNamedValueArgumentResolver} through a
 * {@link TestValue @TestValue} annotation and {@link TestNamedValueArgumentResolver}.
 *
 * @author Rossen Stoyanchev
 * @author Olga Maciaszek-Sharma
 */
class NamedValueArgumentResolverTests {

	private final TestExchangeAdapter client = new TestExchangeAdapter();

	private final TestNamedValueArgumentResolver argumentResolver = new TestNamedValueArgumentResolver();

	private final Service service = HttpServiceProxyFactory.builderFor(this.client)
			.customArgumentResolver(this.argumentResolver)
			.build()
			.createClient(Service.class);


	@Test
	void stringTestValue() {
		this.service.executeString("test");
		assertTestValue("value", "test");
	}

	@Test // gh-29095
	void dateTestValue() {
		this.service.executeDate(LocalDate.of(2022, 9, 16));
		assertTestValue("value", "2022-09-16");
	}

	@Test // gh-33794
	void dateNullValue() {
		this.service.executeDate(null);
		assertTestValue("value");
	}

	@Test
	void objectTestValue() {
		this.service.execute(Boolean.TRUE);
		assertTestValue("value", "true");
	}

	@Test
	void listTestValue() {
		this.service.executeList(List.of("test1", Boolean.TRUE, "test3"));
		assertTestValue("testValues", "test1", "true", "test3");
	}

	@Test
	void arrayTestValue() {
		this.service.executeArray("test1", Boolean.FALSE, "test3");
		assertTestValue("testValues", "test1", "false", "test3");
	}

	@Test
	void primitiveArrayTestValue() {
		this.service.executePrimitiveArray(new int[] {1, 2, 3});
		assertTestValue("testValues", "1", "2", "3");
	}

	@Test  // gh-37893
	void listWithNumberFormat() {
		this.service.executeListWithNumberFormat(List.of(1, 2, 3));
		assertTestValue("testValues", "001", "002", "003");
	}

	@Test  // gh-37893
	void arrayWithNumberFormat() {
		this.service.executeArrayWithNumberFormat(1, 2, 3);
		assertTestValue("testValues", "001", "002", "003");
	}

	@Test  // gh-37893
	void primitiveArrayWithNumberFormat() {
		this.service.executePrimitiveArrayWithNumberFormat(1, 2, 3);
		assertTestValue("testValues", "001", "002", "003");
	}

	@Test  // gh-37893
	void arrayWithDateTimeFormat() {
		this.service.executeArrayWithDateTimeFormat(LocalDate.of(2026, 12, 16), LocalDate.of(2026, 12, 17));
		assertTestValue("testValues", "16.12.2026", "17.12.2026");
	}

	@Test  // gh-37897
	void genericTestValue() {
		initClient(IntegerService.class).executeGeneric(7);
		assertTestValue("testValue", "007");
	}

	@Test  // gh-37897
	void genericListTestValue() {
		initClient(IntegerService.class).executeGenericList(List.of(7, 8));
		assertTestValue("testValues", "007", "008");
	}

	@Test
	void namedTestValue() {
		this.service.executeNamed("test");
		assertTestValue("valueRenamed", "test");
	}

	@SuppressWarnings("ConstantConditions")
	@Test
	void nullTestValueRequired() {
		assertThatIllegalArgumentException().isThrownBy(() -> this.service.executeString(null));
	}

	@Test
	void nullTestValueNotRequired() {
		this.service.executeNotRequired(null);
		assertTestValue("value");
	}

	@Test
	void nullTestValueWithDefaultValue() {
		this.service.executeWithDefaultValue(null);
		assertTestValue("value", "default");
	}

	@Test
	void optionalStringTestValue() {
		this.service.executeOptional(Optional.of("test"));
		assertTestValue("value", "test");
	}

	@Test
	void optionalObjectTestValue() {
		this.service.executeOptional(Optional.of(Boolean.TRUE));
		assertTestValue("value", "true");
	}

	@Test
	void optionalEmpty() {
		this.service.executeOptional(Optional.empty());
		assertTestValue("value");
	}

	@Test
	void optionalEmptyWithDefaultValue() {
		this.service.executeOptionalWithDefaultValue(Optional.empty());
		assertTestValue("value", "default");
	}

	@Test
	void mapOfTestValues() {
		this.service.executeMap(Maps.of("value1", "true", "value2", "false"));
		assertTestValue("value1", "true");
		assertTestValue("value2", "false");
	}

	@Test
	void mapOfTestValuesIsNull() {
		assertThatIllegalArgumentException().isThrownBy(() -> this.service.executeMap(null));
	}

	@Test
	void mapOfTestValuesHasOptionalValue() {
		this.service.executeMapWithOptionalValue(Map.of("value", Optional.of("test")));
		assertTestValue("value", "test");
	}

	@Test
	void nullTestValueWithNullable() {
		this.service.executeNullable(null);
		assertTestValue("value");
	}

	private <S> S initClient(Class<S> serviceType) {
		return HttpServiceProxyFactory.builderFor(this.client)
				.customArgumentResolver(this.argumentResolver)
				.build()
				.createClient(serviceType);
	}

	private void assertTestValue(String key, String... values) {
		List<String> actualValues = this.argumentResolver.getTestValues().get(key);
		if (ObjectUtils.isEmpty(values)) {
			assertThat(actualValues).isNull();
		}
		else {
			assertThat(actualValues).containsOnly(values);
		}
	}


	@SuppressWarnings("OptionalUsedAsFieldOrParameterType")
	private interface Service {

		@GetExchange
		void executeString(@TestValue String value);

		@GetExchange
		void executeDate(@Nullable @TestValue(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate value);

		@GetExchange
		void execute(@TestValue Object value);

		@GetExchange
		void executeList(@TestValue List<Object> testValues);

		@GetExchange
		void executeArray(@TestValue Object... testValues);

		@GetExchange
		void executePrimitiveArray(@TestValue int[] testValues);

		@GetExchange
		void executeListWithNumberFormat(@TestValue @NumberFormat(pattern = "000") List<Integer> testValues);

		@GetExchange
		void executeArrayWithNumberFormat(@TestValue @NumberFormat(pattern = "000") Integer... testValues);

		@GetExchange
		void executePrimitiveArrayWithNumberFormat(@TestValue @NumberFormat(pattern = "000") int... testValues);

		@GetExchange
		void executeArrayWithDateTimeFormat(@TestValue @DateTimeFormat(pattern = "dd.MM.yyyy") LocalDate... testValues);

		@GetExchange
		void executeNamed(@TestValue(name = "valueRenamed") String value);

		@GetExchange
		void executeNotRequired(@Nullable @TestValue(required = false) String value);

		@GetExchange
		void executeWithDefaultValue(@Nullable @TestValue(defaultValue = "default") String value);

		@GetExchange
		void executeOptional(@TestValue Optional<Object> value);

		@GetExchange
		void executeOptionalWithDefaultValue(@TestValue(defaultValue = "default") Optional<Object> value);

		@GetExchange
		void executeMap(@Nullable @TestValue Map<String, String> value);

		@GetExchange
		void executeMapWithOptionalValue(@TestValue Map<String, Optional<String>> values);

		@GetExchange
		void executeNullable(@Nullable @TestValue String value);

	}


	private interface GenericService<V> {

		@GetExchange
		void executeGeneric(@TestValue @NumberFormat(pattern = "000") V testValue);

		@GetExchange
		void executeGenericList(@TestValue @NumberFormat(pattern = "000") List<V> testValues);
	}


	private interface IntegerService extends GenericService<Integer> {
	}


	private static class TestNamedValueArgumentResolver extends AbstractNamedValueArgumentResolver {

		private final MultiValueMap<String, String> testValues = new LinkedMultiValueMap<>();

		TestNamedValueArgumentResolver() {
			super(new DefaultFormattingConversionService());
		}

		public MultiValueMap<String, String> getTestValues() {
			return this.testValues;
		}

		@Override
		protected NamedValueInfo createNamedValueInfo(MethodParameter parameter) {
			TestValue annot = parameter.getParameterAnnotation(TestValue.class);
			return (annot == null ? null :
					new NamedValueInfo(annot.name(), annot.required(), annot.defaultValue(), "test value", true));
		}

		@Override
		protected void addRequestValue(String name, Object value, MethodParameter parameter, HttpRequestValues.Builder requestValues) {
			this.testValues.add(name, (String) value);
		}
	}


	@Target(ElementType.PARAMETER)
	@Retention(RetentionPolicy.RUNTIME)
	@Documented
	@interface TestValue {

		@AliasFor("name")
		String value() default "";

		@AliasFor("value")
		String name() default "";

		boolean required() default true;

		String defaultValue() default ValueConstants.DEFAULT_NONE;

	}

}

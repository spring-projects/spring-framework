/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.core.annotation;

import java.io.InputStream;
import java.lang.annotation.Annotation;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link AttributeMethods}.
 *
 * @author Phillip Webb
 */
class AttributeMethodsTests {

	@Test
	void forAnnotationTypeWhenNullReturnsNone() {
		AttributeMethods methods = AttributeMethods.forAnnotationType(null);
		assertThat(methods).isSameAs(AttributeMethods.NONE);
	}

	@Test
	void forAnnotationTypeWhenHasNoAttributesReturnsNone() {
		AttributeMethods methods = AttributeMethods.forAnnotationType(NoAttributes.class);
		assertThat(methods).isSameAs(AttributeMethods.NONE);
	}

	@Test
	void forAnnotationTypeWhenHasMultipleAttributesReturnsAttributes() {
		AttributeMethods methods = AttributeMethods.forAnnotationType(MultipleAttributes.class);
		assertThat(methods.get("value").getName()).isEqualTo("value");
		assertThat(methods.get("intValue").getName()).isEqualTo("intValue");
		assertThat(getAll(methods)).flatExtracting(Method::getName).containsExactly("intValue", "value");
	}

	@Test
	void indexOfNameReturnsIndex() {
		AttributeMethods methods = AttributeMethods.forAnnotationType(MultipleAttributes.class);
		assertThat(methods.indexOf("value")).isEqualTo(1);
	}

	@Test
	void indexOfMethodReturnsIndex() throws Exception {
		AttributeMethods methods = AttributeMethods.forAnnotationType(MultipleAttributes.class);
		Method method = MultipleAttributes.class.getDeclaredMethod("value");
		assertThat(methods.indexOf(method)).isEqualTo(1);
	}

	@Test
	void sizeReturnsSize() {
		AttributeMethods methods = AttributeMethods.forAnnotationType(MultipleAttributes.class);
		assertThat(methods.size()).isEqualTo(2);
	}

	@Test
	void canThrowTypeNotPresentExceptionWhenHasClassAttributeReturnsTrue() {
		AttributeMethods methods = AttributeMethods.forAnnotationType(ClassValue.class);
		assertThat(methods.canThrowTypeNotPresentException(0)).isTrue();
	}

	@Test
	void canThrowTypeNotPresentExceptionWhenHasClassArrayAttributeReturnsTrue() {
		AttributeMethods methods = AttributeMethods.forAnnotationType(ClassArrayValue.class);
		assertThat(methods.canThrowTypeNotPresentException(0)).isTrue();
	}

	@Test
	void canThrowTypeNotPresentExceptionWhenHasEnumArrayAttributeReturnsTrue() {
		AttributeMethods methods = AttributeMethods.forAnnotationType(EnumArrayValue.class);
		assertThat(methods.canThrowTypeNotPresentException(0)).isTrue();
	}

	@Test
	void canThrowTypeNotPresentExceptionWhenHasNonEnumArrayAttributeReturnsFalse() {
		AttributeMethods methods = AttributeMethods.forAnnotationType(StringArrayValue.class);
		assertThat(methods.canThrowTypeNotPresentException(0)).isFalse();
	}

	@Test
	void canThrowTypeNotPresentExceptionWhenHasAnnotationAttributeReturnsTrue() {
		AttributeMethods methods = AttributeMethods.forAnnotationType(NestedValue.class);
		assertThat(methods.canThrowTypeNotPresentException(0)).isTrue();
	}

	@Test
	void canThrowTypeNotPresentExceptionWhenHasAnnotationArrayAttributeReturnsTrue() {
		AttributeMethods methods = AttributeMethods.forAnnotationType(NestedArrayValue.class);
		assertThat(methods.canThrowTypeNotPresentException(0)).isTrue();
	}

	@Test
	void canThrowTypeNotPresentExceptionWhenNotClassOrClassArrayAttributeReturnsFalse() {
		AttributeMethods methods = AttributeMethods.forAnnotationType(ValueOnly.class);
		assertThat(methods.canThrowTypeNotPresentException(0)).isFalse();
	}

	@Test
	void hasDefaultValueMethodWhenHasDefaultValueMethodReturnsTrue() {
		AttributeMethods methods = AttributeMethods.forAnnotationType(DefaultValueAttribute.class);
		assertThat(methods.hasDefaultValueMethod()).isTrue();
	}

	@Test
	void hasDefaultValueMethodWhenHasNoDefaultValueMethodsReturnsFalse() {
		AttributeMethods methods = AttributeMethods.forAnnotationType(MultipleAttributes.class);
		assertThat(methods.hasDefaultValueMethod()).isFalse();
	}

	@Test
	void isValidWhenHasTypeNotPresentExceptionReturnsFalse() {
		ClassValue annotation = mockAnnotation(ClassValue.class);
		given(annotation.value()).willThrow(TypeNotPresentException.class);
		AttributeMethods attributes = AttributeMethods.forAnnotationType(annotation.annotationType());
		assertThat(attributes.canLoad(annotation, getClass())).isFalse();
	}

	@Test
	@SuppressWarnings({ "unchecked", "rawtypes" })
	void isValidWhenDoesNotHaveTypeNotPresentExceptionReturnsTrue() {
		ClassValue annotation = mock();
		given(annotation.value()).willReturn((Class) InputStream.class);
		AttributeMethods attributes = AttributeMethods.forAnnotationType(annotation.annotationType());
		assertThat(attributes.canLoad(annotation, getClass())).isTrue();
	}

	@Test
	void validateWhenHasTypeNotPresentExceptionThrowsException() {
		ClassValue annotation = mockAnnotation(ClassValue.class);
		given(annotation.value()).willThrow(TypeNotPresentException.class);
		AttributeMethods attributes = AttributeMethods.forAnnotationType(annotation.annotationType());
		assertThatIllegalStateException().isThrownBy(() -> attributes.validate(annotation));
	}

	@Test
	@SuppressWarnings({ "unchecked", "rawtypes" })
	void validateWhenDoesNotHaveTypeNotPresentExceptionThrowsNothing() {
		ClassValue annotation = mockAnnotation(ClassValue.class);
		given(annotation.value()).willReturn((Class) InputStream.class);
		AttributeMethods attributes = AttributeMethods.forAnnotationType(annotation.annotationType());
		attributes.validate(annotation);
	}

	@Test
	void isValidWhenHasEnumConstantNotPresentExceptionReturnsFalse() {
		EnumArrayValue annotation = mockAnnotation(EnumArrayValue.class);
		given(annotation.value()).willThrow(new EnumConstantNotPresentException(ExampleEnum.class, "MISSING"));
		AttributeMethods attributes = AttributeMethods.forAnnotationType(annotation.annotationType());
		assertThat(attributes.canLoad(annotation, getClass())).isFalse();
	}

	@Test
	void isValidWhenDoesNotHaveEnumConstantNotPresentExceptionReturnsTrue() {
		EnumArrayValue annotation = mockAnnotation(EnumArrayValue.class);
		given(annotation.value()).willReturn(new ExampleEnum[] {ExampleEnum.ONE});
		AttributeMethods attributes = AttributeMethods.forAnnotationType(annotation.annotationType());
		assertThat(attributes.canLoad(annotation, getClass())).isTrue();
	}

	@Test
	void validateWhenHasEnumConstantNotPresentExceptionThrowsException() {
		EnumArrayValue annotation = mockAnnotation(EnumArrayValue.class);
		given(annotation.value()).willThrow(new EnumConstantNotPresentException(ExampleEnum.class, "MISSING"));
		AttributeMethods attributes = AttributeMethods.forAnnotationType(annotation.annotationType());
		assertThatIllegalStateException().isThrownBy(() -> attributes.validate(annotation));
	}

	@Test
	void validateWhenDoesNotHaveEnumConstantNotPresentExceptionThrowsNothing() {
		EnumArrayValue annotation = mockAnnotation(EnumArrayValue.class);
		given(annotation.value()).willReturn(new ExampleEnum[] {ExampleEnum.ONE});
		AttributeMethods attributes = AttributeMethods.forAnnotationType(annotation.annotationType());
		attributes.validate(annotation);
	}

	@Test
	void isValidWhenNestedAnnotationHasEnumConstantNotPresentExceptionReturnsFalse() {
		EnumValueInner inner = mockBrokenEnumValueInner();
		NestedValue annotation = mockAnnotation(NestedValue.class);
		when(annotation.value()).thenReturn(inner);
		AttributeMethods attributes = AttributeMethods.forAnnotationType(annotation.annotationType());
		assertThat(attributes.canLoad(annotation, getClass())).isFalse();
	}

	@Test
	void isValidWhenNestedAnnotationDoesNotHaveEnumConstantNotPresentExceptionReturnsTrue() {
		EnumValueInner inner = mockHealthyEnumValueInner();
		NestedValue annotation = mockAnnotation(NestedValue.class);
		when(annotation.value()).thenReturn(inner);
		AttributeMethods attributes = AttributeMethods.forAnnotationType(annotation.annotationType());
		assertThat(attributes.canLoad(annotation, getClass())).isTrue();
	}

	@Test
	void validateWhenNestedAnnotationHasEnumConstantNotPresentExceptionThrowsException() {
		EnumValueInner inner = mockBrokenEnumValueInner();
		NestedValue annotation = mockAnnotation(NestedValue.class);
		when(annotation.value()).thenReturn(inner);
		AttributeMethods attributes = AttributeMethods.forAnnotationType(annotation.annotationType());
		assertThatIllegalStateException().isThrownBy(() -> attributes.validate(annotation))
				.withMessageContaining("EnumValueInner")
				.withCauseInstanceOf(EnumConstantNotPresentException.class);
	}

	@Test
	void validateWhenNestedAnnotationDoesNotHaveEnumConstantNotPresentExceptionThrowsNothing() {
		EnumValueInner inner = mockHealthyEnumValueInner();
		NestedValue annotation = mockAnnotation(NestedValue.class);
		when(annotation.value()).thenReturn(inner);
		AttributeMethods attributes = AttributeMethods.forAnnotationType(annotation.annotationType());
		attributes.validate(annotation);
	}

	@Test
	void isValidWhenNestedAnnotationArrayHasEnumConstantNotPresentExceptionReturnsFalse() {
		EnumValueInner inner = mockBrokenEnumValueInner();
		NestedArrayValue annotation = mockAnnotation(NestedArrayValue.class);
		when(annotation.value()).thenReturn(new EnumValueInner[] {inner});
		AttributeMethods attributes = AttributeMethods.forAnnotationType(annotation.annotationType());
		assertThat(attributes.canLoad(annotation, getClass())).isFalse();
	}

	@Test
	void isValidWhenNestedAnnotationArrayDoesNotHaveEnumConstantNotPresentExceptionReturnsTrue() {
		EnumValueInner inner = mockHealthyEnumValueInner();
		NestedArrayValue annotation = mockAnnotation(NestedArrayValue.class);
		when(annotation.value()).thenReturn(new EnumValueInner[] {inner});
		AttributeMethods attributes = AttributeMethods.forAnnotationType(annotation.annotationType());
		assertThat(attributes.canLoad(annotation, getClass())).isTrue();
	}

	@Test
	void isValidWhenNestedAnnotationArrayIsEmptyReturnsTrue() {
		NestedArrayValue annotation = mockAnnotation(NestedArrayValue.class);
		when(annotation.value()).thenReturn(new EnumValueInner[0]);
		AttributeMethods attributes = AttributeMethods.forAnnotationType(annotation.annotationType());
		assertThat(attributes.canLoad(annotation, getClass())).isTrue();
	}

	@Test
	void validateWhenNestedAnnotationArrayHasEnumConstantNotPresentExceptionThrowsException() {
		EnumValueInner inner = mockBrokenEnumValueInner();
		NestedArrayValue annotation = mockAnnotation(NestedArrayValue.class);
		when(annotation.value()).thenReturn(new EnumValueInner[] {inner});
		AttributeMethods attributes = AttributeMethods.forAnnotationType(annotation.annotationType());
		assertThatIllegalStateException().isThrownBy(() -> attributes.validate(annotation))
				.withMessageContaining("EnumValueInner")
				.withCauseInstanceOf(EnumConstantNotPresentException.class);
	}

	@Test
	void isValidWhenDeeplyNestedAnnotationHasEnumConstantNotPresentExceptionReturnsFalse() {
		EnumValueInner inner = mockBrokenEnumValueInner();
		NestedValue nested = mockAnnotation(NestedValue.class);
		when(nested.value()).thenReturn(inner);
		DeepNestedValue annotation = mockAnnotation(DeepNestedValue.class);
		when(annotation.value()).thenReturn(nested);
		AttributeMethods attributes = AttributeMethods.forAnnotationType(annotation.annotationType());
		assertThat(attributes.canLoad(annotation, getClass())).isFalse();
	}

	@Test
	void validateWhenDeeplyNestedAnnotationHasEnumConstantNotPresentExceptionThrowsException() {
		EnumValueInner inner = mockBrokenEnumValueInner();
		NestedValue nested = mockAnnotation(NestedValue.class);
		when(nested.value()).thenReturn(inner);
		DeepNestedValue annotation = mockAnnotation(DeepNestedValue.class);
		when(annotation.value()).thenReturn(nested);
		AttributeMethods attributes = AttributeMethods.forAnnotationType(annotation.annotationType());
		assertThatIllegalStateException().isThrownBy(() -> attributes.validate(annotation))
				.withMessageContaining("EnumValueInner")
				.withCauseInstanceOf(EnumConstantNotPresentException.class);
	}

	private EnumValueInner mockBrokenEnumValueInner() {
		EnumValueInner inner = mockAnnotation(EnumValueInner.class);
		when(inner.value()).thenThrow(new EnumConstantNotPresentException(ExampleEnum.class, "MISSING"));
		return inner;
	}

	private EnumValueInner mockHealthyEnumValueInner() {
		EnumValueInner inner = mockAnnotation(EnumValueInner.class);
		when(inner.value()).thenReturn(ExampleEnum.ONE);
		return inner;
	}

	private List<Method> getAll(AttributeMethods attributes) {
		List<Method> result = new ArrayList<>(attributes.size());
		for (int i = 0; i < attributes.size(); i++) {
			result.add(attributes.get(i));
		}
		return result;
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private <A extends Annotation> A mockAnnotation(Class<A> annotationType) {
		A annotation = mock(annotationType);
		given(annotation.annotationType()).willReturn((Class) annotationType);
		return annotation;
	}

	@Retention(RetentionPolicy.RUNTIME)
	@interface NoAttributes {
	}

	@Retention(RetentionPolicy.RUNTIME)
	@interface MultipleAttributes {

		int intValue();

		String value();

	}

	@Retention(RetentionPolicy.RUNTIME)
	@interface ValueOnly {

		String value();

	}

	@Retention(RetentionPolicy.RUNTIME)
	@interface NonValueOnly {

		String test();

	}

	@Retention(RetentionPolicy.RUNTIME)
	@interface ClassValue {

		Class<?> value();

	}

	@Retention(RetentionPolicy.RUNTIME)
	@interface ClassArrayValue {

		Class<?>[] value();

	}

	@Retention(RetentionPolicy.RUNTIME)
	@interface DefaultValueAttribute {

		String one();

		String two();

		String three() default "3";

	}

	@Retention(RetentionPolicy.RUNTIME)
	@interface EnumArrayValue {

		ExampleEnum[] value();

	}

	@Retention(RetentionPolicy.RUNTIME)
	@interface StringArrayValue {

		String[] value();

	}

	@Retention(RetentionPolicy.RUNTIME)
	@interface EnumValueInner {

		ExampleEnum value();

	}

	@Retention(RetentionPolicy.RUNTIME)
	@interface NestedValue {

		EnumValueInner value();

	}

	@Retention(RetentionPolicy.RUNTIME)
	@interface NestedArrayValue {

		EnumValueInner[] value();

	}

	@Retention(RetentionPolicy.RUNTIME)
	@interface DeepNestedValue {

		NestedValue value();

	}

	enum ExampleEnum {

		ONE

	}

}

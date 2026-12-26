/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.validation;

import java.beans.PropertyEditor;
import java.lang.annotation.Annotation;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.function.Predicate;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.jspecify.annotations.Nullable;

import org.springframework.beans.BeanInstantiationException;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.ConfigurablePropertyAccessor;
import org.springframework.beans.InvalidPropertyPathException;
import org.springframework.beans.MutablePropertyValues;
import org.springframework.beans.NotWritablePropertyException;
import org.springframework.beans.PropertyAccessException;
import org.springframework.beans.PropertyAccessor;
import org.springframework.beans.PropertyBatchUpdateException;
import org.springframework.beans.PropertyEditorRegistrar;
import org.springframework.beans.PropertyEditorRegistry;
import org.springframework.beans.PropertyPath;
import org.springframework.beans.PropertyPathDepthExceededException;
import org.springframework.beans.PropertyValue;
import org.springframework.beans.PropertyValues;
import org.springframework.beans.SimpleTypeConverter;
import org.springframework.beans.TypeConverter;
import org.springframework.beans.TypeMismatchException;
import org.springframework.core.CollectionFactory;
import org.springframework.core.KotlinDetector;
import org.springframework.core.MethodParameter;
import org.springframework.core.ResolvableType;
import org.springframework.core.convert.ConversionService;
import org.springframework.core.convert.TypeDescriptor;
import org.springframework.format.Formatter;
import org.springframework.format.support.FormatterPropertyEditorAdapter;
import org.springframework.util.Assert;
import org.springframework.util.ObjectUtils;
import org.springframework.util.PatternMatchUtils;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.ValidationAnnotationUtils;

/**
 * Binder that allows applying property values to a target object via constructor
 * and setter injection, and also supports validation and binding result analysis.
 *
 * <p>Property values are applied via JavaBeans setters by default. As an
 * alternative, property values can be applied directly to the fields of the
 * target object: see the {@link #initDirectFieldAccess()} method.
 *
 * <p>The binding process can be customized by specifying allowed field patterns,
 * required fields, custom editors, etc.
 *
 * <p><strong>WARNING</strong>: Data binding can lead to security issues by exposing
 * parts of the object graph that are not meant to be accessed or modified by
 * external clients. Therefore, the design and use of data binding should be considered
 * carefully with regard to security. For more details, please refer to the dedicated
 * sections on data binding for
 * <a href="https://docs.spring.io/spring-framework/reference/web/webmvc/mvc-data-binding.html#mvc-data-binding-design">Spring Web MVC</a> and
 * <a href="https://docs.spring.io/spring-framework/reference/web/webflux/data-binding.html#webflux-data-binding-design">Spring WebFlux</a>
 * in the reference manual.
 *
 * <p>The binding results can be examined via the {@link BindingResult} interface,
 * extending the {@link Errors} interface: see the {@link #getBindingResult()} method.
 * Missing fields and property access exceptions will be converted to {@link FieldError FieldErrors},
 * collected in the Errors instance, using the following error codes:
 *
 * <ul>
 * <li>Missing field error: "required"
 * <li>Type mismatch error: "typeMismatch"
 * <li>Method invocation error: "methodInvocation"
 * </ul>
 *
 * <p>By default, binding errors get resolved through the {@link BindingErrorProcessor}
 * strategy, processing for missing fields and property access exceptions: see the
 * {@link #setBindingErrorProcessor} method. You can override the default strategy
 * if needed, for example to generate different error codes.
 *
 * <p>Custom validation errors can be added afterwards. You will typically want to resolve
 * such error codes into proper user-visible error messages; this can be achieved through
 * resolving each error via a {@link org.springframework.context.MessageSource}, which is
 * able to resolve an {@link ObjectError}/{@link FieldError} through its
 * {@link org.springframework.context.MessageSource#getMessage(org.springframework.context.MessageSourceResolvable, java.util.Locale)}
 * method. The list of message codes can be customized through the {@link MessageCodesResolver}
 * strategy: see the {@link #setMessageCodesResolver} method. {@link DefaultMessageCodesResolver}'s
 * javadoc states details on the default resolution rules.
 *
 * <p>This generic data binder can be used in any kind of environment.
 *
 * @author Rod Johnson
 * @author Juergen Hoeller
 * @author Rob Harrop
 * @author Stephane Nicoll
 * @author Kazuki Shimizu
 * @author Sam Brannen
 * @see #setAllowedFields
 * @see #setRequiredFields
 * @see #registerCustomEditor
 * @see #setMessageCodesResolver
 * @see #setBindingErrorProcessor
 * @see #initDirectFieldAccess
 * @see #construct
 * @see #bind
 * @see #getBindingResult
 * @see DefaultMessageCodesResolver
 * @see DefaultBindingErrorProcessor
 * @see org.springframework.context.MessageSource
 */
public class DataBinder implements PropertyEditorRegistry, TypeConverter {

	/** Default object name used for binding: {@value}. */
	public static final String DEFAULT_OBJECT_NAME = "target";

	/**
	 * Default limit for array and collection growing: {@value}.
	 * @since 3.1
	 */
	public static final int DEFAULT_AUTO_GROW_COLLECTION_LIMIT = 256;

	/**
	 * Default maximum nesting depth for constructor binding: {@value}.
	 * @since 7.1.1
	 * @see #setMaxNestedConstructorDepth(int)
	 */
	public static final int DEFAULT_MAX_NESTED_CONSTRUCTOR_DEPTH = 100;


	/**
	 * We'll create a lot of DataBinder instances: Let's use a static logger.
	 */
	protected static final Log logger = LogFactory.getLog(DataBinder.class);

	/** Internal constant for constructor binding via "[]". */
	private static final int NO_INDEX = -1;


	private @Nullable Object target;

	private @Nullable Set<String> constructorArgumentNames;

	@Nullable ResolvableType targetType;

	private final String objectName;

	private @Nullable AbstractPropertyBindingResult bindingResult;

	private boolean directFieldAccess = false;

	private @Nullable ExtendedTypeConverter typeConverter;

	private boolean declarativeBinding = false;

	private boolean ignoreUnknownFields = true;

	private boolean ignoreInvalidFields = false;

	private boolean autoGrowNestedPaths = true;

	private int autoGrowCollectionLimit = DEFAULT_AUTO_GROW_COLLECTION_LIMIT;

	private int maxNestedPathDepth = ConfigurablePropertyAccessor.DEFAULT_MAX_NESTED_PATH_DEPTH;

	private int maxNestedConstructorDepth = DEFAULT_MAX_NESTED_CONSTRUCTOR_DEPTH;

	private String @Nullable [] allowedFields;

	private String @Nullable [] disallowedFields;

	private String @Nullable [] requiredFields;

	private @Nullable NameResolver nameResolver;

	private @Nullable ConversionService conversionService;

	private @Nullable MessageCodesResolver messageCodesResolver;

	private BindingErrorProcessor bindingErrorProcessor = new DefaultBindingErrorProcessor();

	private final List<Validator> validators = new ArrayList<>();

	private @Nullable Predicate<Validator> excludedValidators;


	/**
	 * Create a new DataBinder instance, with default object name.
	 * @param target the target object to bind onto (or {@code null}
	 * if the binder is just used to convert a plain parameter value)
	 * @see #DEFAULT_OBJECT_NAME
	 */
	public DataBinder(@Nullable Object target) {
		this(target, DEFAULT_OBJECT_NAME);
	}

	/**
	 * Create a new DataBinder instance.
	 * @param target the target object to bind onto (or {@code null}
	 * if the binder is just used to convert a plain parameter value)
	 * @param objectName the name of the target object
	 */
	public DataBinder(@Nullable Object target, String objectName) {
		this.target = ObjectUtils.unwrapOptional(target);
		this.objectName = objectName;
	}


	/**
	 * Return the wrapped target object.
	 * <p>If the target object is {@code null} and {@link #getTargetType()} is set,
	 * then {@link #construct(ValueResolver)} may be called to create the target.
	 */
	public @Nullable Object getTarget() {
		return this.target;
	}

	/**
	 * Return the name of the bound object.
	 */
	public String getObjectName() {
		return this.objectName;
	}

	/**
	 * Set the type for the target object. When the target is {@code null},
	 * setting the targetType allows using {@link #construct} to create the target.
	 * @param targetType the type of the target object
	 * @since 6.1
	 * @see #construct
	 */
	public void setTargetType(ResolvableType targetType) {
		Assert.state(this.target == null, "targetType is used to for target creation but target is already set");
		this.targetType = targetType;
	}

	/**
	 * Return the {@link #setTargetType configured} type for the target object.
	 * @since 6.1
	 */
	public @Nullable ResolvableType getTargetType() {
		return this.targetType;
	}

	/**
	 * Set whether this binder should attempt to "auto-grow" a nested path that contains a null value.
	 * <p>If "true", a null path location will be populated with a default object value and traversed
	 * instead of resulting in an exception. This flag also enables auto-growth of collection elements
	 * when accessing an out-of-bounds index.
	 * <p>Default is "true" on a standard DataBinder. Note that since Spring 4.1 this feature is supported
	 * for bean property access (DataBinder's default mode) and field access.
	 * <p>Used for setter/field injection via {@link #bind(PropertyValues)}, and not
	 * applicable to constructor binding via {@link #construct}.
	 * @since 3.0
	 * @see #initBeanPropertyAccess()
	 * @see #initDirectFieldAccess()
	 * @see org.springframework.beans.BeanWrapper#setAutoGrowNestedPaths
	 */
	public void setAutoGrowNestedPaths(boolean autoGrowNestedPaths) {
		Assert.state(this.bindingResult == null,
				"DataBinder is already initialized - call setAutoGrowNestedPaths before other configuration methods");
		this.autoGrowNestedPaths = autoGrowNestedPaths;
	}

	/**
	 * Return whether "auto-growing" of nested paths has been activated.
	 * @since 3.0
	 */
	public boolean isAutoGrowNestedPaths() {
		return this.autoGrowNestedPaths;
	}

	/**
	 * Specify the limit for array and collection/set/list auto-growing.
	 * <p>Default is 256, preventing OutOfMemoryErrors in case of large indexes.
	 * Raise this limit if your auto-growing needs are unusually high.
	 * <p>Used for setter and field injection via {@link #bind(PropertyValues)}
	 * as well as for list and array arguments in constructor binding via
	 * {@link #construct}; not applicable to map properties.
	 * @since 3.1
	 * @see #initBeanPropertyAccess()
	 * @see #initDirectFieldAccess()
	 * @see org.springframework.beans.BeanWrapper#setAutoGrowCollectionLimit
	 */
	public void setAutoGrowCollectionLimit(int autoGrowCollectionLimit) {
		Assert.state(this.bindingResult == null,
				"DataBinder is already initialized - call setAutoGrowCollectionLimit before other configuration methods");
		this.autoGrowCollectionLimit = autoGrowCollectionLimit;
	}

	/**
	 * Return the current limit for array and collection auto-growing.
	 * @since 3.1
	 */
	public int getAutoGrowCollectionLimit() {
		return this.autoGrowCollectionLimit;
	}

	/**
	 * Specify the maximum nesting depth permitted for a nested property path.
	 * <p>The nesting depth of a property path corresponds to the number of
	 * intermediate properties that must be traversed in order to reach the final
	 * property. For example, {@code "address.country.name"} has a nesting depth
	 * of 2, since the {@code address} and {@code country} properties must be
	 * traversed in order to reach the {@code name} property.
	 * <p>Default is {@link ConfigurablePropertyAccessor#DEFAULT_MAX_NESTED_PATH_DEPTH}.
	 * Note, however, that subclasses may apply a lower default for specific
	 * purposes, for example {@code WebDataBinder} for web data binding.
	 * <p>Applies to the names of the property values supplied for setter and
	 * field injection via {@link #bind(PropertyValues)}. As of 7.1.1,
	 * constructor binding via {@link #construct} is subject to the
	 * {@linkplain #setMaxNestedConstructorDepth maximum nesting depth for
	 * constructor binding} instead.
	 * <p>As of 7.1.1, a maximum nesting depth which is lower than the
	 * {@linkplain ConfigurablePropertyAccessor#DEFAULT_MAX_NESTED_PATH_DEPTH
	 * default for a property accessor} (100) does not restrict access to nested
	 * properties via this binder's {@link #getBindingResult() BindingResult},
	 * for example when a validator rejects the value of a nested field, since
	 * such property paths are not supplied as property values to be bound. The
	 * property accessor underlying the {@code BindingResult} is therefore
	 * configured with the higher of the given value and that default.
	 * @param maxNestedPathDepth the maximum nesting depth; must not be negative
	 * @since 7.1
	 * @see ConfigurablePropertyAccessor#setMaxNestedPathDepth(int)
	 * @see #setMaxNestedConstructorDepth(int)
	 */
	public void setMaxNestedPathDepth(int maxNestedPathDepth) {
		Assert.state(this.bindingResult == null,
				"DataBinder is already initialized - call setMaxNestedPathDepth before other configuration methods");
		Assert.isTrue(maxNestedPathDepth >= 0, "'maxNestedPathDepth' must not be negative");
		this.maxNestedPathDepth = maxNestedPathDepth;
	}

	/**
	 * Return the maximum nesting depth permitted for a nested property path.
	 * @since 7.1
	 */
	public int getMaxNestedPathDepth() {
		return this.maxNestedPathDepth;
	}

	/**
	 * Specify the maximum nesting depth permitted for constructor binding via
	 * {@link #construct}.
	 * <p>A constructor parameter which is itself an object is constructed
	 * recursively through a nested property path. The nesting depth corresponds
	 * to the number of constructors that must be invoked in order to create
	 * such nested constructor arguments. For example, binding
	 * {@code "address.country.name"} has a nesting depth of 2, since the
	 * {@code address} and {@code country} arguments must be constructed in order
	 * to supply the {@code name} argument.
	 * <p>Default is {@value #DEFAULT_MAX_NESTED_CONSTRUCTOR_DEPTH}.
	 * <p>In contrast to the {@linkplain #setMaxNestedPathDepth maximum nesting
	 * depth for nested property paths}, this limit does not apply to setter and
	 * field injection via {@link #bind(PropertyValues)}.
	 * @param maxNestedConstructorDepth the maximum nesting depth; must not be negative
	 * @since 7.1.1
	 * @see #setMaxNestedPathDepth(int)
	 */
	public void setMaxNestedConstructorDepth(int maxNestedConstructorDepth) {
		Assert.isTrue(maxNestedConstructorDepth >= 0, "'maxNestedConstructorDepth' must not be negative");
		this.maxNestedConstructorDepth = maxNestedConstructorDepth;
	}

	/**
	 * Return the maximum nesting depth permitted for constructor binding.
	 * @since 7.1.1
	 */
	public int getMaxNestedConstructorDepth() {
		return this.maxNestedConstructorDepth;
	}

	/**
	 * Initialize standard JavaBean property access for this DataBinder.
	 * <p>This is the default; an explicit call just leads to eager initialization.
	 * @see #initDirectFieldAccess()
	 * @see #createBeanPropertyBindingResult()
	 */
	public void initBeanPropertyAccess() {
		Assert.state(this.bindingResult == null,
				"DataBinder is already initialized - call initBeanPropertyAccess before other configuration methods");
		this.directFieldAccess = false;
	}

	/**
	 * Create the {@link AbstractPropertyBindingResult} instance using standard
	 * JavaBean property access.
	 * @since 4.2.1
	 */
	protected AbstractPropertyBindingResult createBeanPropertyBindingResult() {
		BeanPropertyBindingResult result = new BeanPropertyBindingResult(getTarget(), getObjectName(),
				isAutoGrowNestedPaths(), getAutoGrowCollectionLimit(), getPropertyAccessorMaxNestedPathDepth());

		if (this.conversionService != null) {
			result.initConversion(this.conversionService);
		}
		if (this.messageCodesResolver != null) {
			result.setMessageCodesResolver(this.messageCodesResolver);
		}

		return result;
	}

	/**
	 * Initialize direct field access for this DataBinder,
	 * as alternative to the default bean property access.
	 * <p>With direct field access, {@link #bind(PropertyValues)} applies
	 * property values directly to the fields of the target object and of any
	 * nested objects, matching the names of the property values against field
	 * names instead of JavaBeans property names. Fields are matched regardless
	 * of their visibility, including fields declared in superclasses. Setter
	 * and getter methods are not invoked, which means that any logic in such
	 * methods is bypassed. Field values are also read directly from fields when
	 * exposed through the {@link #getBindingResult() BindingResult}.
	 * <p>Direct field access does not affect constructor binding via
	 * {@link #construct}. Other settings &mdash; such as
	 * {@linkplain #setAllowedFields allowed fields},
	 * {@linkplain #setRequiredFields required fields},
	 * {@linkplain #setAutoGrowNestedPaths auto-growing of nested paths}, and the
	 * {@linkplain #setMaxNestedPathDepth maximum nesting depth} &mdash; apply
	 * in the same manner as with bean property access.
	 * <p>This method must be invoked before this DataBinder is initialized
	 * &mdash; for example, before registering custom editors, accessing the
	 * {@code BindingResult}, or binding &mdash; and results in an
	 * {@link IllegalStateException} otherwise.
	 * <p>Note that direct field access is not suitable for a target object
	 * that is a proxy, since state is typically held in the fields of the
	 * proxied object rather than in the proxy itself.
	 * <p>Binding to {@code final} fields is discouraged: recent Java versions
	 * issue a warning when a {@code final} field is modified via reflection,
	 * and future Java versions will prevent such modifications by default.
	 * Consider {@linkplain #construct constructor binding} for immutable
	 * target objects instead.
	 * <p><b>NOTE: This is an advanced option for trusted scenarios.</b>
	 * Do not use direct field access for data binding from untrusted sources.
	 * @see #initBeanPropertyAccess()
	 * @see #createDirectFieldBindingResult()
	 * @see org.springframework.beans.DirectFieldAccessor
	 */
	public void initDirectFieldAccess() {
		Assert.state(this.bindingResult == null,
				"DataBinder is already initialized - call initDirectFieldAccess before other configuration methods");
		this.directFieldAccess = true;
	}

	/**
	 * Create the {@link AbstractPropertyBindingResult} instance using direct
	 * field access.
	 * @since 4.2.1
	 */
	protected AbstractPropertyBindingResult createDirectFieldBindingResult() {
		DirectFieldBindingResult result = new DirectFieldBindingResult(getTarget(), getObjectName(),
				isAutoGrowNestedPaths(), getAutoGrowCollectionLimit(), getPropertyAccessorMaxNestedPathDepth());

		if (this.conversionService != null) {
			result.initConversion(this.conversionService);
		}
		if (this.messageCodesResolver != null) {
			result.setMessageCodesResolver(this.messageCodesResolver);
		}

		return result;
	}

	/**
	 * Determine the maximum nesting depth for the property accessor underlying
	 * this binder's BindingResult: the higher of the configured
	 * {@linkplain #getMaxNestedPathDepth() maximum nesting depth} and the
	 * default for a property accessor.
	 * <p>The names of property values to be bound are checked against the
	 * configured maximum nesting depth before they reach the property accessor.
	 */
	private int getPropertyAccessorMaxNestedPathDepth() {
		return Math.max(getMaxNestedPathDepth(), ConfigurablePropertyAccessor.DEFAULT_MAX_NESTED_PATH_DEPTH);
	}

	/**
	 * Return the internal BindingResult held by this DataBinder,
	 * as an AbstractPropertyBindingResult.
	 */
	protected AbstractPropertyBindingResult getInternalBindingResult() {
		if (this.bindingResult == null) {
			this.bindingResult = (this.directFieldAccess ?
					createDirectFieldBindingResult(): createBeanPropertyBindingResult());
		}
		return this.bindingResult;
	}

	/**
	 * Return the underlying PropertyAccessor of this binder's BindingResult.
	 */
	protected ConfigurablePropertyAccessor getPropertyAccessor() {
		return getInternalBindingResult().getPropertyAccessor();
	}

	/**
	 * Return this binder's underlying SimpleTypeConverter.
	 */
	protected SimpleTypeConverter getSimpleTypeConverter() {
		if (this.typeConverter == null) {
			this.typeConverter = new ExtendedTypeConverter();
			if (this.conversionService != null) {
				this.typeConverter.setConversionService(this.conversionService);
			}
		}
		return this.typeConverter;
	}

	/**
	 * Return the underlying TypeConverter of this binder's BindingResult.
	 */
	protected PropertyEditorRegistry getPropertyEditorRegistry() {
		if (getTarget() != null) {
			return getInternalBindingResult().getPropertyAccessor();
		}
		else {
			return getSimpleTypeConverter();
		}
	}

	/**
	 * Return the underlying TypeConverter of this binder's BindingResult.
	 */
	protected TypeConverter getTypeConverter() {
		if (getTarget() != null) {
			return getInternalBindingResult().getPropertyAccessor();
		}
		else {
			return getSimpleTypeConverter();
		}
	}

	/**
	 * Return the BindingResult instance created by this DataBinder.
	 * This allows for convenient access to the binding results after
	 * a bind operation.
	 * @return the BindingResult instance, to be treated as BindingResult
	 * or as Errors instance (Errors is a super-interface of BindingResult)
	 * @see Errors
	 * @see #bind
	 */
	public BindingResult getBindingResult() {
		return getInternalBindingResult();
	}

	/**
	 * Set whether to bind only fields explicitly intended for binding including:
	 * <ul>
	 * <li>Constructor binding via {@link #construct}.
	 * <li>Property binding with configured
	 * {@link #setAllowedFields(String...) allowedFields}.
	 * </ul>
	 * <p>Default is "false". Turn this on to limit binding to constructor
	 * parameters and allowed fields.
	 * @since 6.1
	 */
	public void setDeclarativeBinding(boolean declarativeBinding) {
		this.declarativeBinding = declarativeBinding;
	}

	/**
	 * Return whether to bind only fields intended for binding.
	 * @since 6.1
	 */
	public boolean isDeclarativeBinding() {
		return this.declarativeBinding;
	}

	/**
	 * Set whether to ignore unknown fields, that is, whether to ignore bind
	 * parameters that do not have corresponding fields in the target object.
	 * <p>Default is "true". Turn this off to enforce that all bind parameters
	 * must have a matching field in the target object.
	 * <p>This setting also applies to bind parameters whose names are not
	 * well-formed {@linkplain PropertyPath property paths} or exceed the
	 * {@linkplain #setMaxNestedPathDepth maximum nesting depth}: such
	 * parameters are ignored by default, and rejected with a
	 * {@link NotWritablePropertyException} otherwise. However, as of 7.1.1, a
	 * bind parameter which exceeds the maximum nesting depth and begins with a
	 * property of the target object is rejected with a
	 * {@link PropertyPathDepthExceededException} regardless of this setting.
	 * <p>Note that this setting only applies to <i>binding</i> operations
	 * on this DataBinder, not to <i>retrieving</i> values via its
	 * {@link #getBindingResult() BindingResult}.
	 * <p>Used for binding to fields with {@link #bind(PropertyValues)},
	 * and not applicable to constructor binding via {@link #construct}
	 * which uses only the values it needs.
	 * @see #bind
	 */
	public void setIgnoreUnknownFields(boolean ignoreUnknownFields) {
		this.ignoreUnknownFields = ignoreUnknownFields;
	}

	/**
	 * Return whether to ignore unknown fields when binding.
	 */
	public boolean isIgnoreUnknownFields() {
		return this.ignoreUnknownFields;
	}

	/**
	 * Set whether to ignore invalid fields, that is, whether to ignore bind
	 * parameters that have corresponding fields in the target object which are
	 * not accessible (for example because of null values in the nested path).
	 * <p>Default is "false". Turn this on to ignore bind parameters for
	 * nested objects in non-existing parts of the target object graph.
	 * <p>Note that this setting only applies to <i>binding</i> operations
	 * on this DataBinder, not to <i>retrieving</i> values via its
	 * {@link #getBindingResult() BindingResult}.
	 * <p>Used for binding to fields with {@link #bind(PropertyValues)}, and not
	 * applicable to constructor binding via {@link #construct},
	 * which uses only the values it needs.
	 * @see #bind
	 */
	public void setIgnoreInvalidFields(boolean ignoreInvalidFields) {
		this.ignoreInvalidFields = ignoreInvalidFields;
	}

	/**
	 * Return whether to ignore invalid fields when binding.
	 */
	public boolean isIgnoreInvalidFields() {
		return this.ignoreInvalidFields;
	}

	/**
	 * Register field patterns that should be allowed for binding.
	 * <p>Default is all fields.
	 * <p>Restrict this for example to avoid unwanted modifications by malicious
	 * users when binding HTTP request parameters.
	 * <p>Supports {@code "xxx*"}, {@code "*xxx"}, {@code "*xxx*"}, and
	 * {@code "xxx*yyy"} matches (with an arbitrary number of pattern parts), as
	 * well as direct equality.
	 * <p>The default implementation of this method stores allowed field patterns
	 * in {@linkplain PropertyPath#canonicalName() canonical} form. Subclasses
	 * which override this method must therefore take this into account.
	 * <p>More sophisticated matching can be implemented by overriding the
	 * {@link #isAllowed} method.
	 * <p>As of 7.1.1, a field which exceeds the
	 * {@linkplain #setMaxNestedPathDepth maximum nesting depth} and begins with
	 * a property of the target object is rejected with a
	 * {@link PropertyPathDepthExceededException} regardless of whether the field
	 * is allowed, since the field would have to be parsed in full in order to
	 * be matched against the allowed field patterns.
	 * <p>Used for binding to fields with {@link #bind(PropertyValues)}, and not
	 * applicable to constructor binding via {@link #construct},
	 * which uses only the values it needs.
	 * @param allowedFields array of allowed field patterns
	 * @see #isAllowed(String)
	 */
	public void setAllowedFields(String @Nullable ... allowedFields) {
		this.allowedFields = canonicalPropertyNames(allowedFields);
	}

	/**
	 * Return the field patterns that should be allowed for binding.
	 * @return array of allowed field patterns
	 * @see #setAllowedFields(String...)
	 */
	public String @Nullable [] getAllowedFields() {
		return this.allowedFields;
	}

	/**
	 * Register field patterns that should <i>not</i> be allowed for binding.
	 * <p>Default is none.
	 * <p>Mark fields as disallowed, for example to avoid unwanted
	 * modifications by malicious users when binding HTTP request parameters.
	 * <p>Supports {@code "xxx*"}, {@code "*xxx"}, {@code "*xxx*"}, and
	 * {@code "xxx*yyy"} matches (with an arbitrary number of pattern parts),
	 * as well as direct equality.
	 * <p>The default implementation of this method stores disallowed field
	 * patterns in {@linkplain PropertyPath#canonicalName() canonical} form,
	 * and subsequently pattern matching in {@link #isAllowed} is
	 * case-insensitive. Subclasses that override this method must therefore
	 * take this transformation into account.
	 * <p>More sophisticated matching can be implemented by overriding the
	 * {@link #isAllowed} method.
	 * <p>Alternatively, specify a list of <i>allowed</i> field patterns.
	 * <p>As of 7.1.1, a field which exceeds the
	 * {@linkplain #setMaxNestedPathDepth maximum nesting depth} and begins with
	 * a property of the target object is rejected with a
	 * {@link PropertyPathDepthExceededException} regardless of whether the field
	 * is disallowed, since the field would have to be parsed in full in order to
	 * be matched against the disallowed field patterns.
	 * <p>Used for binding to fields with {@link #bind(PropertyValues)}, and not
	 * applicable to constructor binding via {@link #construct},
	 * which uses only the values it needs.
	 * @param disallowedFields array of disallowed field patterns
	 * @see #setAllowedFields
	 * @see #isAllowed(String)
	 * @deprecated as of 7.1 as it is fragile and easy to get out of sync with the
	 * actual properties over time. Please use constructor binding, a model object
	 * designed for the expected inputs, or {@link #setAllowedFields} instead.
	 */
	@Deprecated(since = "7.1", forRemoval = true)
	public void setDisallowedFields(String @Nullable ... disallowedFields) {
		this.disallowedFields = canonicalPropertyNames(disallowedFields);
	}

	/**
	 * Return the field patterns that should <i>not</i> be allowed for binding.
	 * @return array of disallowed field patterns
	 * @deprecated as of 7.1 together with {@link #setDisallowedFields(String...)}
	 */
	@Deprecated(since = "7.1", forRemoval = true)
	public String @Nullable [] getDisallowedFields() {
		return this.disallowedFields;
	}

	/**
	 * Register fields that are required for each binding process.
	 * <p>If one of the specified fields is not contained in the list of
	 * incoming property values, a corresponding "missing field" error
	 * will be created, with error code "required" (by the default
	 * binding error processor).
	 * <p>Used for binding to fields with {@link #bind(PropertyValues)}, and not
	 * applicable to constructor binding via {@link #construct},
	 * which uses only the values it needs.
	 * @param requiredFields array of field names
	 * @see #setBindingErrorProcessor
	 * @see DefaultBindingErrorProcessor#MISSING_FIELD_ERROR_CODE
	 */
	public void setRequiredFields(String @Nullable ... requiredFields) {
		this.requiredFields = canonicalPropertyNames(requiredFields);
		if (logger.isDebugEnabled()) {
			logger.debug("DataBinder requires binding of required fields [" +
					StringUtils.arrayToCommaDelimitedString(requiredFields) + "]");
		}
	}

	/**
	 * Return the fields that are required for each binding process.
	 * @return array of field names
	 */
	public String @Nullable [] getRequiredFields() {
		return this.requiredFields;
	}

	/**
	 * Configure a resolver to determine the name of the value to bind to a
	 * constructor parameter in {@link #construct}.
	 * <p>If not configured, or if the name cannot be resolved, by default
	 * {@link org.springframework.core.DefaultParameterNameDiscoverer} is used.
	 * @param nameResolver the resolver to use
	 * @since 6.1
	 */
	public void setNameResolver(NameResolver nameResolver) {
		this.nameResolver = nameResolver;
	}

	/**
	 * Return the {@link #setNameResolver configured} name resolver for
	 * constructor parameters.
	 * @since 6.1
	 */
	public @Nullable NameResolver getNameResolver() {
		return this.nameResolver;
	}

	/**
	 * Set the strategy to use for resolving errors into message codes.
	 * Applies the given strategy to the underlying errors holder.
	 * <p>Default is a DefaultMessageCodesResolver.
	 * @see BeanPropertyBindingResult#setMessageCodesResolver
	 * @see DefaultMessageCodesResolver
	 */
	public void setMessageCodesResolver(@Nullable MessageCodesResolver messageCodesResolver) {
		Assert.state(this.messageCodesResolver == null, "DataBinder is already initialized with MessageCodesResolver");
		this.messageCodesResolver = messageCodesResolver;
		if (this.bindingResult != null && messageCodesResolver != null) {
			this.bindingResult.setMessageCodesResolver(messageCodesResolver);
		}
	}

	/**
	 * Set the strategy to use for processing binding errors, that is,
	 * required field errors and {@code PropertyAccessException}s.
	 * <p>Default is a DefaultBindingErrorProcessor.
	 * @see DefaultBindingErrorProcessor
	 */
	public void setBindingErrorProcessor(BindingErrorProcessor bindingErrorProcessor) {
		Assert.notNull(bindingErrorProcessor, "BindingErrorProcessor must not be null");
		this.bindingErrorProcessor = bindingErrorProcessor;
	}

	/**
	 * Return the strategy for processing binding errors.
	 */
	public BindingErrorProcessor getBindingErrorProcessor() {
		return this.bindingErrorProcessor;
	}

	/**
	 * Set the Validator to apply after each binding step.
	 * @see #addValidators(Validator...)
	 * @see #replaceValidators(Validator...)
	 */
	public void setValidator(@Nullable Validator validator) {
		assertValidators(validator);
		this.validators.clear();
		if (validator != null) {
			this.validators.add(validator);
		}
	}

	private void assertValidators(@Nullable Validator... validators) {
		Object target = getTarget();
		for (Validator validator : validators) {
			if (validator != null && (target != null && !validator.supports(target.getClass()))) {
				throw new IllegalStateException("Invalid target for Validator [" + validator + "]: " + target);
			}
		}
	}

	/**
	 * Configure a predicate to exclude validators.
	 * @since 6.1
	 */
	public void setExcludedValidators(Predicate<Validator> predicate) {
		this.excludedValidators = predicate;
	}

	/**
	 * Add Validators to apply after each binding step.
	 * @see #setValidator(Validator)
	 * @see #replaceValidators(Validator...)
	 */
	public void addValidators(Validator... validators) {
		assertValidators(validators);
		this.validators.addAll(Arrays.asList(validators));
	}

	/**
	 * Replace the Validators to apply after each binding step.
	 * @see #setValidator(Validator)
	 * @see #addValidators(Validator...)
	 */
	public void replaceValidators(Validator... validators) {
		assertValidators(validators);
		this.validators.clear();
		this.validators.addAll(Arrays.asList(validators));
	}

	/**
	 * Return the primary Validator to apply after each binding step, if any.
	 */
	public @Nullable Validator getValidator() {
		return (!this.validators.isEmpty() ? this.validators.get(0) : null);
	}

	/**
	 * Return the Validators to apply after data binding.
	 */
	public List<Validator> getValidators() {
		return Collections.unmodifiableList(this.validators);
	}

	/**
	 * Return the Validators to apply after data binding. This includes the
	 * configured {@link #getValidators() validators} filtered by the
	 * {@link #setExcludedValidators(Predicate) exclude predicate}.
	 * @since 6.1
	 */
	public List<Validator> getValidatorsToApply() {
		return (this.excludedValidators != null ?
				this.validators.stream().filter(validator -> !this.excludedValidators.test(validator)).toList() :
				Collections.unmodifiableList(this.validators));
	}


	//---------------------------------------------------------------------
	// Implementation of PropertyEditorRegistry/TypeConverter interface
	//---------------------------------------------------------------------

	/**
	 * Specify a {@link ConversionService} to use for converting
	 * property values, as an alternative to JavaBeans PropertyEditors.
	 */
	public void setConversionService(@Nullable ConversionService conversionService) {
		Assert.state(this.conversionService == null, "DataBinder is already initialized with ConversionService");
		this.conversionService = conversionService;
		if (this.bindingResult != null && conversionService != null) {
			this.bindingResult.initConversion(conversionService);
		}
	}

	/**
	 * Return the associated ConversionService, if any.
	 */
	public @Nullable ConversionService getConversionService() {
		return this.conversionService;
	}

	/**
	 * Add a custom formatter, applying it to all fields matching the
	 * {@link Formatter}-declared type.
	 * <p>Registers a corresponding {@link PropertyEditor} adapter underneath the covers.
	 * @param formatter the formatter to add, generically declared for a specific type
	 * @since 4.2
	 * @see #registerCustomEditor(Class, PropertyEditor)
	 */
	public void addCustomFormatter(Formatter<?> formatter) {
		FormatterPropertyEditorAdapter adapter = new FormatterPropertyEditorAdapter(formatter);
		getPropertyEditorRegistry().registerCustomEditor(adapter.getFieldType(), adapter);
	}

	/**
	 * Add a custom formatter for the field type specified in {@link Formatter} class,
	 * applying it to the specified fields only, if any, or otherwise to all fields.
	 * <p>Registers a corresponding {@link PropertyEditor} adapter underneath the covers.
	 * @param formatter the formatter to add, generically declared for a specific type
	 * @param fields the fields to apply the formatter to, or none if to be applied to all
	 * @since 4.2
	 * @see #registerCustomEditor(Class, String, PropertyEditor)
	 */
	public void addCustomFormatter(Formatter<?> formatter, String... fields) {
		FormatterPropertyEditorAdapter adapter = new FormatterPropertyEditorAdapter(formatter);
		Class<?> fieldType = adapter.getFieldType();
		if (ObjectUtils.isEmpty(fields)) {
			getPropertyEditorRegistry().registerCustomEditor(fieldType, adapter);
		}
		else {
			for (String field : fields) {
				getPropertyEditorRegistry().registerCustomEditor(fieldType, field, adapter);
			}
		}
	}

	/**
	 * Add a custom formatter, applying it to the specified field types only, if any,
	 * or otherwise to all fields matching the {@link Formatter}-declared type.
	 * <p>Registers a corresponding {@link PropertyEditor} adapter underneath the covers.
	 * @param formatter the formatter to add (does not need to generically declare a
	 * field type if field types are explicitly specified as parameters)
	 * @param fieldTypes the field types to apply the formatter to, or none if to be
	 * derived from the given {@link Formatter} implementation class
	 * @since 4.2
	 * @see #registerCustomEditor(Class, PropertyEditor)
	 */
	public void addCustomFormatter(Formatter<?> formatter, Class<?>... fieldTypes) {
		FormatterPropertyEditorAdapter adapter = new FormatterPropertyEditorAdapter(formatter);
		if (ObjectUtils.isEmpty(fieldTypes)) {
			getPropertyEditorRegistry().registerCustomEditor(adapter.getFieldType(), adapter);
		}
		else {
			for (Class<?> fieldType : fieldTypes) {
				getPropertyEditorRegistry().registerCustomEditor(fieldType, adapter);
			}
		}
	}

	@Override
	public void registerCustomEditor(Class<?> requiredType, PropertyEditor propertyEditor) {
		getPropertyEditorRegistry().registerCustomEditor(requiredType, propertyEditor);
	}

	@Override
	public void registerCustomEditor(@Nullable Class<?> requiredType, @Nullable String field, PropertyEditor propertyEditor) {
		getPropertyEditorRegistry().registerCustomEditor(requiredType, field, propertyEditor);
	}

	@Override
	public @Nullable PropertyEditor findCustomEditor(@Nullable Class<?> requiredType, @Nullable String propertyPath) {
		return getPropertyEditorRegistry().findCustomEditor(requiredType, propertyPath);
	}

	@Override
	public <T> @Nullable T convertIfNecessary(@Nullable Object value, @Nullable Class<T> requiredType) throws TypeMismatchException {
		return getTypeConverter().convertIfNecessary(value, requiredType);
	}

	@Override
	public <T> @Nullable T convertIfNecessary(@Nullable Object value, @Nullable Class<T> requiredType,
			@Nullable MethodParameter methodParam) throws TypeMismatchException {

		return getTypeConverter().convertIfNecessary(value, requiredType, methodParam);
	}

	@Override
	public <T> @Nullable T convertIfNecessary(@Nullable Object value, @Nullable Class<T> requiredType, @Nullable Field field)
			throws TypeMismatchException {

		return getTypeConverter().convertIfNecessary(value, requiredType, field);
	}

	@Override
	public <T> @Nullable T convertIfNecessary(@Nullable Object value, @Nullable Class<T> requiredType,
			@Nullable TypeDescriptor typeDescriptor) throws TypeMismatchException {

		return getTypeConverter().convertIfNecessary(value, requiredType, typeDescriptor);
	}


	/**
	 * Create the target with constructor injection of values. It is expected that
	 * {@link #setTargetType(ResolvableType)} was previously called and that
	 * {@link #getTarget()} is {@code null}.
	 * <p>Uses a public, no-arg constructor if available in the target object type,
	 * also supporting a "primary constructor" approach for data classes as follows:
	 * It understands the JavaBeans {@code @ConstructorProperties} annotation as
	 * well as runtime-retained parameter names in the bytecode, associating
	 * input values with constructor arguments by name. If no such constructor is
	 * found, the default constructor will be used (even if not public), assuming
	 * subsequent bean property bindings through setter methods.
	 * <p>After the call, use {@link #getBindingResult()} to check for failures
	 * to bind to, and/or validate constructor arguments. If there are no errors,
	 * the target is set, and {@link #doBind(MutablePropertyValues)} can be used
	 * for further initialization via setters.
	 * @param valueResolver to resolve constructor argument values with
	 * @throws BeanInstantiationException in case of constructor failure, or if
	 * a property path exceeds the configured {@linkplain #setMaxNestedConstructorDepth
	 * maximum nesting depth for constructor binding} (with a
	 * {@link PropertyPathDepthExceededException} as the cause) or
	 * {@linkplain #setAutoGrowCollectionLimit auto-grow collection limit}
	 * @since 6.1
	 */
	public void construct(ValueResolver valueResolver) {
		Assert.state(this.target == null, "Target instance already available");
		Assert.state(this.targetType != null, "Target type not set");

		this.target = createObject(this.targetType, "", valueResolver, 0);

		if (!getBindingResult().hasErrors()) {
			this.bindingResult = null;
			if (this.typeConverter != null) {
				this.typeConverter.registerCustomEditors(getPropertyAccessor());
			}
		}
	}

	private @Nullable Object createObject(ResolvableType objectType, String nestedPath,
			ValueResolver valueResolver, int depth) {

		Class<?> clazz = objectType.resolve();
		boolean isOptional = (clazz == Optional.class);
		clazz = (isOptional ? objectType.resolveGeneric(0) : clazz);
		if (clazz == null) {
			throw new IllegalStateException(
					"Insufficient type information to create instance of " + objectType);
		}

		int maxNestedConstructorDepth = getMaxNestedConstructorDepth();
		if (depth > maxNestedConstructorDepth) {
			// The nested path always ends with a separator at this point, since the
			// depth can only exceed the limit for a nested constructor argument.
			String propertyPath = nestedPath.substring(0, nestedPath.length() - 1);
			throw new BeanInstantiationException(clazz, "Nesting depth of property path '" +
					propertyPath + "' exceeds the maximum of " + maxNestedConstructorDepth,
					new PropertyPathDepthExceededException(propertyPath, maxNestedConstructorDepth));
		}

		Object result = null;
		Constructor<?> ctor = BeanUtils.getResolvableConstructor(clazz);

		if (ctor.getParameterCount() == 0) {
			// A single default constructor -> clearly a standard JavaBeans arrangement.
			result = BeanUtils.instantiateClass(ctor);
		}
		else {
			// A single data class constructor -> resolve constructor arguments from request parameters.
			@Nullable String[] paramNames = BeanUtils.getParameterNames(ctor);
			Class<?>[] paramTypes = ctor.getParameterTypes();
			@Nullable Object[] args = new Object[paramTypes.length];
			Set<String> failedParamNames = new HashSet<>(4);

			for (int i = 0; i < paramNames.length; i++) {
				MethodParameter param = MethodParameter.forFieldAwareConstructor(ctor, i, paramNames[i]);
				String lookupName = null;
				if (this.nameResolver != null) {
					lookupName = this.nameResolver.resolveName(param);
				}
				if (lookupName == null) {
					lookupName = paramNames[i];
				}
				if (nestedPath.isEmpty() && lookupName != null) {
					if (this.constructorArgumentNames == null) {
						this.constructorArgumentNames = new HashSet<>();
					}
					this.constructorArgumentNames.add(lookupName);
				}

				String paramPath = nestedPath + lookupName;
				Class<?> paramType = paramTypes[i];
				ResolvableType resolvableType = ResolvableType.forMethodParameter(param);

				Object value = valueResolver.resolveValue(paramPath, paramType);

				if (value == null) {
					if (List.class.isAssignableFrom(paramType)) {
						value = createList(ctor, paramPath, paramType, resolvableType, valueResolver, depth);
					}
					else if (Map.class.isAssignableFrom(paramType)) {
						value = createMap(ctor, paramPath, paramType, resolvableType, valueResolver, depth);
					}
					else if (paramType.isArray()) {
						value = createArray(ctor, paramPath, paramType, resolvableType, valueResolver, depth);
					}
				}

				if (value == null && shouldConstructArgument(param) && hasValuesFor(paramPath, valueResolver)) {
					args[i] = createObject(resolvableType, paramPath + ".", valueResolver, depth + 1);
				}
				else {
					try {
						if (value == null && (param.isOptional() || getBindingResult().hasErrors())) {
							args[i] = (param.getParameterType() == Optional.class ? Optional.empty() : null);
						}
						else {
							args[i] = convertIfNecessary(value, paramType, param);
						}
					}
					catch (TypeMismatchException ex) {
						args[i] = null;
						failedParamNames.add(paramPath);
						handleTypeMismatchException(ex, paramPath, paramType, value);
					}
				}
			}

			if (getBindingResult().hasErrors()) {
				for (int i = 0; i < paramNames.length; i++) {
					String paramPath = nestedPath + paramNames[i];
					if (!failedParamNames.contains(paramPath)) {
						Object value = args[i];
						getBindingResult().recordFieldValue(paramPath, paramTypes[i], value);
						validateConstructorArgument(ctor.getDeclaringClass(), nestedPath, paramNames[i], value);
					}
				}
				if (!(objectType.getSource() instanceof MethodParameter param && param.isOptional())) {
					try {
						result = BeanUtils.instantiateClass(ctor, args);
					}
					catch (BeanInstantiationException ex) {
						// swallow and proceed without target instance
					}
				}
			}
			else {
				try {
					result = BeanUtils.instantiateClass(ctor, args);
				}
				catch (BeanInstantiationException ex) {
					if (KotlinDetector.isKotlinType(clazz) && ex.getCause() instanceof NullPointerException cause) {
						ObjectError error = new ObjectError(ctor.getName(), cause.getMessage());
						getBindingResult().addError(error);
					}
					else {
						throw ex;
					}
				}
			}
		}

		return (isOptional && !nestedPath.isEmpty() ? Optional.ofNullable(result) : result);
	}

	/**
	 * Whether to instantiate the constructor argument of the given type,
	 * matching its own constructor arguments to bind values.
	 * <p>By default, simple value types, maps, collections, and arrays are
	 * excluded from nested constructor binding initialization.
	 * @since 6.1.2
	 */
	protected boolean shouldConstructArgument(MethodParameter param) {
		Class<?> type = param.nestedIfOptional().getNestedParameterType();
		return !BeanUtils.isSimpleValueType(type) && !type.getPackageName().startsWith("java.");
	}

	private boolean hasValuesFor(String paramPath, ValueResolver resolver) {
		for (String name : resolver.getNames()) {
			if (name.startsWith(paramPath + ".")) {
				return true;
			}
		}
		return false;
	}

	private @Nullable List<?> createList(Constructor<?> ctor, String paramPath, Class<?> paramType,
			ResolvableType type, ValueResolver valueResolver, int depth) {

		ResolvableType elementType = type.getNested(2);
		SortedSet<Integer> indexes = getIndexes(paramPath, valueResolver);
		if (indexes == null) {
			return null;
		}

		int lastIndex = Math.max(indexes.last(), 0);
		if (lastIndex >= this.autoGrowCollectionLimit) {
			throw new BeanInstantiationException(ctor,
					"Invalid list index in property path '" + paramPath + "[" + lastIndex + "]'",
					new IndexOutOfBoundsException("Index " + lastIndex + " out of bounds for " +
							"auto-grow collection limit of " + this.autoGrowCollectionLimit));
		}

		int size = lastIndex + 1;
		List<?> list = (List<?>) CollectionFactory.createCollection(paramType, size);
		for (int i = 0; i < size; i++) {
			list.add(null);
		}

		for (int index : indexes) {
			String indexedPath = paramPath + "[" + (index != NO_INDEX ? index : "") + "]";
			list.set(Math.max(index, 0), createIndexedValue(
					ctor, paramPath, paramType, elementType, indexedPath, valueResolver, depth));
		}

		return list;
	}

	private <V> @Nullable Map<String, V> createMap(Constructor<?> ctor, String paramPath,
			Class<?> paramType, ResolvableType type, ValueResolver valueResolver, int depth) {

		ResolvableType elementType = type.getNested(2);
		Map<String, V> map = null;
		for (String name : valueResolver.getNames()) {
			if (!name.startsWith(paramPath + "[")) {
				continue;
			}

			int startIdx = paramPath.length() + 1;
			int endIdx = name.indexOf(']', startIdx);
			if (endIdx == -1) {
				continue;
			}
			boolean quoted = (endIdx - startIdx > 2 && name.charAt(startIdx) == '\'' && name.charAt(endIdx - 1) == '\'');
			String key = (quoted ? name.substring(startIdx + 1, endIdx - 1) : name.substring(startIdx, endIdx));

			if (map == null) {
				map = CollectionFactory.createMap(paramType, 16);
			}
			else if (map.containsKey(key)) {
				continue;
			}

			String indexedPath = name.substring(0, endIdx + 1);
			map.put(key, createIndexedValue(
					ctor, paramPath, paramType, elementType, indexedPath, valueResolver, depth));
		}

		return map;
	}

	@SuppressWarnings("unchecked")
	private <V> @Nullable V @Nullable [] createArray(Constructor<?> ctor, String paramPath,
			Class<?> paramType, ResolvableType type, ValueResolver valueResolver, int depth) {

		ResolvableType elementType = type.getNested(2);
		SortedSet<Integer> indexes = getIndexes(paramPath, valueResolver);
		if (indexes == null) {
			return null;
		}

		int lastIndex = Math.max(indexes.last(), 0);
		if (lastIndex >= this.autoGrowCollectionLimit) {
			throw new BeanInstantiationException(ctor,
					"Invalid array index in property path '" + paramPath + "[" + lastIndex + "]'",
					new ArrayIndexOutOfBoundsException("Index " + lastIndex + " out of bounds for " +
							"auto-grow collection limit of " + this.autoGrowCollectionLimit));
		}

		int size = lastIndex + 1;
		@Nullable V[] array = (V[]) Array.newInstance(elementType.resolve(), size);

		for (int index : indexes) {
			String indexedPath = paramPath + "[" + (index != NO_INDEX ? index : "") + "]";
			array[Math.max(index, 0)] = createIndexedValue(
					ctor, paramPath, paramType, elementType, indexedPath, valueResolver, depth);
		}

		return array;
	}

	private static @Nullable SortedSet<Integer> getIndexes(String paramPath, ValueResolver valueResolver) {
		SortedSet<Integer> indexes = null;
		for (String name : valueResolver.getNames()) {
			if (name.startsWith(paramPath + "[")) {
				int index;
				if (paramPath.length() + 2 == name.length()) {
					if (!name.endsWith("[]")) {
						continue;
					}
					index = NO_INDEX;
				}
				else {
					int endIndex = name.indexOf(']', paramPath.length() + 2);
					if (endIndex == -1) {
						continue;
					}
					String indexValue = name.substring(paramPath.length() + 1, endIndex);
					try {
						index = Integer.parseInt(indexValue);
					}
					catch (NumberFormatException ex) {
						continue;
					}
				}
				indexes = (indexes != null ? indexes : new TreeSet<>());
				indexes.add(index);
			}
		}
		return indexes;
	}

	@SuppressWarnings("unchecked")
	private <V> @Nullable V createIndexedValue(
			Constructor<?> ctor, String paramPath, Class<?> containerType, ResolvableType elementType,
			String indexedPath, ValueResolver valueResolver, int depth) {

		Object value = null;
		Class<?> elementClass = elementType.resolve(Object.class);

		if (List.class.isAssignableFrom(elementClass)) {
			value = createList(ctor, indexedPath, elementClass, elementType, valueResolver, depth);
		}
		else if (Map.class.isAssignableFrom(elementClass)) {
			value = createMap(ctor, indexedPath, elementClass, elementType, valueResolver, depth);
		}
		else if (elementClass.isArray()) {
			value = createArray(ctor, indexedPath, elementClass, elementType, valueResolver, depth);
		}
		else {
			Object rawValue = valueResolver.resolveValue(indexedPath, elementClass);
			if (rawValue != null) {
				try {
					value = convertIfNecessary(rawValue, elementClass);
				}
				catch (TypeMismatchException ex) {
					handleTypeMismatchException(ex, paramPath, containerType, rawValue);
				}
			}
			else {
				value = createObject(elementType, indexedPath + ".", valueResolver, depth + 1);
			}
		}

		return (V) value;
	}

	private void handleTypeMismatchException(
			TypeMismatchException ex, String paramPath, Class<?> paramType, @Nullable Object value) {

		ex.initPropertyName(paramPath);
		getBindingResult().recordFieldValue(paramPath, paramType, value);
		getBindingErrorProcessor().processPropertyAccessException(ex, getBindingResult());
	}

	private void validateConstructorArgument(
			Class<?> constructorClass, String nestedPath, @Nullable String name, @Nullable Object value) {

		Object[] hints = null;
		if (this.targetType != null && this.targetType.getSource() instanceof MethodParameter parameter) {
			for (Annotation ann : parameter.getParameterAnnotations()) {
				hints = ValidationAnnotationUtils.determineValidationHints(ann);
				if (hints != null) {
					break;
				}
			}
		}
		if (hints == null) {
			return;
		}
		for (Validator validator : getValidatorsToApply()) {
			if (validator instanceof SmartValidator smartValidator) {
				boolean isNested = !nestedPath.isEmpty();
				if (isNested) {
					getBindingResult().pushNestedPath(nestedPath.substring(0, nestedPath.length() - 1));
				}
				try {
					smartValidator.validateValue(constructorClass, name, value, getBindingResult(), hints);
				}
				catch (IllegalArgumentException ex) {
					// No corresponding field on the target class...
				}
				if (isNested) {
					getBindingResult().popNestedPath();
				}
			}
		}
	}

	/**
	 * Bind the given property values to this binder's target.
	 * <p>This call can create field errors, representing basic binding
	 * errors like a required field (code "required"), or type mismatch
	 * between value and bean property (code "typeMismatch").
	 * <p>Note that the given PropertyValues should be a throwaway instance:
	 * For efficiency, it will be modified to just contain allowed fields if it
	 * implements the MutablePropertyValues interface; else, an internal mutable
	 * copy will be created for this purpose. Pass in a copy of the PropertyValues
	 * if you want your original instance to stay unmodified in any case.
	 * @param pvs property values to bind
	 * @see #doBind(org.springframework.beans.MutablePropertyValues)
	 */
	public void bind(PropertyValues pvs) {
		if (shouldNotBindPropertyValues()) {
			return;
		}
		MutablePropertyValues mpvs = (pvs instanceof MutablePropertyValues mutablePropertyValues ?
				mutablePropertyValues : new MutablePropertyValues(pvs));
		doBind(mpvs);
	}

	/**
	 * Whether to not bind parameters to properties. Returns "true" if
	 * {@link #isDeclarativeBinding()} is on, and
	 * {@link #setAllowedFields(String...) allowedFields} are not configured.
	 * @since 6.1
	 */
	protected boolean shouldNotBindPropertyValues() {
		return (isDeclarativeBinding() && ObjectUtils.isEmpty(this.allowedFields));
	}

	/**
	 * Actual implementation of the binding process, working with the
	 * passed-in MutablePropertyValues instance.
	 * @param mpvs the property values to bind,
	 * as MutablePropertyValues instance
	 * @see #checkAllowedFields
	 * @see #checkRequiredFields
	 * @see #applyPropertyValues
	 */
	protected void doBind(MutablePropertyValues mpvs) {
		checkAllowedFields(mpvs);
		checkRequiredFields(mpvs);
		applyPropertyValues(mpvs);
	}

	private static String @Nullable [] canonicalPropertyNames(String @Nullable [] fields) {
		if (fields == null) {
			return null;
		}
		String[] result = new String[fields.length];
		for (int i = 0; i < fields.length; i++) {
			result[i] = PropertyPath.canonicalNameOrOriginal(fields[i]);
		}
		return result;
	}

	/**
	 * Check the given property values against the allowed fields,
	 * removing values for fields that are not allowed.
	 * <p>Values whose names are not well-formed {@linkplain PropertyPath property
	 * paths} are treated as unknown fields: they are removed if
	 * {@link #isIgnoreUnknownFields() ignoreUnknownFields} is enabled (the
	 * default), and rejected with a {@link NotWritablePropertyException} otherwise.
	 * <p>Values whose names exceed the {@linkplain #setMaxNestedPathDepth maximum
	 * nesting depth} are rejected as described for {@link #checkNestedPathDepth},
	 * and are otherwise treated as unknown fields as well.
	 * <p>Subclasses which override this method must retain this check, for
	 * example by invoking {@link #checkNestedPathDepth} for each value, since
	 * the property accessor underlying this binder's
	 * {@link #getBindingResult() BindingResult} does not enforce a maximum
	 * nesting depth lower than its own default.
	 * @param mpvs the property values to be bound (can be modified)
	 * @throws PropertyPathDepthExceededException if a property value name exceeds
	 * the maximum nesting depth and begins with a property of the target object
	 * @throws NotWritablePropertyException if a property value name is not a
	 * valid property path and unknown fields are not ignored
	 * @see #getAllowedFields
	 * @see #isAllowed(String)
	 * @see #setIgnoreUnknownFields
	 */
	protected void checkAllowedFields(MutablePropertyValues mpvs) {
		PropertyValue[] pvs = mpvs.getPropertyValues();
		PropertyPath.Options options = PropertyPath.Options.withMaxNestedPathDepth(getMaxNestedPathDepth());
		for (PropertyValue pv : pvs) {
			PropertyPath field;
			try {
				field = PropertyPath.parse(pv.getName(), options);
			}
			catch (InvalidPropertyPathException ex) {
				if (ex instanceof PropertyPathDepthExceededException depthExceededException &&
						beginsWithPropertyOfTarget(pv.getName())) {
					throw depthExceededException;
				}
				if (!isIgnoreUnknownFields()) {
					Object target = getTarget();
					Class<?> beanClass = (target != null ? target.getClass() : Object.class);
					throw new NotWritablePropertyException(beanClass, pv.getName(),
							Objects.requireNonNull(ex.getMessage()), ex);
				}
				mpvs.removePropertyValue(pv);
				if (logger.isDebugEnabled()) {
					logger.debug("Field [" + pv.getName() + "] has been removed from PropertyValues " +
							"and will not be bound: " + ex.getMessage());
				}
				continue;
			}
			if (!isAllowed(field.canonicalName())) {
				mpvs.removePropertyValue(pv);
				getBindingResult().recordSuppressedField(field.canonicalName());
				if (logger.isDebugEnabled()) {
					logger.debug("Field [" + field + "] has been removed from PropertyValues " +
							"and will not be bound, because it has not been found in the list of allowed fields");
				}
			}
		}
	}

	/**
	 * Check the nesting depth of the given field against the configured
	 * {@linkplain #setMaxNestedPathDepth maximum nesting depth}.
	 * <p>A field which exceeds the maximum nesting depth is rejected if it begins
	 * with a property of the target object, regardless of whether
	 * {@link #isIgnoreUnknownFields() ignoreUnknownFields} is enabled, since
	 * values for such a field would otherwise silently not be bound. A field
	 * which begins with an argument for the constructor that was used to create
	 * the target object via {@link #construct} is exempt, since such a field is
	 * subject to the {@linkplain #setMaxNestedConstructorDepth maximum nesting
	 * depth for constructor binding} instead.
	 * <p>Whether the field begins with a property of the target object is
	 * determined from the name of the first property in the path only, without
	 * navigating the path.
	 * <p>Fields which do not exceed the maximum nesting depth, or which are
	 * otherwise not well-formed {@linkplain PropertyPath property paths}, are
	 * not rejected by this method. A field which exceeds the maximum nesting
	 * depth without being rejected must not be bound.
	 * <p>This method is intended for subclasses which process field names
	 * before they are passed to {@link #checkAllowedFields}, for example in
	 * order to derive a field name from a prefixed or suffixed parameter name.
	 * {@code checkAllowedFields} applies the same check to the names of the
	 * property values it is given and therefore does not invoke this method.
	 * @param field the field to check
	 * @return {@code false} if the field must not be bound because it exceeds
	 * the maximum nesting depth without being rejected; {@code true} otherwise
	 * @throws PropertyPathDepthExceededException if the field exceeds the
	 * maximum nesting depth and begins with a property of the target object
	 * @since 7.1.1
	 * @see #checkAllowedFields(MutablePropertyValues)
	 */
	protected boolean checkNestedPathDepth(String field) {
		// Fast path: the nesting depth of a field can never exceed the number of
		// nested property separators it contains, including any within keys.
		int maxNestedPathDepth = getMaxNestedPathDepth();
		int separatorCount = 0;
		for (int i = 0; i < field.length(); i++) {
			if (field.charAt(i) == PropertyAccessor.NESTED_PROPERTY_SEPARATOR_CHAR) {
				separatorCount++;
			}
		}
		if (separatorCount <= maxNestedPathDepth) {
			return true;
		}
		try {
			PropertyPath.parse(field, PropertyPath.Options.withMaxNestedPathDepth(maxNestedPathDepth));
		}
		catch (PropertyPathDepthExceededException ex) {
			if (beginsWithPropertyOfTarget(field)) {
				throw ex;
			}
			return false;
		}
		catch (InvalidPropertyPathException ex) {
			// Not a well-formed property path: handled as an unknown field elsewhere.
		}
		return true;
	}

	/**
	 * Determine if the given field, whose nesting depth exceeds the maximum,
	 * begins with a property of the target object that is not an argument for
	 * the constructor used to create the target object.
	 */
	private boolean beginsWithPropertyOfTarget(String field) {
		if (getTarget() == null) {
			return false;
		}
		// The first property name in the path is known to be well-formed at this
		// point, since the nesting depth can only be exceeded after it has been parsed.
		int end = 0;
		while (end < field.length() && field.charAt(end) != PropertyAccessor.NESTED_PROPERTY_SEPARATOR_CHAR &&
				field.charAt(end) != PropertyAccessor.PROPERTY_KEY_PREFIX_CHAR) {
			end++;
		}
		String propertyName = field.substring(0, end);
		if (propertyName.isEmpty()) {
			return false;
		}
		if (this.constructorArgumentNames != null && this.constructorArgumentNames.contains(propertyName)) {
			return false;
		}
		return getPropertyAccessor().isReadableProperty(propertyName);
	}

	/**
	 * Determine if the given field is allowed for binding.
	 * <p>Invoked for each passed-in property value.
	 * <p>Checks for {@code "xxx*"}, {@code "*xxx"}, {@code "*xxx*"}, and
	 * {@code "xxx*yyy"} matches (with an arbitrary number of pattern parts),
	 * as well as direct equality, in the configured lists of allowed field
	 * patterns and disallowed field patterns.
	 * <p>Matching against allowed field patterns is case-sensitive; whereas,
	 * matching against disallowed field patterns is case-insensitive.
	 * <p>A field matching a disallowed pattern will not be accepted even if it
	 * also happens to match a pattern in the allowed list.
	 * <p>{@code field} is matched as-is, but it must already have been validated
	 * and canonicalized via {@link PropertyPath} by the caller first.
	 * <p>Can be overridden in subclasses, but care must be taken to honor the
	 * aforementioned contract.
	 * @param field the field to check, expected to already be in canonical form
	 * @return {@code true} if the field is allowed
	 * @see #setAllowedFields
	 * @see org.springframework.util.PatternMatchUtils#simpleMatch(String[], String)
	 */
	protected boolean isAllowed(String field) {
		String[] allowed = getAllowedFields();
		String[] disallowed = getDisallowedFields();
		if (!ObjectUtils.isEmpty(allowed) && !PatternMatchUtils.simpleMatch(allowed, field)) {
			return false;
		}
		if (!ObjectUtils.isEmpty(disallowed)) {
			return !PatternMatchUtils.simpleMatchIgnoreCase(disallowed, field);
		}
		return true;
	}

	/**
	 * Check the given property values against the required fields,
	 * generating missing field errors where appropriate.
	 * @param mpvs the property values to be bound (can be modified)
	 * @see #getRequiredFields
	 * @see #getBindingErrorProcessor
	 * @see BindingErrorProcessor#processMissingFieldError
	 */
	@SuppressWarnings("NullAway") // Dataflow analysis limitation
	protected void checkRequiredFields(MutablePropertyValues mpvs) {
		String[] requiredFields = getRequiredFields();
		if (!ObjectUtils.isEmpty(requiredFields)) {
			Map<String, PropertyValue> propertyValues = new HashMap<>();
			PropertyValue[] pvs = mpvs.getPropertyValues();
			for (PropertyValue pv : pvs) {
				String canonicalName = PropertyPath.canonicalNameOrOriginal(pv.getName());
				propertyValues.put(canonicalName, pv);
			}
			for (String field : requiredFields) {
				PropertyValue pv = propertyValues.get(field);
				boolean empty = (pv == null || pv.getValue() == null);
				if (!empty) {
					if (pv.getValue() instanceof String text) {
						empty = !StringUtils.hasText(text);
					}
					else if (pv.getValue() instanceof String[] values) {
						empty = (values.length == 0 || !StringUtils.hasText(values[0]));
					}
				}
				if (empty) {
					// Use bind error processor to create FieldError.
					getBindingErrorProcessor().processMissingFieldError(field, getInternalBindingResult());
					// Remove property from property values to bind:
					// It has already caused a field error with a rejected value.
					if (pv != null) {
						mpvs.removePropertyValue(pv);
						propertyValues.remove(field);
					}
				}
			}
		}
	}

	/**
	 * Apply given property values to the target object.
	 * <p>Default implementation applies all the supplied property
	 * values as bean property values. By default, unknown fields will
	 * be ignored.
	 * @param mpvs the property values to be bound (can be modified)
	 * @see #getTarget
	 * @see #getPropertyAccessor
	 * @see #isIgnoreUnknownFields
	 * @see #getBindingErrorProcessor
	 * @see BindingErrorProcessor#processPropertyAccessException
	 */
	protected void applyPropertyValues(MutablePropertyValues mpvs) {
		try {
			// Bind request parameters onto target object.
			getPropertyAccessor().setPropertyValues(mpvs, isIgnoreUnknownFields(), isIgnoreInvalidFields());
		}
		catch (PropertyBatchUpdateException ex) {
			// Use bind error processor to create FieldErrors.
			for (PropertyAccessException pae : ex.getPropertyAccessExceptions()) {
				getBindingErrorProcessor().processPropertyAccessException(pae, getInternalBindingResult());
			}
		}
	}


	/**
	 * Invoke the specified Validators, if any.
	 * @see #setValidator(Validator)
	 * @see #getBindingResult()
	 */
	public void validate() {
		Object target = getTarget();
		Assert.state(target != null, "No target to validate");
		BindingResult bindingResult = getBindingResult();
		// Call each validator with the same binding result
		for (Validator validator : getValidatorsToApply()) {
			validator.validate(target, bindingResult);
		}
	}

	/**
	 * Invoke the specified Validators, if any, with the given validation hints.
	 * <p>Note: Validation hints may get ignored by the actual target Validator.
	 * @param validationHints one or more hint objects to be passed to a {@link SmartValidator}
	 * @since 3.1
	 * @see #setValidator(Validator)
	 * @see SmartValidator#validate(Object, Errors, Object...)
	 */
	public void validate(Object... validationHints) {
		Object target = getTarget();
		Assert.state(target != null, "No target to validate");
		BindingResult bindingResult = getBindingResult();
		// Call each validator with the same binding result
		for (Validator validator : getValidatorsToApply()) {
			if (!ObjectUtils.isEmpty(validationHints) && validator instanceof SmartValidator smartValidator) {
				smartValidator.validate(target, bindingResult, validationHints);
			}
			else if (validator != null) {
				validator.validate(target, bindingResult);
			}
		}
	}

	/**
	 * Close this DataBinder, which may result in throwing
	 * a BindException if it encountered any errors.
	 * @return the model Map, containing target object and Errors instance
	 * @throws BindException if there were any errors in the bind operation
	 * @see BindingResult#getModel()
	 */
	public Map<?, ?> close() throws BindException {
		if (getBindingResult().hasErrors()) {
			throw new BindException(getBindingResult());
		}
		return getBindingResult().getModel();
	}


	/**
	 * Strategy to determine the name of the value to bind to a method parameter.
	 * Supported on constructor parameters with {@link #construct constructor binding}
	 * which performs lookups via {@link ValueResolver#resolveValue}.
	 */
	public interface NameResolver {

		/**
		 * Return the name to use for the given method parameter, or {@code null}
		 * if unresolved. For constructor parameters, the name is determined via
		 * {@link org.springframework.core.DefaultParameterNameDiscoverer} if unresolved.
		 */
		@Nullable String resolveName(MethodParameter parameter);
	}


	/**
	 * Strategy for {@link #construct constructor binding} to look up the values
	 * to bind to a given constructor parameter.
	 */
	public interface ValueResolver {

		/**
		 * Resolve the value for the given name and target parameter type.
		 * @param name the name to use for the lookup, possibly a nested path
		 * for constructor parameters on nested objects
		 * @param type the target type, based on the constructor parameter type
		 * @return the resolved value, possibly {@code null} if none found
		 */
		@Nullable Object resolveValue(String name, Class<?> type);

		/**
		 * Return the names of all property values.
		 * <p>Useful for proactive checks whether there are property values nested
		 * further below the path for a constructor arg. If not then the
		 * constructor arg can be considered missing and not to be instantiated.
		 * @since 6.1.2
		 */
		Set<String> getNames();

	}


	/**
	 * {@link SimpleTypeConverter} that is also {@link PropertyEditorRegistrar}.
	 */
	private static class ExtendedTypeConverter
			extends SimpleTypeConverter implements PropertyEditorRegistrar {

		@Override
		public void registerCustomEditors(PropertyEditorRegistry registry) {
			copyCustomEditorsTo(registry, null);
		}
	}

}

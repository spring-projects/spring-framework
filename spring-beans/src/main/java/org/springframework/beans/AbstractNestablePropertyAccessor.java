/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.beans;

import java.beans.PropertyChangeEvent;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.lang.reflect.UndeclaredThrowableException;
import java.security.PrivilegedActionException;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.jspecify.annotations.Nullable;

import org.springframework.core.CollectionFactory;
import org.springframework.core.ResolvableType;
import org.springframework.core.convert.ConversionException;
import org.springframework.core.convert.ConverterNotFoundException;
import org.springframework.core.convert.TypeDescriptor;
import org.springframework.util.Assert;
import org.springframework.util.ObjectUtils;

/**
 * A basic {@link ConfigurablePropertyAccessor} that provides the necessary
 * infrastructure for all typical use cases.
 *
 * <p>This accessor will convert collection and array values to the corresponding
 * target collections or arrays, if necessary. Custom property editors that deal
 * with collections or arrays can either be written via PropertyEditor's
 * {@code setValue}, or against a comma-delimited String via {@code setAsText},
 * as String arrays are converted in such a format if the array itself is not
 * assignable.
 *
 * @author Juergen Hoeller
 * @author Stephane Nicoll
 * @author Rod Johnson
 * @author Rob Harrop
 * @author Sam Brannen
 * @author Brian Clozel
 * @since 4.2
 * @see #registerCustomEditor
 * @see #setPropertyValues
 * @see #setPropertyValue
 * @see #getPropertyValue
 * @see #getPropertyType
 * @see BeanWrapper
 * @see PropertyEditorRegistrySupport
 */
public abstract class AbstractNestablePropertyAccessor extends AbstractPropertyAccessor {

	/**
	 * We'll create a lot of these objects, so we don't want a new logger every time.
	 */
	private static final Log logger = LogFactory.getLog(AbstractNestablePropertyAccessor.class);

	@Nullable Object wrappedObject;

	private String nestedPath = "";

	@Nullable Object rootObject;

	/** Map with cached nested Accessors: path segment -> Accessor instance. */
	private @Nullable Map<PropertyPath.Segment, AbstractNestablePropertyAccessor> nestedPropertyAccessors;


	/**
	 * Create a new empty accessor. Wrapped instance needs to be set afterwards.
	 * Registers default editors.
	 * @see #setWrappedInstance
	 */
	protected AbstractNestablePropertyAccessor() {
		this(true);
	}

	/**
	 * Create a new empty accessor. Wrapped instance needs to be set afterwards.
	 * @param registerDefaultEditors whether to register default editors
	 * (can be suppressed if the accessor won't need any type conversion)
	 * @see #setWrappedInstance
	 */
	protected AbstractNestablePropertyAccessor(boolean registerDefaultEditors) {
		if (registerDefaultEditors) {
			registerDefaultEditors();
		}
		this.typeConverterDelegate = new TypeConverterDelegate(this);
	}

	/**
	 * Create a new accessor for the given object.
	 * @param object the object wrapped by this accessor
	 */
	protected AbstractNestablePropertyAccessor(Object object) {
		registerDefaultEditors();
		setWrappedInstance(object);
	}

	/**
	 * Create a new accessor, wrapping a new instance of the specified class.
	 * @param clazz class to instantiate and wrap
	 */
	protected AbstractNestablePropertyAccessor(Class<?> clazz) {
		registerDefaultEditors();
		setWrappedInstance(BeanUtils.instantiateClass(clazz));
	}

	/**
	 * Create a new accessor for the given object,
	 * registering a nested path that the object is in.
	 * @param object the object wrapped by this accessor
	 * @param nestedPath the nested path of the object
	 * @param rootObject the root object at the top of the path
	 */
	protected AbstractNestablePropertyAccessor(Object object, String nestedPath, Object rootObject) {
		registerDefaultEditors();
		setWrappedInstance(object, nestedPath, rootObject);
	}

	/**
	 * Create a new accessor for the given object,
	 * registering a nested path that the object is in.
	 * @param object the object wrapped by this accessor
	 * @param nestedPath the nested path of the object
	 * @param parent the containing accessor (must not be {@code null})
	 */
	protected AbstractNestablePropertyAccessor(Object object, String nestedPath, AbstractNestablePropertyAccessor parent) {
		setWrappedInstance(object, nestedPath, parent.getWrappedInstance());
		setExtractOldValueForEditor(parent.isExtractOldValueForEditor());
		setAutoGrowNestedPaths(parent.isAutoGrowNestedPaths());
		setAutoGrowCollectionLimit(parent.getAutoGrowCollectionLimit());
		setMaxNestedPathDepth(parent.getMaxNestedPathDepth());
		setConversionService(parent.getConversionService());
	}


	/**
	 * Switch the target object, replacing the cached introspection results only
	 * if the class of the new object is different to that of the replaced object.
	 * @param object the new target object
	 */
	public void setWrappedInstance(Object object) {
		setWrappedInstance(object, "", null);
	}

	/**
	 * Switch the target object, replacing the cached introspection results only
	 * if the class of the new object is different to that of the replaced object.
	 * @param object the new target object
	 * @param nestedPath the nested path of the object
	 * @param rootObject the root object at the top of the path
	 */
	public void setWrappedInstance(Object object, @Nullable String nestedPath, @Nullable Object rootObject) {
		this.wrappedObject = ObjectUtils.unwrapOptional(object);
		Assert.notNull(this.wrappedObject, "Target object must not be null");
		this.nestedPath = (nestedPath != null ? nestedPath : "");
		this.rootObject = (!this.nestedPath.isEmpty() ? rootObject : this.wrappedObject);
		this.nestedPropertyAccessors = null;
		this.typeConverterDelegate = new TypeConverterDelegate(this, this.wrappedObject);
	}

	public final Object getWrappedInstance() {
		Assert.state(this.wrappedObject != null, "No wrapped object");
		return this.wrappedObject;
	}

	public final Class<?> getWrappedClass() {
		return getWrappedInstance().getClass();
	}

	/**
	 * Return the nested path of the object wrapped by this accessor.
	 */
	public final String getNestedPath() {
		return this.nestedPath;
	}

	/**
	 * Return the root object at the top of the path of this accessor.
	 * @see #getNestedPath
	 */
	public final Object getRootInstance() {
		Assert.state(this.rootObject != null, "No root object");
		return this.rootObject;
	}

	/**
	 * Return the class of the root object at the top of the path of this accessor.
	 * @see #getNestedPath
	 */
	public final Class<?> getRootClass() {
		return getRootInstance().getClass();
	}

	@Override
	public void setPropertyValue(String propertyName, @Nullable Object value) throws BeansException {
		ResolvedProperty resolved;
		try {
			resolved = resolvePropertyPath(propertyName);
		}
		catch (InvalidPropertyPathException ex) {
			// A malformed path is a syntax error, distinct from a syntactically
			// valid path whose intermediate segment genuinely does not exist
			// (caught below and reported as "not writable" instead).
			throw invalidPropertyPath(propertyName, value, ex);
		}
		catch (NotReadablePropertyException ex) {
			throw new NotWritablePropertyException(getRootClass(), this.nestedPath + propertyName,
					"Nested property in path '" + propertyName + "' does not exist", ex);
		}
		resolved.accessor().setPropertyValue(resolved.segment(), new PropertyValue(propertyName, value));
	}

	@Override
	public void setPropertyValue(PropertyValue pv) throws BeansException {
		PropertyPath.Segment segment = (PropertyPath.Segment) pv.resolvedTokens;
		if (segment == null) {
			String propertyName = pv.getName();
			ResolvedProperty resolved;
			try {
				resolved = resolvePropertyPath(propertyName);
			}
			catch (InvalidPropertyPathException ex) {
				throw invalidPropertyPath(propertyName, pv.getValue(), ex);
			}
			catch (NotReadablePropertyException ex) {
				throw new NotWritablePropertyException(getRootClass(), this.nestedPath + propertyName,
						"Nested property in path '" + propertyName + "' does not exist", ex);
			}
			segment = resolved.segment();
			if (resolved.accessor() == this) {
				pv.getOriginalPropertyValue().resolvedTokens = segment;
			}
			resolved.accessor().setPropertyValue(segment, pv);
		}
		else {
			setPropertyValue(segment, pv);
		}
	}

	/**
	 * Create an exception for a failed attempt to set a property value due to
	 * the supplied {@link InvalidPropertyPathException}, retaining the type of
	 * a {@link PropertyPathDepthExceededException}.
	 */
	private InvalidPropertyPathException invalidPropertyPath(
			String propertyName, @Nullable Object value, InvalidPropertyPathException ex) {

		PropertyChangeEvent event = new PropertyChangeEvent(
				getRootInstance(), this.nestedPath + propertyName, null, value);
		return (ex instanceof PropertyPathDepthExceededException depthExceededException ?
				new PropertyPathDepthExceededException(event, depthExceededException) :
				new InvalidPropertyPathException(event, ex));
	}

	protected void setPropertyValue(PropertyPath.Segment segment, PropertyValue pv) throws BeansException {
		if (!segment.keys().isEmpty()) {
			processKeyedProperty(segment, pv);
		}
		else {
			processLocalProperty(segment, pv);
		}
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	private void processKeyedProperty(PropertyPath.Segment segment, PropertyValue pv) {
		Object propValue = getPropertyHoldingValue(segment);
		PropertyHandler ph = getLocalPropertyHandler(segment.name());
		if (ph == null) {
			throw new InvalidPropertyException(
					getRootClass(), this.nestedPath + segment.name(), "No property handler found");
		}
		List<String> keys = segment.keys();
		String lastKey = keys.get(keys.size() - 1);
		String canonicalName = segment.toCanonicalName();

		if (propValue.getClass().isArray()) {
			Class<?> componentType = propValue.getClass().componentType();
			int arrayIndex = Integer.parseInt(lastKey);
			Object oldValue = null;
			try {
				int length = Array.getLength(propValue);
				if (isExtractOldValueForEditor() && arrayIndex >= 0 && arrayIndex < length) {
					oldValue = Array.get(propValue, arrayIndex);
				}
				Object convertedValue = convertIfNecessary(canonicalName, oldValue, pv.getValue(),
						componentType, ph.nested(keys.size()));
				if (arrayIndex >= length && arrayIndex < getAutoGrowCollectionLimit()) {
					Object newArray = Array.newInstance(componentType, arrayIndex + 1);
					System.arraycopy(propValue, 0, newArray, 0, length);
					String propName = segment.withoutLastKey().toCanonicalName();
					setPropertyValue(propName, newArray);
					propValue = getPropertyValue(propName);
					length = Array.getLength(propValue);
				}
				if (arrayIndex < 0 || arrayIndex >= length) {
					throw createInvalidIndexException(canonicalName, true, arrayIndex, length, true);
				}
				Array.set(propValue, arrayIndex, convertedValue);
			}
			catch (IndexOutOfBoundsException ex) {
				throw createInvalidIndexException(canonicalName, true, ex);
			}
		}

		else if (propValue instanceof List list) {
			TypeDescriptor requiredType = ph.getCollectionType(keys.size());
			int index = Integer.parseInt(lastKey);
			Object oldValue = null;
			if (isExtractOldValueForEditor() && index >= 0 && index < list.size()) {
				oldValue = list.get(index);
			}
			Object convertedValue = convertIfNecessary(canonicalName, oldValue, pv.getValue(),
					requiredType.getResolvableType().resolve(), requiredType);
			int size = list.size();
			if (index >= size && index < getAutoGrowCollectionLimit()) {
				for (int i = size; i < index; i++) {
					try {
						list.add(null);
					}
					catch (NullPointerException ex) {
						throw new InvalidPropertyException(getRootClass(), this.nestedPath + canonicalName,
								"Cannot set element with index " + index + " in List of size " +
								size + ", accessed using property path '" + canonicalName +
								"': List does not support filling up gaps with null elements");
					}
				}
				list.add(convertedValue);
			}
			else {
				if (index < 0 || index >= size) {
					throw createInvalidIndexException(canonicalName, false, index, size, true);
				}
				try {
					list.set(index, convertedValue);
				}
				catch (IndexOutOfBoundsException ex) {
					throw createInvalidIndexException(canonicalName, false, ex);
				}
			}
		}

		else if (propValue instanceof Map map) {
			TypeDescriptor mapKeyType = ph.getMapKeyType(keys.size());
			TypeDescriptor mapValueType = ph.getMapValueType(keys.size());
			// IMPORTANT: Do not pass full property name in here - property editors
			// must not kick in for map keys but rather only for map values.
			Object convertedMapKey = convertIfNecessary(null, null, lastKey,
					mapKeyType.getResolvableType().resolve(), mapKeyType);
			Object oldValue = null;
			if (isExtractOldValueForEditor()) {
				oldValue = map.get(convertedMapKey);
			}
			// Pass full property name and old value in here, since we want full
			// conversion ability for map values.
			Object convertedMapValue = convertIfNecessary(canonicalName, oldValue, pv.getValue(),
					mapValueType.getResolvableType().resolve(), mapValueType);
			map.put(convertedMapKey, convertedMapValue);
		}

		else {
			throw new InvalidPropertyException(getRootClass(), this.nestedPath + canonicalName,
					"Property referenced in indexed property path '" + canonicalName +
					"' is neither an array nor a List nor a Map; returned value was [" + propValue + "]");
		}
	}

	private Object getPropertyHoldingValue(PropertyPath.Segment segment) {
		// Apply indexes and map keys: fetch value for all keys but the last one.
		PropertyPath.Segment getterSegment = segment.withoutLastKey();
		Object propValue;
		try {
			propValue = getPropertyValue(getterSegment, isAutoGrowNestedPaths());
		}
		catch (NotReadablePropertyException ex) {
			throw new NotWritablePropertyException(getRootClass(), this.nestedPath + segment.toCanonicalName(),
					"Cannot access indexed value in property referenced " +
					"in indexed property path '" + segment.toCanonicalName() + "'", ex);
		}

		if (propValue == null) {
			// null map value case
			if (isAutoGrowNestedPaths()) {
				propValue = setDefaultValue(getterSegment);
			}
			else {
				throw new NullValueInNestedPathException(getRootClass(), this.nestedPath + segment.toCanonicalName(),
						"Cannot access indexed value in property referenced " +
						"in indexed property path '" + segment.toCanonicalName() + "': returned null");
			}
		}
		return propValue;
	}

	private void processLocalProperty(PropertyPath.Segment segment, PropertyValue pv) {
		// segment.keys() is always empty here (see setPropertyValue(Segment, PropertyValue)
		// above), so the segment's canonical name is always just its raw name.
		String name = segment.name();
		PropertyHandler ph = getLocalPropertyHandler(name);
		if (ph == null || !ph.isWritable()) {
			if (pv.isOptional()) {
				if (logger.isDebugEnabled()) {
					logger.debug("Ignoring optional value for property '" + name +
							"' - property not found on bean class [" + getRootClass().getName() + "]");
				}
				return;
			}
			if (this.suppressNotWritablePropertyException) {
				// Optimization for common ignoreUnknown=true scenario since the
				// exception would be caught and swallowed higher up anyway...
				return;
			}
			throw createNotWritablePropertyException(name);
		}

		Object oldValue = null;
		try {
			Object originalValue = pv.getValue();
			Object valueToApply = originalValue;
			if (!Boolean.FALSE.equals(pv.conversionNecessary)) {
				if (pv.isConverted()) {
					valueToApply = pv.getConvertedValue();
				}
				else {
					if (isExtractOldValueForEditor() && ph.isReadable()) {
						try {
							oldValue = ph.getValue();
						}
						catch (Exception ex) {
							if (ex instanceof PrivilegedActionException pae) {
								ex = pae.getException();
							}
							if (logger.isDebugEnabled()) {
								logger.debug("Could not read previous value of property '" +
										this.nestedPath + name + "'", ex);
							}
						}
					}
					valueToApply = convertForProperty(name, oldValue, originalValue, ph.toTypeDescriptor());
				}
				pv.getOriginalPropertyValue().conversionNecessary = (valueToApply != originalValue);
			}
			ph.setValue(valueToApply);
		}
		catch (TypeMismatchException ex) {
			if (!ph.setValueFallbackIfPossible(pv.getValue())) {
				throw ex;
			}
		}
		catch (InvocationTargetException ex) {
			PropertyChangeEvent propertyChangeEvent = new PropertyChangeEvent(
					getRootInstance(), this.nestedPath + name, oldValue, pv.getValue());
			if (ex.getTargetException() instanceof ClassCastException) {
				throw new TypeMismatchException(propertyChangeEvent, ph.getPropertyType(), ex.getTargetException());
			}
			else {
				Throwable cause = ex.getTargetException();
				if (cause instanceof UndeclaredThrowableException) {
					// May happen, for example, with Groovy-generated methods
					cause = cause.getCause();
				}
				throw new MethodInvocationException(propertyChangeEvent, cause);
			}
		}
		catch (Exception ex) {
			PropertyChangeEvent pce = new PropertyChangeEvent(
					getRootInstance(), this.nestedPath + name, oldValue, pv.getValue());
			throw new MethodInvocationException(pce, ex);
		}
	}

	@Override
	public @Nullable Class<?> getPropertyType(String propertyName) throws BeansException {
		if (this.wrappedObject == null) {
			return null;
		}
		try {
			PropertyHandler ph = getPropertyHandler(propertyName);
			if (ph != null) {
				return ph.getPropertyType();
			}
			else {
				// Maybe an indexed/mapped property...
				Object value = getPropertyValue(propertyName);
				if (value != null) {
					return value.getClass();
				}
				// Check to see if there is a custom editor,
				// which might give an indication on the desired target type.
				Class<?> editorType = guessPropertyTypeFromEditors(propertyName);
				if (editorType != null) {
					return editorType;
				}
			}
		}
		catch (InvalidPropertyException | InvalidPropertyPathException ex) {
			// Consider as not determinable.
		}
		return null;
	}

	@Override
	public @Nullable TypeDescriptor getPropertyTypeDescriptor(String propertyName) throws BeansException {
		try {
			ResolvedProperty resolved = resolvePropertyPath(propertyName);
			PropertyPath.Segment segment = resolved.segment();
			PropertyHandler ph = resolved.accessor().getLocalPropertyHandler(segment.name());
			if (ph != null) {
				List<String> keys = segment.keys();
				if (!keys.isEmpty()) {
					if (ph.isReadable() || ph.isWritable()) {
						return ph.nested(keys.size());
					}
				}
				else {
					if (ph.isReadable() || ph.isWritable()) {
						return ph.toTypeDescriptor();
					}
				}
			}
		}
		catch (InvalidPropertyException | InvalidPropertyPathException ex) {
			// Consider as not determinable.
		}
		return null;
	}

	@Override
	public boolean isReadableProperty(String propertyName) {
		try {
			PropertyHandler ph = getPropertyHandler(propertyName);
			if (ph != null) {
				return ph.isReadable();
			}
			else {
				// Maybe an indexed/mapped property...
				getPropertyValue(propertyName);
				return true;
			}
		}
		catch (InvalidPropertyException | InvalidPropertyPathException ex) {
			// Cannot be evaluated, so can't be readable.
		}
		return false;
	}

	@Override
	public boolean isWritableProperty(String propertyName) {
		try {
			PropertyHandler ph = getPropertyHandler(propertyName);
			if (ph != null) {
				return ph.isWritable();
			}
			else {
				// Maybe an indexed/mapped property...
				getPropertyValue(propertyName);
				return true;
			}
		}
		catch (InvalidPropertyException | InvalidPropertyPathException ex) {
			// Cannot be evaluated, so can't be writable.
		}
		return false;
	}

	private @Nullable Object convertIfNecessary(@Nullable String propertyName, @Nullable Object oldValue,
			@Nullable Object newValue, @Nullable Class<?> requiredType, @Nullable TypeDescriptor td)
			throws TypeMismatchException {

		Assert.state(this.typeConverterDelegate != null, "No TypeConverterDelegate");
		try {
			return this.typeConverterDelegate.convertIfNecessary(propertyName, oldValue, newValue, requiredType, td);
		}
		catch (ConverterNotFoundException | IllegalStateException ex) {
			PropertyChangeEvent pce =
					new PropertyChangeEvent(getRootInstance(), this.nestedPath + propertyName, oldValue, newValue);
			throw new ConversionNotSupportedException(pce, requiredType, ex);
		}
		catch (ConversionException | IllegalArgumentException ex) {
			PropertyChangeEvent pce =
					new PropertyChangeEvent(getRootInstance(), this.nestedPath + propertyName, oldValue, newValue);
			throw new TypeMismatchException(pce, requiredType, ex);
		}
	}

	protected @Nullable Object convertForProperty(
			String propertyName, @Nullable Object oldValue, @Nullable Object newValue, TypeDescriptor td)
			throws TypeMismatchException {

		return convertIfNecessary(propertyName, oldValue, newValue, td.getType(), td);
	}

	@Override
	public @Nullable Object getPropertyValue(String propertyName) throws BeansException {
		ResolvedProperty resolved = resolvePropertyPath(propertyName);
		return resolved.accessor().getPropertyValue(resolved.segment());
	}

	protected @Nullable Object getPropertyValue(PropertyPath.Segment segment) throws BeansException {
		return getPropertyValue(segment, false);
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	private @Nullable Object getPropertyValue(PropertyPath.Segment segment, boolean autoGrowMapValues)
			throws BeansException {

		String propertyName = segment.toCanonicalName();
		String actualName = segment.name();
		PropertyHandler ph = getLocalPropertyHandler(actualName);
		if (ph == null || !ph.isReadable()) {
			throw new NotReadablePropertyException(getRootClass(), this.nestedPath + propertyName);
		}
		try {
			Object value = ph.getValue();
			List<String> keys = segment.keys();
			if (!keys.isEmpty()) {
				if (value == null) {
					if (isAutoGrowNestedPaths()) {
						value = setDefaultValue(new PropertyPath.Segment(actualName, List.of()));
					}
					else {
						throw new NullValueInNestedPathException(getRootClass(), this.nestedPath + propertyName,
								"Cannot access indexed value of property referenced in indexed " +
										"property path '" + propertyName + "': returned null");
					}
				}
				// apply indexes and map keys
				for (int i = 0; i < keys.size(); i++) {
					String key = keys.get(i);
					if (value == null) {
						throw new NullValueInNestedPathException(getRootClass(), this.nestedPath + propertyName,
								"Cannot access indexed value of property referenced in indexed " +
										"property path '" + propertyName + "': returned null");
					}
					else if (value.getClass().isArray()) {
						int index = Integer.parseInt(key);
						value = growArrayIfNecessary(value, index, segment, i);
						int length = Array.getLength(value);
						if (index < 0 || index >= length) {
							throw createInvalidIndexException(
									propertyName, true, index, length, isAutoGrowNestedPaths());
						}
						value = Array.get(value, index);
					}
					else if (value instanceof List list) {
						int index = Integer.parseInt(key);
						growCollectionIfNecessary(list, index, segment, i, ph, i + 1);
						// Reject an out-of-bounds index unless auto-growing is enabled and the index
						// is within the limit, in which case the List may create the element on demand.
						if (index < 0 || (index >= list.size() &&
								(!isAutoGrowNestedPaths() || index >= getAutoGrowCollectionLimit()))) {
							throw createInvalidIndexException(
									propertyName, false, index, list.size(), isAutoGrowNestedPaths());
						}
						try {
							value = list.get(index);
						}
						catch (IndexOutOfBoundsException ex) {
							throw createInvalidIndexException(propertyName, false, ex);
						}
					}
					else if (value instanceof Map map) {
						Class<?> mapKeyType = ph.getResolvableType().getNested(i + 1).asMap().resolveGeneric(0);
						// IMPORTANT: Do not pass full property name in here - property editors
						// must not kick in for map keys but rather only for map values.
						TypeDescriptor typeDescriptor = TypeDescriptor.valueOf(mapKeyType);
						Object convertedMapKey = convertIfNecessary(null, null, key, mapKeyType, typeDescriptor);
						value = map.get(convertedMapKey);
						if (value == null && autoGrowMapValues) {
							String indexedMapKeyName = indexedPropertyName +
									PROPERTY_KEY_PREFIX + key + PROPERTY_KEY_SUFFIX;
							TypeDescriptor mapValueType = ph.getMapValueType(i + 1);
							value = newValue(mapValueType.getType(), mapValueType, indexedMapKeyName);
							map.put(convertedMapKey, value);
						}
					}
					else if (value instanceof Iterable iterable) {
						// Apply index to Iterator in case of a Set/Collection/Iterable.
						int index = Integer.parseInt(key);
						if (value instanceof Collection<?> coll) {
							if (index < 0 || index >= coll.size()) {
								throw new InvalidPropertyException(getRootClass(), this.nestedPath + propertyName,
										"Cannot get element with index " + index + " from Collection of size " +
												coll.size() + ", accessed using property path '" + propertyName + "'");
							}
						}
						Iterator<Object> it = iterable.iterator();
						boolean found = false;
						int currIndex = 0;
						for (; it.hasNext(); currIndex++) {
							Object elem = it.next();
							if (currIndex == index) {
								value = elem;
								found = true;
								break;
							}
						}
						if (!found) {
							throw new InvalidPropertyException(getRootClass(), this.nestedPath + propertyName,
									"Cannot get element with index " + index + " from Iterable of size " +
											currIndex + ", accessed using property path '" + propertyName + "'");
						}
					}
					else {
						throw new InvalidPropertyException(getRootClass(), this.nestedPath + propertyName,
								"Property referenced in indexed property path '" + propertyName +
										"' is neither an array nor a List/Set/Collection/Iterable nor a Map; " +
										"returned value was [" + value + "]");
					}
				}
			}
			return value;
		}
		catch (InvalidPropertyException ex) {
			throw ex;
		}
		catch (IndexOutOfBoundsException ex) {
			throw new InvalidPropertyException(getRootClass(), this.nestedPath + propertyName,
					"Index out of bounds in property path '" + propertyName + "'", ex);
		}
		catch (NumberFormatException | TypeMismatchException ex) {
			throw new InvalidPropertyException(getRootClass(), this.nestedPath + propertyName,
					"Invalid index in property path '" + propertyName + "'", ex);
		}
		catch (InvocationTargetException ex) {
			throw new InvalidPropertyException(getRootClass(), this.nestedPath + propertyName,
					"Getter for property '" + actualName + "' threw exception", ex);
		}
		catch (Exception ex) {
			throw new InvalidPropertyException(getRootClass(), this.nestedPath + propertyName,
					"Illegal attempt to get property '" + actualName + "' threw exception", ex);
		}
	}


	/**
	 * Return the {@link PropertyHandler} for the specified {@code propertyName}, navigating
	 * if necessary. Return {@code null} if not found rather than throwing an exception.
	 * @param propertyName the property to obtain the descriptor for
	 * @return the property descriptor for the specified property,
	 * or {@code null} if not found
	 * @throws BeansException in case of introspection failure
	 */
	protected @Nullable PropertyHandler getPropertyHandler(String propertyName) throws BeansException {
		Assert.notNull(propertyName, "Property name must not be null");
		ResolvedProperty resolved = resolvePropertyPath(propertyName);
		return resolved.accessor().getLocalPropertyHandler(resolved.segment().toCanonicalName());
	}

	/**
	 * Return a {@link PropertyHandler} for the specified local {@code propertyName}.
	 * Only used to reach a property available in the current context.
	 * @param propertyName the name of a local property
	 * @return the handler for that property, or {@code null} if it has not been found
	 */
	protected abstract @Nullable PropertyHandler getLocalPropertyHandler(String propertyName);

	/**
	 * Create a new nested property accessor instance.
	 * Can be overridden in subclasses to create a PropertyAccessor subclass.
	 * @param object the object wrapped by this PropertyAccessor
	 * @param nestedPath the nested path of the object
	 * @return the nested PropertyAccessor instance
	 */
	protected abstract AbstractNestablePropertyAccessor newNestedPropertyAccessor(Object object, String nestedPath);

	/**
	 * Create a {@link NotWritablePropertyException} for the specified property.
	 */
	protected abstract NotWritablePropertyException createNotWritablePropertyException(String propertyName);


	/**
	 * Grow the given array if necessary, so that it contains the given index.
	 * @param array the array which the key at {@code keyIndex} applies to
	 * @param index the index which that key denotes
	 * @param segment the segment which is being navigated
	 * @param keyIndex the position of the key within the keys of the segment
	 * @return the array to use, which is a new array if it had to be grown
	 */
	private Object growArrayIfNecessary(
			Object array, int index, PropertyPath.Segment segment, int keyIndex) {

		if (!isAutoGrowNestedPaths()) {
			return array;
		}
		int length = Array.getLength(array);
		if (index >= length && index < getAutoGrowCollectionLimit()) {
			String name = indexedPropertyName(segment, keyIndex);
			Class<?> componentType = array.getClass().componentType();
			Object newArray = Array.newInstance(componentType, index + 1);
			System.arraycopy(array, 0, newArray, 0, length);
			for (int i = length; i < index + 1; i++) {
				Array.set(newArray, i, newValue(componentType, null, name));
			}
			setPropertyValue(name, newArray);
			Object defaultValue = getPropertyValue(name);
			Assert.state(defaultValue != null, "Default value must not be null");
			return defaultValue;
		}
		else {
			return array;
		}
	}

	/**
	 * Grow the given collection if necessary, so that it contains the given index.
	 * @param collection the collection which the key at {@code keyIndex} applies to
	 * @param index the index which that key denotes
	 * @param segment the segment which is being navigated
	 * @param keyIndex the position of the key within the keys of the segment
	 * @param ph the handler for the property which the segment refers to
	 * @param nestingLevel the nesting level of the collection within that property
	 */
	private void growCollectionIfNecessary(Collection<Object> collection, int index,
			PropertyPath.Segment segment, int keyIndex, PropertyHandler ph, int nestingLevel) {

		if (!isAutoGrowNestedPaths()) {
			return;
		}
		int size = collection.size();
		if (index >= size && index < getAutoGrowCollectionLimit()) {
			Class<?> elementType = ph.getResolvableType().getNested(nestingLevel).asCollection().resolveGeneric();
			if (elementType != null) {
				String name = indexedPropertyName(segment, keyIndex);
				for (int i = collection.size(); i < index + 1; i++) {
					collection.add(newValue(elementType, null, name));
				}
			}
		}
	}

	/**
	 * Build the name of the array or collection which the key at the given
	 * position applies to: the name of the segment, followed by the keys
	 * before that position.
	 * <p>Only needed if the array or collection has to be grown, and therefore
	 * not built while navigating the keys of a segment.
	 */
	private static String indexedPropertyName(PropertyPath.Segment segment, int keyIndex) {
		List<String> keys = segment.keys();
		StringBuilder name = new StringBuilder(segment.name());
		for (int i = 0; i < keyIndex; i++) {
			name.append(PROPERTY_KEY_PREFIX).append(keys.get(i)).append(PROPERTY_KEY_SUFFIX);
		}
		return name.toString();
	}

	/**
	 * Create an {@link InvalidPropertyException} for an index that is out of
	 * bounds for a {@code List} or array, with an {@link IndexOutOfBoundsException}
	 * or {@link ArrayIndexOutOfBoundsException} as the cause.
	 * @param propertyName the canonical name of the indexed property
	 * @param array whether the indexed property is an array
	 * @param index the index that is out of bounds
	 * @param size the current size of the {@code List} or length of the array
	 * @param autoGrowing whether the {@code List} or array would have been
	 * grown, if the index did not exceed the auto-grow collection limit
	 */
	private InvalidPropertyException createInvalidIndexException(
			String propertyName, boolean array, int index, int size, boolean autoGrowing) {

		int limit = getAutoGrowCollectionLimit();
		String message = "Index " + index + " out of bounds for " +
				(autoGrowing && index >= size && index >= limit ?
						"auto-grow collection limit of " + limit : "length " + size);
		IndexOutOfBoundsException cause = (array ?
				new ArrayIndexOutOfBoundsException(message) : new IndexOutOfBoundsException(message));
		return createInvalidIndexException(propertyName, array, cause);
	}

	private InvalidPropertyException createInvalidIndexException(
			String propertyName, boolean array, IndexOutOfBoundsException cause) {

		return new InvalidPropertyException(getRootClass(), this.nestedPath + propertyName,
				"Invalid " + (array ? "array" : "list") + " index in property path '" +
				propertyName + "'", cause);
	}

	/**
	 * Resolve a property path to the accessor owning its final segment and
	 * that segment itself, parsing the path exactly once.
	 * @param propertyPath the property path, which may be nested
	 * @return the accessor for the target bean, paired with the final segment
	 * @throws InvalidPropertyPathException if the given path is not a
	 * well-formed property path, or if its nesting depth exceeds
	 * {@link #getMaxNestedPathDepth()}
	 * @since 7.1
	 */
	protected ResolvedProperty resolvePropertyPath(String propertyPath) {
		PropertyPath.Options options = PropertyPath.Options.withMaxNestedPathDepth(getMaxNestedPathDepth());
		List<PropertyPath.Segment> segments = PropertyPath.parse(propertyPath, options).segments();
		AbstractNestablePropertyAccessor accessor = getPropertyAccessorForSegments(segments, 0);
		PropertyPath.Segment segment = finalSegment(propertyPath, segments);
		return new ResolvedProperty(accessor, segment);
	}

	/**
	 * The final segment of an already-parsed property path: the property to
	 * actually get or set. Handles the one case {@link PropertyPath} itself
	 * does not produce a segment for: the empty path ({@code ""}), a valid
	 * property path with zero segments, treated the same as a single segment
	 * with an empty name and no keys — a shape {@link PropertyPath.Segment}'s
	 * own constructor allows even though {@link PropertyPath#parse}'s grammar
	 * validation never produces it.
	 */
	private static PropertyPath.Segment finalSegment(String propertyPath, List<PropertyPath.Segment> segments) {
		return (segments.isEmpty() ? new PropertyPath.Segment(propertyPath, List.of()) :
				segments.get(segments.size() - 1));
	}

	/**
	 * Recursively navigate to return a property accessor for the given,
	 * already-parsed property path segments, peeling one segment off at a
	 * time until only the final segment (the property to actually get or
	 * set on the returned accessor) is left.
	 * @param segments the segments of the full property path, parsed exactly
	 * once by the caller
	 * @param fromIndex the index of the first segment not yet consumed
	 * @return a property accessor for the bean holding the final segment
	 */
	private AbstractNestablePropertyAccessor getPropertyAccessorForSegments(
			List<PropertyPath.Segment> segments, int fromIndex) {

		if (segments.isEmpty() || fromIndex >= segments.size() - 1) {
			return this;
		}
		AbstractNestablePropertyAccessor nestedPa = getNestedPropertyAccessor(segments.get(fromIndex));
		return nestedPa.getPropertyAccessorForSegments(segments, fromIndex + 1);
	}

	/**
	 * Retrieve a Property accessor for the given nested property.
	 * Create a new one if not found in the cache.
	 * <p>Note: Caching nested PropertyAccessors is necessary now,
	 * to keep registered custom editors for nested properties.
	 * @param segment the already-parsed segment to create the PropertyAccessor for
	 * @return the PropertyAccessor instance, either cached or newly created
	 */
	private AbstractNestablePropertyAccessor getNestedPropertyAccessor(PropertyPath.Segment segment) {
		Map<PropertyPath.Segment, AbstractNestablePropertyAccessor> nestedAccessors = this.nestedPropertyAccessors;
		if (nestedAccessors == null) {
			nestedAccessors = new HashMap<>();
			this.nestedPropertyAccessors = nestedAccessors;
		}
		// Get value of bean property.
		Object value = getPropertyValue(segment);
		if (value == null || (value instanceof Optional<?> optional && optional.isEmpty())) {
			if (isAutoGrowNestedPaths()) {
				value = setDefaultValue(segment);
			}
			else {
				throw new NullValueInNestedPathException(getRootClass(), this.nestedPath + segment.toCanonicalName());
			}
		}

		// Lookup cached sub-PropertyAccessor, create new one if not found.
		AbstractNestablePropertyAccessor nestedPa = nestedAccessors.get(segment);
		if (nestedPa == null || nestedPa.getWrappedInstance() != ObjectUtils.unwrapOptional(value)) {
			String canonicalName = segment.toCanonicalName();
			if (logger.isTraceEnabled()) {
				logger.trace("Creating new nested " + getClass().getSimpleName() + " for property '" + canonicalName + "'");
			}
			nestedPa = newNestedPropertyAccessor(value, this.nestedPath + canonicalName + NESTED_PROPERTY_SEPARATOR);
			// Inherit all type-specific PropertyEditors.
			copyDefaultEditorsTo(nestedPa);
			copyCustomEditorsTo(nestedPa, canonicalName);
			nestedAccessors.put(segment, nestedPa);
		}
		else {
			if (logger.isTraceEnabled()) {
				logger.trace("Using cached nested property accessor for property '" + segment.toCanonicalName() + "'");
			}
		}
		return nestedPa;
	}

	private Object setDefaultValue(PropertyPath.Segment segment) {
		PropertyValue pv = createDefaultPropertyValue(segment);
		setPropertyValue(segment, pv);
		Object defaultValue = getPropertyValue(segment);
		Assert.state(defaultValue != null, "Default value must not be null");
		return defaultValue;
	}

	private PropertyValue createDefaultPropertyValue(PropertyPath.Segment segment) {
		String canonicalName = segment.toCanonicalName();
		TypeDescriptor desc = getPropertyTypeDescriptor(canonicalName);
		if (desc == null) {
			throw new NullValueInNestedPathException(getRootClass(), this.nestedPath + canonicalName,
					"Could not determine property type for auto-growing a default value");
		}
		Object defaultValue = newValue(desc.getType(), desc, canonicalName);
		return new PropertyValue(canonicalName, defaultValue);
	}

	private Object newValue(Class<?> type, @Nullable TypeDescriptor desc, String name) {
		try {
			if (type.isArray()) {
				return createArray(type);
			}
			else if (Collection.class.isAssignableFrom(type)) {
				TypeDescriptor elementDesc = (desc != null ? desc.getElementTypeDescriptor() : null);
				return CollectionFactory.createCollection(type, (elementDesc != null ? elementDesc.getType() : null), 16);
			}
			else if (Map.class.isAssignableFrom(type)) {
				TypeDescriptor keyDesc = (desc != null ? desc.getMapKeyTypeDescriptor() : null);
				return CollectionFactory.createMap(type, (keyDesc != null ? keyDesc.getType() : null), 16);
			}
			else {
				Constructor<?> ctor = type.getDeclaredConstructor();
				if (Modifier.isPrivate(ctor.getModifiers())) {
					throw new IllegalAccessException("Auto-growing not allowed with private constructor: " + ctor);
				}
				return BeanUtils.instantiateClass(ctor);
			}
		}
		catch (Throwable ex) {
			throw new NullValueInNestedPathException(getRootClass(), this.nestedPath + name,
					"Could not instantiate property type [" + type.getName() + "] to auto-grow nested property path", ex);
		}
	}

	/**
	 * Create the array for the given array type.
	 * @param arrayType the desired type of the target array
	 * @return a new array instance
	 */
	private static Object createArray(Class<?> arrayType) {
		Assert.notNull(arrayType, "Array type must not be null");
		Class<?> componentType = arrayType.componentType();
		if (componentType.isArray()) {
			Object array = Array.newInstance(componentType, 1);
			Array.set(array, 0, createArray(componentType));
			return array;
		}
		else {
			return Array.newInstance(componentType, 0);
		}
	}

	@Override
	public String toString() {
		String className = getClass().getName();
		if (this.wrappedObject == null) {
			return className + ": no wrapped object set";
		}
		return className + ": wrapping object [" + ObjectUtils.identityToString(this.wrappedObject) + ']';
	}


	/**
	 * The result of resolving a property path: the accessor owning its final
	 * segment, and that segment itself.
	 * @since 7.1
	 * @param accessor the accessor for the target bean
	 * @param segment the final segment of the resolved path (the property to
	 * actually get or set on {@code accessor})
	 */
	protected record ResolvedProperty(AbstractNestablePropertyAccessor accessor, PropertyPath.Segment segment) {}


	/**
	 * A handler for a specific property.
	 */
	protected abstract static class PropertyHandler {

		private final @Nullable Class<?> propertyType;

		private final boolean readable;

		private final boolean writable;

		public PropertyHandler(@Nullable Class<?> propertyType, boolean readable, boolean writable) {
			this.propertyType = propertyType;
			this.readable = readable;
			this.writable = writable;
		}

		public @Nullable Class<?> getPropertyType() {
			return this.propertyType;
		}

		public boolean isReadable() {
			return this.readable;
		}

		public boolean isWritable() {
			return this.writable;
		}

		public abstract TypeDescriptor toTypeDescriptor();

		public abstract ResolvableType getResolvableType();

		public TypeDescriptor getMapKeyType(int nestingLevel) {
			return TypeDescriptor.valueOf(getResolvableType().getNested(nestingLevel).asMap().resolveGeneric(0));
		}

		public TypeDescriptor getMapValueType(int nestingLevel) {
			return TypeDescriptor.valueOf(getResolvableType().getNested(nestingLevel).asMap().resolveGeneric(1));
		}

		public TypeDescriptor getCollectionType(int nestingLevel) {
			return TypeDescriptor.valueOf(getResolvableType().getNested(nestingLevel).asCollection().resolveGeneric());
		}

		public abstract @Nullable TypeDescriptor nested(int level);

		public abstract @Nullable Object getValue() throws Exception;

		public abstract void setValue(@Nullable Object value) throws Exception;

		public boolean setValueFallbackIfPossible(@Nullable Object value) {
			return false;
		}
	}

}

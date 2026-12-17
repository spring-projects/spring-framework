/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.jdbc.core;

import java.beans.PropertyDescriptor;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.jspecify.annotations.Nullable;

import org.springframework.beans.BeanUtils;
import org.springframework.core.MethodParameter;
import org.springframework.core.convert.ConversionService;
import org.springframework.core.convert.TypeDescriptor;
import org.springframework.core.convert.support.DefaultConversionService;
import org.springframework.jdbc.support.JdbcUtils;
import org.springframework.util.Assert;
import org.springframework.util.ObjectUtils;
import org.springframework.util.ReflectionUtils;
import org.springframework.util.StringUtils;

/**
 * {@link RowMapper} implementation that converts a row into a new instance
 * of the specified mapped target class. The mapped target class must be a
 * top-level class or {@code static} nested class, and it may expose either a
 * <em>data class</em> constructor with named parameters corresponding to column
 * names or classic bean property setter methods with property names corresponding
 * to column names or fields with corresponding field names.
 *
 * <p>When combining a data class constructor with setter methods, any property
 * mapped successfully via a constructor argument will not be mapped additionally
 * via a corresponding setter method or field mapping. This means that constructor
 * arguments take precedence over property setter methods which in turn take
 * precedence over direct field mappings.
 *
 * <p>To facilitate mapping between columns and properties that don't have matching
 * names, try using underscore-separated column aliases in the SQL statement like
 * {@code "select fname as first_name from customer"}, where {@code first_name}
 * can be mapped to a {@code setFirstName(String)} method in the target class.
 *
 * <p>This is a flexible alternative to {@link DataClassRowMapper} and
 * {@link BeanPropertyRowMapper} for scenarios where no specific customization
 * and no pre-defined property mappings are needed.
 *
 * <p>In terms of its fallback property discovery algorithm, this class is similar to
 * {@link org.springframework.jdbc.core.namedparam.SimplePropertySqlParameterSource}
 * and is similarly used for {@link org.springframework.jdbc.core.simple.JdbcClient}.
 *
 * @author Juergen Hoeller
 * @since 6.1
 * @param <T> the result type
 * @see DataClassRowMapper
 * @see BeanPropertyRowMapper
 * @see org.springframework.jdbc.core.simple.JdbcClient.StatementSpec#query(Class)
 * @see org.springframework.jdbc.core.namedparam.SimplePropertySqlParameterSource
 */
public class SimplePropertyRowMapper<T> implements RowMapper<T> {

	private static final Object NO_DESCRIPTOR = new Object();

	private final Class<T> mappedClass;

	private final ConversionService conversionService;

	private final Constructor<T> mappedConstructor;

	private final @Nullable String[] constructorParameterNames;

	private final TypeDescriptor[] constructorParameterTypes;

	private final Map<String, Integer> underscoredParameterIndexes;

	private final Map<String, Integer> lowerCaseParameterIndexes;

	private final Map<String, Object> propertyDescriptors = new ConcurrentHashMap<>();


	/**
	 * Create a new {@code SimplePropertyRowMapper}.
	 * @param mappedClass the class that each row should be mapped to
	 */
	public SimplePropertyRowMapper(Class<T> mappedClass) {
		this(mappedClass, DefaultConversionService.getSharedInstance());
	}

	/**
	 * Create a new {@code SimplePropertyRowMapper}.
	 * @param mappedClass the class that each row should be mapped to
	 * @param conversionService a {@link ConversionService} for binding
	 * JDBC values to bean properties
	 */
	public SimplePropertyRowMapper(Class<T> mappedClass, ConversionService conversionService) {
		Assert.notNull(mappedClass, "Mapped Class must not be null");
		Assert.notNull(conversionService, "ConversionService must not be null");
		this.mappedClass = mappedClass;
		this.conversionService = conversionService;

		this.mappedConstructor = BeanUtils.getResolvableConstructor(mappedClass);
		int paramCount = this.mappedConstructor.getParameterCount();
		this.constructorParameterNames = (paramCount > 0 ?
				BeanUtils.getParameterNames(this.mappedConstructor) : new String[0]);
		this.constructorParameterTypes = new TypeDescriptor[paramCount];
		this.underscoredParameterIndexes = new HashMap<>(paramCount);
		this.lowerCaseParameterIndexes = new HashMap<>(paramCount);
		for (int i = 0; i < paramCount; i++) {
			String name = this.constructorParameterNames[i];
			this.underscoredParameterIndexes.putIfAbsent(
					JdbcUtils.convertPropertyNameToUnderscoreName(name), i);
			this.lowerCaseParameterIndexes.putIfAbsent(lowerCaseName(name), i);
			this.constructorParameterTypes[i] = new TypeDescriptor(new MethodParameter(this.mappedConstructor, i));
		}
	}


	@Override
	public T mapRow(ResultSet rs, int rowNumber) throws SQLException {
		@Nullable Object[] args = new Object[this.constructorParameterNames.length];
		Set<Integer> usedIndex = new HashSet<>();
		ResultSetMetaData rsmd = rs.getMetaData();
		int columnCount = rsmd.getColumnCount();
		int[] columnIndexes = (args.length > 0 ?
				findColumnIndexes(rs, rsmd, columnCount) : new int[0]);
		for (int i = 0; i < args.length; i++) {
			int index = columnIndexes[i];
			TypeDescriptor td = this.constructorParameterTypes[i];
			Object value = JdbcUtils.getResultSetValue(rs, index, td.getType());
			usedIndex.add(index);
			args[i] = this.conversionService.convert(value, td);
		}
		T mappedObject = BeanUtils.instantiateClass(this.mappedConstructor, args);

		for (int index = 1; index <= columnCount; index++) {
			if (!usedIndex.contains(index)) {
				Object desc = getDescriptor(JdbcUtils.lookupColumnName(rsmd, index));
				if (desc instanceof MethodParameter mp) {
					Method method = mp.getMethod();
					if (method != null) {
						Object value = JdbcUtils.getResultSetValue(rs, index, mp.getParameterType());
						value = this.conversionService.convert(value, new TypeDescriptor(mp));
						ReflectionUtils.makeAccessible(method);
						ReflectionUtils.invokeMethod(method, mappedObject, value);
					}
				}
				else if (desc instanceof Field field) {
					Object value = JdbcUtils.getResultSetValue(rs, index, field.getType());
					value = this.conversionService.convert(value, new TypeDescriptor(field));
					ReflectionUtils.makeAccessible(field);
					ReflectionUtils.setField(field, mappedObject, value);
				}
			}
		}

		return mappedObject;
	}

	private int[] findColumnIndexes(ResultSet rs, ResultSetMetaData rsmd, int columnCount)
			throws SQLException {
		int[] underscoredMatches = new int[this.constructorParameterNames.length];
		int[] directMatches = new int[this.constructorParameterNames.length];
		for (int index = 1; index <= columnCount; index++) {
			String column = lowerCaseName(JdbcUtils.lookupColumnName(rsmd, index));
			Integer param = this.underscoredParameterIndexes.get(column);
			if (param != null && underscoredMatches[param] == 0) {
				underscoredMatches[param] = index;
			}
			param = this.lowerCaseParameterIndexes.get(column);
			if (param != null && directMatches[param] == 0) {
				directMatches[param] = index;
			}
		}
		for (int i = 0; i < this.constructorParameterNames.length; i++) {
			if (underscoredMatches[i] == 0) {
				underscoredMatches[i] = (directMatches[i] != 0 ? directMatches[i] :
						findColumn(rs, this.constructorParameterNames[i]));
			}
		}
		return underscoredMatches;
	}

	private int findColumn(ResultSet rs, @Nullable String name) throws SQLException {
		try {
			// Try common underscored name match first
			return rs.findColumn(JdbcUtils.convertPropertyNameToUnderscoreName(name));
		}
		catch (SQLException ex) {
			// Try direct name match (typically with camelCase) instead
			return rs.findColumn(name);
		}
	}

	private String lowerCaseName(@Nullable String name) {
		return (StringUtils.hasLength(name) ? name.toLowerCase(Locale.US) : "");
	}

	private Object getDescriptor(String column) {
		return this.propertyDescriptors.computeIfAbsent(column, name -> {

			// Try direct match first
			PropertyDescriptor pd = BeanUtils.getPropertyDescriptor(this.mappedClass, name);
			if (pd != null && pd.getWriteMethod() != null) {
				return (isMappedViaConstructor(pd.getName()) ? NO_DESCRIPTOR :
						BeanUtils.getWriteMethodParameter(pd));
			}
			Field field = ReflectionUtils.findField(this.mappedClass, name);
			if (field != null) {
				return (isMappedViaConstructor(field.getName()) ? NO_DESCRIPTOR : field);
			}

			// Try de-underscored match instead
			String adaptedName = JdbcUtils.convertUnderscoreNameToPropertyName(name);
			if (!adaptedName.equals(name)) {
				pd = BeanUtils.getPropertyDescriptor(this.mappedClass, adaptedName);
				if (pd != null && pd.getWriteMethod() != null) {
					return (isMappedViaConstructor(pd.getName()) ? NO_DESCRIPTOR :
							BeanUtils.getWriteMethodParameter(pd));
				}
				field = ReflectionUtils.findField(this.mappedClass, adaptedName);
				if (field != null) {
					return (isMappedViaConstructor(field.getName()) ? NO_DESCRIPTOR : field);
				}
			}

			// Fallback: case-insensitive match
			PropertyDescriptor[] pds = BeanUtils.getPropertyDescriptors(this.mappedClass);
			for (PropertyDescriptor candidate : pds) {
				if (name.equalsIgnoreCase(candidate.getName()) && candidate.getWriteMethod() != null) {
					return (isMappedViaConstructor(candidate.getName()) ? NO_DESCRIPTOR :
							BeanUtils.getWriteMethodParameter(candidate));
				}
			}
			field = ReflectionUtils.findFieldIgnoreCase(this.mappedClass, name);
			if (field != null) {
				return (isMappedViaConstructor(field.getName()) ? NO_DESCRIPTOR : field);
			}

			return NO_DESCRIPTOR;
		});
	}

	/**
	 * Determine whether the given property has been mapped via a constructor
	 * argument already, for example when a column label occurs more than once
	 * in the result set.
	 */
	private boolean isMappedViaConstructor(String propertyName) {
		return ObjectUtils.containsElement(this.constructorParameterNames, propertyName);
	}

}

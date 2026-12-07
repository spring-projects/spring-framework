/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.validation.beanvalidation;

import java.util.Objects;

import jakarta.validation.Configuration;
import org.hibernate.validator.HibernateValidatorConfiguration;
import org.hibernate.validator.bean.BeanHolder;
import org.hibernate.validator.spi.bean.BeanProvider;

import org.springframework.context.ApplicationContext;

/**
 * Delegate class to avoid a hard-coded Hibernate Validator 9.2 dependency in
 * {@link LocalValidatorFactoryBean}. This is a package-level class rather than
 * an inner class in order to avoid a LocalValidatorFactoryBean nest members
 * entry for the HV 9.2 specific BeanProvider interface implementation.
 *
 * @author Juergen Hoeller
 * @since 7.1.1
 */
final class HibernateValidator92Delegate {

	private HibernateValidator92Delegate() {
	}

	public static boolean adaptClassLoaderAndBeanProvider(Configuration<?> configuration, ApplicationContext context) {
		if (!(configuration instanceof HibernateValidatorConfiguration hvc)) {
			return false;
		}

		// Non-reflective method call since we adapt to Hibernate Validator anyway
		hvc.externalClassLoader(context.getClassLoader());

		// Hibernate Validator 9.2 specific
		hvc.beanProvider(new BeanProvider() {
			@Override
			public <T> BeanHolder<T> forType(Class<T> typeReference) {
				return BeanHolder.of(Objects.requireNonNull(context).getBean(typeReference));
			}

			@Override
			public <T> BeanHolder<T> forTypeAndName(Class<T> typeReference, String nameReference) {
				return BeanHolder.of(Objects.requireNonNull(context).getBean(nameReference, typeReference));
			}

			@Override
			public void close() {
			}
		});

		return true;
	}

}

package io.github.jsshin8128.order.statement;

import javax.sql.DataSource;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class StatementTimingConfig {

	@Bean
	static BeanPostProcessor statementTimingDataSourcePostProcessor(ObjectProvider<EndpointStatements> endpointStatements) {
		return new BeanPostProcessor() {
			@Override
			public Object postProcessAfterInitialization(Object bean, String beanName) {
				if (bean instanceof DataSource dataSource) {
					return new StatementTimingDataSource(dataSource, endpointStatements.getObject());
				}
				return bean;
			}
		};
	}

}

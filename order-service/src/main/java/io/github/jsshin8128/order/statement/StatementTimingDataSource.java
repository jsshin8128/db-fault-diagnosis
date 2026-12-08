package io.github.jsshin8128.order.statement;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

import javax.sql.DataSource;

import org.springframework.jdbc.datasource.DelegatingDataSource;

/** Times every statement executed through its connections and reports it to {@link EndpointStatements}. */
class StatementTimingDataSource extends DelegatingDataSource {

	private final EndpointStatements endpointStatements;

	StatementTimingDataSource(DataSource target, EndpointStatements endpointStatements) {
		super(target);
		this.endpointStatements = endpointStatements;
	}

	@Override
	public Connection getConnection() throws SQLException {
		return timed(super.getConnection());
	}

	@Override
	public Connection getConnection(String username, String password) throws SQLException {
		return timed(super.getConnection(username, password));
	}

	private Connection timed(Connection connection) {
		return proxy(Connection.class, (proxy, method, args) -> {
			Object result = invoke(method, connection, args);
			if (result instanceof Statement statement) {
				String preparedSql = args != null && args.length > 0 && args[0] instanceof String sql ? sql : null;
				return timed(statement, preparedSql, method.getReturnType());
			}
			return result;
		});
	}

	private Object timed(Statement statement, String preparedSql, Class<?> type) {
		return proxy(type, (proxy, method, args) -> {
			if (!method.getName().startsWith("execute")) {
				return invoke(method, statement, args);
			}
			String sql = args != null && args.length > 0 && args[0] instanceof String given ? given : preparedSql;
			long startedAt = System.nanoTime();
			try {
				return invoke(method, statement, args);
			}
			finally {
				if (sql != null) {
					endpointStatements.record(sql, System.nanoTime() - startedAt);
				}
			}
		});
	}

	@SuppressWarnings("unchecked")
	private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler handler) {
		return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, handler);
	}

	private static Object invoke(Method method, Object target, Object[] args) throws Throwable {
		try {
			return method.invoke(target, args);
		}
		catch (InvocationTargetException e) {
			throw e.getCause();
		}
	}

}

package io.github.jsshin8128.order.statement;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Keeps, for each API endpoint, the SQL statements executed while handling its requests,
 * and serves them at /actuator/endpointstatements.
 */
@Component
@Endpoint(id = "endpointstatements")
public class EndpointStatements {

	private record Key(String method, String path, String sql) {
	}

	private static final class Timing {

		private final LongAdder count = new LongAdder();
		private final LongAdder totalNanos = new LongAdder();
		private final AtomicLong maxNanos = new AtomicLong();

	}

	private final Map<Key, Timing> timings = new ConcurrentHashMap<>();

	/** Statements executed outside a request, such as migrations, are not recorded. */
	public void record(String sql, long nanos) {
		if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
			return;
		}
		HttpServletRequest request = attributes.getRequest();
		Object path = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
		if (path == null) {
			return;
		}
		Key key = new Key(request.getMethod(), path.toString(), sql.strip().replaceAll("\\s+", " "));
		Timing timing = timings.computeIfAbsent(key, ignored -> new Timing());
		timing.count.increment();
		timing.totalNanos.add(nanos);
		timing.maxNanos.accumulateAndGet(nanos, Math::max);
	}

	@ReadOperation
	public List<Map<String, Object>> statements(String method, String path) {
		List<Map<String, Object>> statements = new ArrayList<>();
		timings.entrySet().stream()
				.filter(entry -> entry.getKey().method().equalsIgnoreCase(method) && entry.getKey().path().equals(path))
				.sorted(Comparator.comparingLong((Map.Entry<Key, Timing> entry) -> entry.getValue().totalNanos.sum()).reversed())
				.forEach(entry -> {
					long count = entry.getValue().count.sum();
					Map<String, Object> statement = new LinkedHashMap<>();
					statement.put("sql", entry.getKey().sql());
					statement.put("count", count);
					statement.put("mean_ms", toMillis(entry.getValue().totalNanos.sum() / (double) count));
					statement.put("max_ms", toMillis(entry.getValue().maxNanos.get()));
					statements.add(statement);
				});
		return statements;
	}

	private static double toMillis(double nanos) {
		return Math.round(nanos / 10_000.0) / 100.0;
	}

}

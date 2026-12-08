package io.github.jsshin8128.diagnosis.tool;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class EndpointStatementTool implements DiagnosticTool {

	private final RestClient targetRestClient;

	public EndpointStatementTool(RestClient targetRestClient) {
		this.targetRestClient = targetRestClient;
	}

	@Override
	public String name() {
		return "get_endpoint_statements";
	}

	@Override
	public String description() {
		return "Returns the SQL statements the target service executed while handling one API endpoint since the service started: "
				+ "for each statement the SQL text, how many times it ran, and its mean and max time in milliseconds as measured by the service. "
				+ "The time includes any time the statement spent waiting inside the database. "
				+ "An empty list means the endpoint has not executed any statement.";
	}

	@Override
	public InputSchema inputSchema() {
		return new InputSchema(
				Map.of(
						"method", Map.of("type", "string", "description", "HTTP method, e.g. GET"),
						"path", Map.of("type", "string", "description", "Request path without query string, e.g. /api/orders")
				),
				List.of("method", "path")
		);
	}

	@Override
	public Object execute(Map<String, Object> input) {
		return targetRestClient.get()
				.uri(uriBuilder -> uriBuilder.path("/actuator/endpointstatements")
						.queryParam("method", "{method}")
						.queryParam("path", "{path}")
						.build(String.valueOf(input.get("method")).toUpperCase(), input.get("path")))
				.retrieve()
				.body(List.class);
	}

}

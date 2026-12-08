package io.github.jsshin8128.diagnosis;

import java.util.List;
import java.util.Map;

public record Diagnosis(
		List<Cause> causes,
		String recommendedAction
) {

	public static final Map<String, Object> SCHEMA = Map.of(
			"type", "object",
			"properties", Map.of(
					"causes", Map.of(
							"type", "array",
							"description", "One entry per cause. A single NO_PROBLEM or UNDETERMINED entry when that applies.",
							"items", Cause.SCHEMA),
					"recommendedAction", Map.of("type", "string")),
			"required", List.of("causes", "recommendedAction"),
			"additionalProperties", false);

}

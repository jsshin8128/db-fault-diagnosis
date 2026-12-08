package io.github.jsshin8128.diagnosis.strategy;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

import io.github.jsshin8128.diagnosis.Diagnosis;
import io.github.jsshin8128.diagnosis.DiagnosisReport;
import io.github.jsshin8128.diagnosis.DiagnosisRequest;
import io.github.jsshin8128.diagnosis.agent.AgentLoop;
import io.github.jsshin8128.diagnosis.agent.AgentRun;
import io.github.jsshin8128.diagnosis.agent.AgentSpec;
import io.github.jsshin8128.diagnosis.agent.AgentUsage;
import io.github.jsshin8128.diagnosis.specialist.Specialist;
import io.github.jsshin8128.diagnosis.specialist.SpecialistRun;
import io.github.jsshin8128.diagnosis.specialist.SpecialistRunner;
public class FullCollaborationStrategy implements DiagnosisStrategy {

	private static final String SYSTEM_PROMPT = """
			You lead a team diagnosing why an API endpoint is slow. The endpoint belongs to a Spring Boot service backed by a MySQL database.
			Each analyst investigated one area and reported a finding. Combine the findings into one diagnosis.
			An endpoint is considered slow when its p99 latency exceeds 500 ms.
			If the findings show that the endpoint is not slow, report NO_PROBLEM.
			If the findings are not enough to determine a cause, report UNDETERMINED.
			An endpoint can have more than one cause at the same time. Report every cause the evidence supports, and only those.
			Report targetTable and targetColumn only when the cause is located in a specific table or column.""";

	private final String name;
	private final boolean parallel;
	private final List<Specialist> specialists;
	private final SpecialistRunner specialistRunner;
	private final AgentLoop agentLoop;

	public FullCollaborationStrategy(String name, boolean parallel, List<Specialist> specialists,
			SpecialistRunner specialistRunner, AgentLoop agentLoop) {
		this.name = name;
		this.parallel = parallel;
		this.specialists = specialists;
		this.specialistRunner = specialistRunner;
		this.agentLoop = agentLoop;
	}

	@Override
	public String name() {
		return name;
	}

	@Override
	public DiagnosisReport diagnose(DiagnosisRequest request) {
		long startedAt = System.nanoTime();
		List<SpecialistRun> runs = parallel ? runInParallel(request) : runInOrder(request);

		AgentRun<Diagnosis> synthesis = agentLoop.run(
				new AgentSpec<>(SYSTEM_PROMPT, List.of(), Diagnosis.SCHEMA, Diagnosis.class),
				"The endpoint " + request.method() + " " + request.path() + " is reported as slow.\n\n"
						+ "Findings:\n" + runs.stream().map(SpecialistRun::describe).collect(Collectors.joining("\n\n")));
		long durationMs = (System.nanoTime() - startedAt) / 1_000_000;

		List<AgentUsage> usages = new ArrayList<>(runs.stream().map(SpecialistRun::usage).toList());
		usages.add(AgentUsage.of("main_agent", synthesis));
		return DiagnosisReport.of(name(), synthesis.output(), durationMs, usages, List.of());
	}

	private List<SpecialistRun> runInOrder(DiagnosisRequest request) {
		List<SpecialistRun> runs = new ArrayList<>();
		for (Specialist specialist : specialists) {
			runs.add(specialistRunner.run(specialist, request, runs));
		}
		return runs;
	}

	/** Specialists start at the same time, so none of them sees another's finding. */
	private List<SpecialistRun> runInParallel(DiagnosisRequest request) {
		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			List<Future<SpecialistRun>> futures = specialists.stream()
					.map(specialist -> executor.submit(() -> specialistRunner.run(specialist, request, List.of())))
					.toList();
			List<SpecialistRun> runs = new ArrayList<>();
			for (Future<SpecialistRun> future : futures) {
				runs.add(future.get());
			}
			return runs;
		}
		catch (ExecutionException e) {
			throw e.getCause() instanceof RuntimeException cause ? cause : new IllegalStateException(e.getCause());
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}

}

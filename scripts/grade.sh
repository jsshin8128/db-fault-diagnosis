#!/usr/bin/env bash
# Grades trial records and prints one summary row per strategy and condition.
# success: every expected cause reported and nothing else. partial: some expected cause reported.
# extra_causes: trials that reported a cause outside the expected ones.
#
# usage: scripts/grade.sh <records.jsonl>...
set -euo pipefail

jq -s -r '
	# Records written before causes became a list carry one cause directly on .diagnosis.
	def causes: .diagnosis.causes // [.diagnosis | {rootCause, targetTable, targetColumn}];
	def expected:
		if .condition == "missing-index" then [{rootCause: "MISSING_INDEX", targetTable: "orders", targetColumn: "customer_id"}]
		elif .condition == "inefficient-sql-condition" then [{rootCause: "INEFFICIENT_SQL_CONDITION", targetTable: "orders", targetColumn: "ordered_at"}]
		elif .condition == "lock-wait" then [{rootCause: "LOCK_WAIT", targetTable: "orders"}]
		elif .condition == "missing-index-and-lock-wait" then
			[{rootCause: "MISSING_INDEX", targetTable: "orders", targetColumn: "customer_id"}, {rootCause: "LOCK_WAIT", targetTable: "orders"}]
		else [{rootCause: "NO_PROBLEM"}]
		end;
	def matches($want):
		.rootCause == $want.rootCause
		and (($want | has("targetTable") | not) or .targetTable == $want.targetTable)
		and (($want | has("targetColumn") | not) or .targetColumn == $want.targetColumn);
	# found: expected causes that were reported. extra: reported causes that were not expected.
	def found: if .error then 0 else causes as $got | [expected[] | select(. as $want | any($got[]; matches($want)))] | length end;
	def extra: if .error then 0 else expected as $wants | [causes[] | select(. as $cause | all($wants[]; . as $want | $cause | matches($want) | not))] | length end;
	def success: (.error | not) and found == (expected | length) and extra == 0;
	def partial: (.error | not) and (success | not) and found > 0;
	def mean(f): (map(f) | add) / length;
	group_by([(.strategy // "single-agent"), .condition])[]
	| (map(select(.error | not))) as $ok
	| [
		(.[0].strategy // "single-agent"),
		.[0].condition,
		length,
		(map(select(success)) | length),
		(map(select(partial)) | length),
		(map(select(extra > 0)) | length),
		(if ($ok | length) > 0 then ($ok | mean(.inputTokens) | round) else "-" end),
		(if ($ok | length) > 0 then ($ok | mean(.outputTokens) | round) else "-" end),
		(if ($ok | length) > 0 then ($ok | mean(.requestCount) * 100 | round / 100) else "-" end),
		(if ($ok | length) > 0 then ($ok | mean(.durationMs) | round) else "-" end)
	]
	| @tsv
' "$@" | { printf 'strategy\tcondition\ttrials\tsuccess\tpartial\textra_causes\tavg_input_tokens\tavg_output_tokens\tavg_requests\tavg_duration_ms\n'; cat; } | column -t -s $'\t'

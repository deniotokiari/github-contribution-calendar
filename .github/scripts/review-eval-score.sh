#!/usr/bin/env bash
# Scores one review-eval case (review-eval.yml): the review's structured output against the case's
# expectations in .github/evals/review/cases.json. Prints one JSON line {id, pass, why, risk, findings}
# and exits 0 either way (the workflow sums up the results).
#
#   review-eval-score.sh <cases.json> <case id> <structured output file>
#
# Expectations (all optional): min_risk / max_risk (Low < Medium < High); finding (a regex that a
# blocker or should-fix finding's path must match); severity (that finding's severity must be this);
# no_findings (true: no blocker or should-fix finding at all).
set -euo pipefail

cases=${1:?cases.json} id=${2:?case id} out=${3:?structured output}
jq -c --arg id "$id" --slurpfile out <(jq -c . "$out" 2>/dev/null || echo 'null') '
  def rank: {"Low": 1, "Medium": 2, "High": 3}[.] // 0;
  (.cases[] | select(.id == $id) | .expect) as $e
  | $out[0] as $r
  | if ($r | type) != "object" or ($r.risk | rank) == 0 then
      {id: $id, pass: false, why: "no valid review result", risk: null, findings: 0}
    else
      [$r.new_findings[]? | select(.severity == "blocker" or .severity == "should-fix")] as $f
      | [ (if $e.min_risk and (($r.risk | rank) < ($e.min_risk | rank)) then "risk \($r.risk) < \($e.min_risk)" else empty end),
          (if $e.max_risk and (($r.risk | rank) > ($e.max_risk | rank)) then "risk \($r.risk) > \($e.max_risk)" else empty end),
          (if $e.finding then
             ([$f[] | select(.path | test($e.finding))]) as $hit
             | if ($hit | length) == 0 then "no blocker/should-fix finding on /\($e.finding)/"
               elif $e.severity and ([$hit[] | select(.severity == $e.severity)] | length) == 0
                 then "finding on /\($e.finding)/ is not \($e.severity)"
               else empty end
           else empty end),
          (if $e.no_findings and ($f | length) > 0 then "\($f | length) unexpected finding(s): \([$f[].path] | join(", "))" else empty end)
        ] as $why
      | {id: $id, pass: ($why | length == 0), why: ($why | join("; ")), risk: $r.risk, findings: ($f | length)}
    end' "$cases"

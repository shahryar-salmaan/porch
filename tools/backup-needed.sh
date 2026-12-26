#!/usr/bin/env bash
# Says "true" when the nightly backup should run now, "false" when both parts were already saved in the last 14 hours.
# GitHub starts timed jobs late or not at all, so backup.yml has several tries a night and only the first one works.
# When this can't tell, it says "true": one backup too many is better than one too few.
# Needs GH_TOKEN and GITHUB_REPOSITORY (GitHub gives both).
set -uo pipefail
since=$(date -u -d '14 hours ago' +%Y-%m-%dT%H:%M:%SZ)
runs=$(gh api "repos/$GITHUB_REPOSITORY/actions/workflows/backup.yml/runs?status=success&created=%3E%3D$since&per_page=20" --jq '.workflow_runs[].id') || { echo true; exit 0; }
for id in $runs; do
  # a try that had nothing to do is "success" too: only one that really saved both parts counts
  done=$(gh api "repos/$GITHUB_REPOSITORY/actions/runs/$id/jobs" --jq '[.jobs[] | select((.name == "backup (database)" or .name == "backup (files)") and .conclusion == "success")] | length') || continue
  [ "$done" = 2 ] && { echo false; exit 0; }
done
echo true

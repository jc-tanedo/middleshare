#!/usr/bin/env python3
"""Shared GitHub Actions API, repository validation, and run-status helpers."""

import json
import re
import subprocess


ACTIVE_STATUSES = ("in_progress", "queued", "waiting", "pending", "requested")


def validate_repo(repo):
    """Validate OWNER/REPO formatting and reject dot path segments."""
    if (
        not isinstance(repo, str)
        or not re.fullmatch(r"[\w.-]+/[\w.-]+", repo)
        or any(part in (".", "..") for part in repo.split("/"))
    ):
        raise ValueError("Set repository to OWNER/REPO.")
    return repo


def api(endpoint, method="GET", collection=None, runner=None):
    """Invoke `gh api` and decode a single JSON payload or paginated NDJSON collection."""
    command = ["gh", "api", "--method", method, endpoint]
    if collection:
        command.extend(["--paginate", "--jq", f".{collection}[]"])
    run = subprocess.run if runner is None else runner
    result = run(command, capture_output=True, text=True)
    if result.returncode:
        raise RuntimeError(
            f"GitHub API request failed: {method} {endpoint}: {result.stderr.strip()}"
        )
    output = result.stdout
    if collection:
        return [json.loads(line) for line in output.splitlines() if line.strip()]
    return json.loads(output) if output.strip() else None


def items(endpoint, key, runner=None):
    """Fetch a paginated GitHub API collection via `--jq .<key>[]`."""
    return api(endpoint, collection=key, runner=runner)


def active_run_ids(repo, items_fn=None):
    """Return workflow run IDs currently in any active or queued lifecycle state."""
    validate_repo(repo)
    fetch = items if items_fn is None else items_fn
    return {
        run["id"]
        for status in ACTIVE_STATUSES
        for run in fetch(
            f"repos/{repo}/actions/runs?status={status}&per_page=100",
            "workflow_runs",
        )
    }


class RunStatusCache:
    """Memoizes GitHub Actions workflow run status lookups within one command pass."""

    def __init__(self, repo, api_fn=None):
        self.repo = validate_repo(repo)
        self._api = api if api_fn is None else api_fn
        self._statuses = {}

    def __call__(self, run_id):
        if run_id not in self._statuses:
            self._statuses[run_id] = self._api(
                f"repos/{self.repo}/actions/runs/{run_id}"
            )["status"]
        return self._statuses[run_id]

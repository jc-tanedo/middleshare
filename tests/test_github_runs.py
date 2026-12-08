"""Unit tests for the shared GitHub Actions run inspection helper."""

from pathlib import Path
import sys
from types import SimpleNamespace
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "scripts"))
import github_runs


class ValidateRepoTests(unittest.TestCase):
    def test_accepts_owner_and_repo(self):
        self.assertEqual("jc-tanedo/middleshare", github_runs.validate_repo("jc-tanedo/middleshare"))
        self.assertEqual("my.org/app-1_2", github_runs.validate_repo("my.org/app-1_2"))

    def test_rejects_malformed_or_traversal_repos(self):
        for bad in ("", None, "owner", "../repo", "owner/..", "./repo", "owner/repo/extra", "owner/repo?x=1"):
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                github_runs.validate_repo(bad)


class ApiTests(unittest.TestCase):
    def test_parses_single_json_and_paginated_ndjson(self):
        seen = []

        def fake_runner(command, capture_output=True, text=True):
            seen.append(command)
            if "--paginate" in command:
                return SimpleNamespace(returncode=0, stdout='{"id": 1}\n{"id": 2}\n', stderr="")
            return SimpleNamespace(returncode=0, stdout='{"status": "completed"}', stderr="")

        single = github_runs.api("repos/owner/repo/actions/runs/1", runner=fake_runner)
        self.assertEqual({"status": "completed"}, single)
        many = github_runs.items("repos/owner/repo/actions/artifacts", "artifacts", runner=fake_runner)
        self.assertEqual([{"id": 1}, {"id": 2}], many)
        self.assertEqual(
            seen[1],
            ["gh", "api", "--method", "GET", "repos/owner/repo/actions/artifacts", "--paginate", "--jq", ".artifacts[]"],
        )

    def test_raises_runtime_error_on_nonzero_exit(self):
        def failing_runner(command, capture_output=True, text=True):
            return SimpleNamespace(returncode=1, stdout="", stderr="rate limited")

        with self.assertRaises(RuntimeError):
            github_runs.api("repos/owner/repo/actions/runs/1", runner=failing_runner)


class ActiveRunsAndCacheTests(unittest.TestCase):
    def test_collects_active_run_ids_across_all_active_statuses(self):
        queried = []

        def fake_items(endpoint, key):
            queried.append((endpoint, key))
            if "status=in_progress" in endpoint:
                return [{"id": 10}]
            if "status=queued" in endpoint:
                return [{"id": 20}]
            return []

        self.assertEqual({10, 20}, github_runs.active_run_ids("owner/repo", items_fn=fake_items))
        self.assertEqual(5, len(queried))

    def test_run_status_cache_fetches_each_run_once(self):
        calls = []

        def fake_api(endpoint, method="GET", collection=None):
            calls.append(endpoint)
            return {"status": "completed" if endpoint.endswith("/1") else "in_progress"}

        cache = github_runs.RunStatusCache("owner/repo", api_fn=fake_api)
        self.assertEqual("completed", cache(1))
        self.assertEqual("completed", cache(1))
        self.assertEqual("in_progress", cache(2))
        self.assertEqual(
            ["repos/owner/repo/actions/runs/1", "repos/owner/repo/actions/runs/2"],
            calls,
        )


if __name__ == "__main__":
    unittest.main()

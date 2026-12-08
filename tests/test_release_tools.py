"""Regression checks for release certificate checks, APK collection, and private signing-file handling."""

import base64
from contextlib import redirect_stdout
import hashlib
import io
import json
import os
from pathlib import Path
import sys
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "scripts"))
import debug_signing
import release
from signing import write_keystore


RELEASE_CERT = (
    "Signer #1 certificate DN: CN=MiddleShare\n"
    f"Signer #1 certificate SHA-256 digest: {'AB' * 32}\n"
)


class CertificateTests(unittest.TestCase):
    def test_rejects_both_default_and_project_debug_certificates(self):
        for subject in ("CN=Android Debug, O=Android", "CN=MiddleShare Debug"):
            with self.subTest(subject=subject), self.assertRaises(ValueError):
                release.certificate_fingerprint(
                    f"Signer #1 certificate DN: {subject}\n"
                    f"Signer #1 certificate SHA-256 digest: {'a' * 64}\n"
                )

    def test_accepts_complete_release_fingerprint(self):
        self.assertEqual(
            "ab" * 32,
            release.certificate_fingerprint(RELEASE_CERT),
        )

    def test_rejects_missing_or_truncated_fingerprint(self):
        for output in ("", "Signer #1 certificate SHA-256 digest: abc123"):
            with self.subTest(output=output), self.assertRaises(ValueError):
                release.certificate_fingerprint(output)

    def test_version_tag_must_match_the_project_version(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "app").mkdir()
            (root / "app/build.gradle").write_text("versionName '1.2.3'", encoding="utf-8")
            self.assertEqual("1.2.3", release.version(root=root, env={"RELEASE_TAG": "v1.2.3"}))
            with self.assertRaises(ValueError):
                release.version(root=root, env={"RELEASE_TAG": "v1.2.2"})


class PrereleaseTests(unittest.TestCase):
    def project(self, directory, version):
        root = Path(directory)
        (root / "app").mkdir()
        (root / "app/build.gradle").write_text(f"versionName '{version}'", encoding="utf-8")
        (root / ".github").mkdir()
        (root / ".github/release-notes.md").write_text(
            (release.ROOT / ".github/release-notes.md").read_text(encoding="utf-8"),
            encoding="utf-8",
        )
        return root

    def test_preview_suffixes_must_match_the_committed_version(self):
        for suffix in ("alpha.1", "beta.2", "rc.1"):
            with self.subTest(suffix=suffix), tempfile.TemporaryDirectory() as directory:
                version = "1.2.3-" + suffix
                root = self.project(directory, version)
                self.assertEqual(
                    version, release.version(root=root, env={"RELEASE_TAG": "v" + version})
                )
                with self.assertRaises(ValueError):
                    release.version(root=root, env={"RELEASE_TAG": "v1.2.3"})

    def test_invalid_preview_suffixes_are_rejected_even_if_the_version_matches(self):
        for suffix in ("rc", "rc.0", "rc.01", "preview.1", "rc.1.extra"):
            with self.subTest(suffix=suffix), tempfile.TemporaryDirectory() as directory:
                version = "1.2.3-" + suffix
                root = self.project(directory, version)
                with self.assertRaises(ValueError):
                    release.version(root=root, env={"RELEASE_TAG": "v" + version})

    def test_publication_marks_only_preview_versions_as_prereleases(self):
        for version in ("1.2.3", "1.2.3-rc.1"):
            with self.subTest(version=version), tempfile.TemporaryDirectory() as directory:
                root = self.project(directory, version)
                assets = root / "release-assets"
                assets.mkdir()
                for number in range(5):
                    (assets / f"fixture-{number}.apk").write_bytes(b"fixture")
                (assets / "SHA256SUMS").write_text("fixture", encoding="utf-8")
                seen = []

                def fake_run(command, check=True, cwd=None):
                    seen.append((command, cwd))
                    return SimpleNamespace(returncode=0)

                release.publish(root=root, env={"RELEASE_TAG": "v" + version}, runner=fake_run)
                notes = (assets / "release-notes.md").read_text(encoding="utf-8")
                self.assertIn(f"MiddleShare {version} fixes", notes)
                self.assertIn(f"middleshare-{version}.apk", notes)
                self.assertIn(f"middleshare-video-{version}-arm64-v8a.apk", notes)
                self.assertEqual(notes.startswith("**Prerelease:** "), "-" in version)
                self.assertNotIn("${", notes)
                command, cwd = seen[0]
                self.assertEqual(cwd, root)
                self.assertEqual(
                    command[command.index("--notes-file") + 1],
                    str(assets / "release-notes.md"),
                )
                self.assertEqual(command[:4], ["gh", "release", "create", "v" + version])
                self.assertEqual("--prerelease" in command, "-" in version)
                self.assertIn("--verify-tag", command)

    def test_invalid_notes_template_blocks_publication(self):
        with tempfile.TemporaryDirectory() as directory:
            root = self.project(directory, "1.2.3")
            assets = root / "release-assets"
            assets.mkdir()
            for number in range(5):
                (assets / f"fixture-{number}.apk").write_bytes(b"fixture")
            (assets / "SHA256SUMS").write_text("fixture", encoding="utf-8")
            (root / ".github/release-notes.md").write_text("${unknown}", encoding="utf-8")
            seen = []

            def fake_run(*args, **kwargs):
                seen.append(args)

            with self.assertRaises(KeyError):
                release.publish(root=root, env={"RELEASE_TAG": "v1.2.3"}, runner=fake_run)
            self.assertEqual([], seen)

    def test_publication_requires_collected_assets(self):
        with tempfile.TemporaryDirectory() as directory:
            root = self.project(directory, "1.2.3-rc.1")
            seen = []

            def fake_run(*args, **kwargs):
                seen.append(args)

            with self.assertRaises(ValueError):
                release.publish(root=root, env={"RELEASE_TAG": "v1.2.3-rc.1"}, runner=fake_run)
            self.assertEqual([], seen)


class ReleaseCollectTests(unittest.TestCase):
    def scaffold_apks(
        self,
        directory,
        version="1.2.3",
        core_id="dev.middleshare",
        video_id="dev.middleshare.video",
        video_abis=("universal", "arm64-v8a", "armeabi-v7a", "x86_64"),
        video_element_version=None,
    ):
        root = Path(directory)
        (root / "app").mkdir()
        (root / "app/build.gradle").write_text(f"versionName '{version}'", encoding="utf-8")
        element_ver = video_element_version or version

        core_dir = root / "app/build/outputs/apk/core/release"
        core_dir.mkdir(parents=True)
        (core_dir / "app-core-universal-release.apk").write_bytes(b"core-apk-bytes")
        (core_dir / "output-metadata.json").write_text(
            json.dumps(
                {
                    "applicationId": core_id,
                    "elements": [
                        {
                            "filters": [{"filterType": "ABI", "value": "universal"}],
                            "versionName": version,
                            "outputFile": "app-core-universal-release.apk",
                        }
                    ],
                }
            ),
            encoding="utf-8",
        )

        video_dir = root / "app/build/outputs/apk/video/release"
        video_dir.mkdir(parents=True)
        elements = []
        for abi in video_abis:
            filename = f"app-video-{abi}-release.apk"
            (video_dir / filename).write_bytes(f"video-{abi}".encode())
            filters = [] if abi == "universal" else [{"filterType": "ABI", "value": abi}]
            elements.append(
                {
                    "filters": filters,
                    "versionName": element_ver,
                    "outputFile": filename,
                }
            )
        (video_dir / "output-metadata.json").write_text(
            json.dumps({"applicationId": video_id, "elements": elements}),
            encoding="utf-8",
        )
        return root

    def test_stages_five_verified_apks_and_checksums(self):
        with tempfile.TemporaryDirectory() as directory:
            root = self.scaffold_apks(directory)
            env = {"RELEASE_TAG": "v1.2.3", "ANDROID_HOME": "/sdk"}
            verified_apks = []

            def fake_runner(command, check=True, capture_output=True, text=True):
                verified_apks.append(Path(command[-1]).name)
                return SimpleNamespace(stdout=RELEASE_CERT)

            with redirect_stdout(io.StringIO()):
                release.collect(root=root, env=env, runner=fake_runner)

            assets = root / "release-assets"
            expected_names = sorted(
                [
                    "middleshare-1.2.3.apk",
                    "middleshare-video-1.2.3-universal.apk",
                    "middleshare-video-1.2.3-arm64-v8a.apk",
                    "middleshare-video-1.2.3-armeabi-v7a.apk",
                    "middleshare-video-1.2.3-x86_64.apk",
                ]
            )
            self.assertEqual(expected_names, sorted(p.name for p in assets.glob("*.apk")))
            sums = (assets / "SHA256SUMS").read_text(encoding="utf-8").splitlines()
            self.assertEqual(5, len(sums))
            for line in sums:
                digest, name = line.split("  ", 1)
                self.assertEqual(hashlib.sha256((assets / name).read_bytes()).hexdigest(), digest)
            self.assertEqual(5, len(verified_apks))

    def test_rejects_mismatched_signing_certificates_between_core_and_video(self):
        with tempfile.TemporaryDirectory() as directory:
            root = self.scaffold_apks(directory)
            env = {"RELEASE_TAG": "v1.2.3", "ANDROID_HOME": "/sdk"}

            def fake_runner(command, check=True, capture_output=True, text=True):
                cert = "AB" if "core" in command[-1] else "CD"
                return SimpleNamespace(
                    stdout=f"Signer #1 certificate DN: CN=MiddleShare\nSigner #1 certificate SHA-256 digest: {cert * 32}\n"
                )

            with self.assertRaises(ValueError):
                release.collect(root=root, env=env, runner=fake_runner)

    def test_rejects_debug_signed_release_apk(self):
        with tempfile.TemporaryDirectory() as directory:
            root = self.scaffold_apks(directory)
            env = {"RELEASE_TAG": "v1.2.3", "ANDROID_HOME": "/sdk"}

            def fake_runner(command, check=True, capture_output=True, text=True):
                return SimpleNamespace(
                    stdout=f"Signer #1 certificate DN: CN=Android Debug\nSigner #1 certificate SHA-256 digest: {'AB' * 32}\n"
                )

            with self.assertRaises(ValueError):
                release.collect(root=root, env=env, runner=fake_runner)

    def test_rejects_wrong_application_id(self):
        with tempfile.TemporaryDirectory() as directory:
            root = self.scaffold_apks(directory, core_id="dev.middleshare.impostor")
            env = {"RELEASE_TAG": "v1.2.3", "ANDROID_HOME": "/sdk"}
            with self.assertRaises(ValueError):
                release.collect(root=root, env=env, runner=lambda *a, **k: SimpleNamespace(stdout=RELEASE_CERT))

    def test_rejects_missing_video_abi(self):
        with tempfile.TemporaryDirectory() as directory:
            root = self.scaffold_apks(directory, video_abis=("universal", "arm64-v8a"))
            env = {"RELEASE_TAG": "v1.2.3", "ANDROID_HOME": "/sdk"}
            with self.assertRaises(ValueError):
                release.collect(root=root, env=env, runner=lambda *a, **k: SimpleNamespace(stdout=RELEASE_CERT))

    def test_rejects_wrong_version_in_output_metadata(self):
        with tempfile.TemporaryDirectory() as directory:
            root = self.scaffold_apks(directory, video_element_version="9.9.9")
            env = {"RELEASE_TAG": "v1.2.3", "ANDROID_HOME": "/sdk"}
            with self.assertRaises(ValueError):
                release.collect(root=root, env=env, runner=lambda *a, **k: SimpleNamespace(stdout=RELEASE_CERT))


class SigningFileTests(unittest.TestCase):
    def test_decodes_wrapped_base64_and_creates_private_file(self):
        with tempfile.TemporaryDirectory() as directory:
            target = Path(directory) / "fixture.jks"
            encoded = base64.b64encode(b"fixture-only").decode("ascii")
            write_keystore("\n" + encoded + "\n", target)
            self.assertEqual(b"fixture-only", target.read_bytes())
            self.assertEqual(0o600, target.stat().st_mode & 0o777)

    def test_invalid_base64_does_not_create_file(self):
        with tempfile.TemporaryDirectory() as directory:
            target = Path(directory) / "fixture.jks"
            with self.assertRaises(ValueError):
                write_keystore("invalid!", target)
            self.assertFalse(target.exists())

    def test_overwrite_is_explicit_and_restores_private_permissions(self):
        with tempfile.TemporaryDirectory() as directory:
            target = Path(directory) / "fixture.jks"
            target.write_bytes(b"old fixture")
            target.chmod(0o644)
            encoded = base64.b64encode(b"new fixture").decode("ascii")
            with self.assertRaises(FileExistsError):
                write_keystore(encoded, target)
            self.assertEqual(b"old fixture", target.read_bytes())
            write_keystore(encoded, target, overwrite=True)
            self.assertEqual(b"new fixture", target.read_bytes())
            self.assertEqual(0o600, target.stat().st_mode & 0o777)

    def test_debug_setup_rejects_partial_secrets_and_keeps_output_private(self):
        with tempfile.TemporaryDirectory() as directory:
            target = Path(directory) / "middleshare-debug.jks"
            environment = {
                "RUNNER_TEMP": directory,
                "GITHUB_ENV": str(Path(directory) / "environment"),
                "ANDROID_DEBUG_KEYSTORE_BASE64": base64.b64encode(b"fixture-only").decode(),
            }
            with patch.dict(os.environ, environment, clear=True):
                with self.assertRaises(ValueError):
                    debug_signing.prepare()
                self.assertFalse(target.exists())
                os.environ["ANDROID_DEBUG_KEYSTORE_PASSWORD"] = "fixture-only"
                output = io.StringIO()
                with redirect_stdout(output):
                    debug_signing.prepare()
                self.assertEqual("", output.getvalue())
                self.assertEqual(b"fixture-only", target.read_bytes())
                self.assertIn(
                    f"ANDROID_DEBUG_KEYSTORE_PATH={target}",
                    Path(environment["GITHUB_ENV"]).read_text(encoding="utf-8"),
                )


if __name__ == "__main__":
    unittest.main()

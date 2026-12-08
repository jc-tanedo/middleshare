# Contributor instructions

Keep the in-app **About & open-source licenses** page accurate whenever adding or updating third-party libraries, copied snippets, vendored code, assets, native binaries, or their transitive dependencies. Include names, verified versions (or identify the bundle when exact versions are unavailable), license terms, source links, and supplied copyright/license notices. Do not guess a license or omit a component to make the checks pass.

Runtime dependency credits are maintained with:

```sh
./gradlew :app:exportThirdPartyArtifacts
python3 scripts/update_credits.py
./gradlew :app:verifyThirdPartyCredits
```

The generator audits all ABI bundles and the vendored yt-dlp zipapp. New native libraries or Python packages require reviewed entries in `third_party/native-components.json`. Include applicable license texts in `app/src/main/assets/licenses`, preserve supplied notices, and document their source URLs. Add explicit credits for copied source snippets and assets too; dependency resolution cannot discover their provenance automatically.

`verifyThirdPartyCredits` runs before builds and checks exact artifact hashes, vendored payloads, registry inputs, and notices. Preserve this guard. Check the About page in both themes and keep the relevant tests and README instructions current.

Cloud tasks use the existing checkout; do not create a Git worktree unless requested. Source `/workspace/tools/middleshare-env.sh` and pass `-I /workspace/tools/android-test.init.gradle` for JVM tests in this managed environment.

The `core` APK must remain free of video native libraries and yt-dlp; keep those dependencies/resources in the `video` flavor. Preserve the package/version/signature checks on the add-on handoff. Validate both flavors with `testCoreDebugUnitTest testVideoDebugUnitTest lintCoreDebug lintVideoDebug`. Release tags must match `versionName`; retain the persistent signing-secret workflow documented in RELEASING.md. Never commit signing keys or passwords.

## Agent skills

### Issue tracker

Issues and specs are tracked in GitHub Issues (`jc-tanedo/middleshare`) via the `gh` CLI. See `docs/agents/issue-tracker.md`.

### Triage labels

Default triage labels (`needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`). See `docs/agents/triage-labels.md`.

### Domain docs

Single-context layout (`GLOSSARY.md` and `docs/adr/` at the repo root). See `docs/agents/domain.md`.

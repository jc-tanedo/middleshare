# MiddleShare

MiddleShare sits between Android's share sheet and a receiving app, converting incoming images locally or downloading videos through an optional add-on before handing off the resulting file.

## Language

**Transfer**:
A tracked background video download from creation through handoff or discard.
_Avoid_: Task, job

**Media Cache**:
Temporary private storage holding converted images and downloaded videos exposed read-only to receiving apps.
_Avoid_: Shared images folder, spool

**Share Entry**:
An Android share entry point with explicit trust provenance for incoming payloads and destinations.
_Avoid_: Share screen, trampoline

**Destination**:
An external Android receiver eligible to accept processed media files.
_Avoid_: Target, receiver

**Favorite**:
The user's locally saved default **Destination** used by MiddleShare's one-tap favorite **Share Entry**.
_Avoid_: Default app, pinned target

**Video Add-on**:
The separately installed, same-certificate video package that provides link extraction and media downloading.
_Avoid_: Plugin, video app

**Quality Preset**:
A video selection rule (`Best`, `Mobile`, `Standard`, `Full`, or per-link `Custom`) that can be overridden per normalized host.
_Avoid_: Profile, quality mode

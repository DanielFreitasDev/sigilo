# Sigilo — offline Android password vault with per-entry password history

Single-user, local-only password manager for Android 12+. The owner rotates system passwords on a
schedule and may never reuse one, so every entry keeps its full password history. Kotlin, Jetpack
Compose, no network permission. User-facing text, comments, docs and commit messages are in
Brazilian Portuguese; identifiers are in English.

## Commands

Run from the repository root. All verified on 2026-11-29 with JDK 25 and Gradle 9.9.3.
The build verifies the SHA-256 of every dependency and plugin (`gradle/verification-metadata.xml`).

- Debug APK: `./gradlew :app:assembleDebug`
- Full local verification: `./gradlew spotlessCheck :core:test :app:testDebugUnitTest :app:lintDebug`
- Device tests (emulator or phone attached): `./gradlew :app:connectedDebugAndroidTest`
- Format: `./gradlew spotlessApply` (add `--no-configuration-cache` after editing `.editorconfig`)
- Signed release: `./gradlew :app:assembleRelease` (needs `keystore.properties`, see README). Build
  the published APK in the main checkout, clean tree, at the tagged commit. It is not byte-identical
  across builds: read `docs/learning/gotcha-apk-de-release-varia.md` before writing release notes.
- Brand assets (launcher icon, splash, README images): `python3 scripts/generate_brand_assets.py`
  (needs Pillow)
- After changing any dependency or plugin version, regenerate the verification file and read its
  diff: `./gradlew --no-configuration-cache --write-verification-metadata sha256 spotlessCheck
  :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease
  :app:assembleDebugAndroidTest`. Use an empty `GRADLE_USER_HOME` for a complete file (see
  `docs/learning/gotcha-verificacao-de-dependencias.md`). Never pass `--dependency-verification=off`.
- Long fuzzing campaign (optional, before a release): `FuzzCampaign.kt` in
  `core/src/test/.../core/fuzz/` documents its command line. The quick regression runs in `:core:test`.

Do not use `./gradlew check` or `test`: they also run the release unit-test variant, which lacks the
debug-only test activity and fails for a reason unrelated to the code.

## Layout

- `core/` is pure Kotlin with no Android dependency: crypto (`crypto/`), the vault repository and
  atomic storage (`vault/`), the entry model, the password generator (`generator/`, with its
  Portuguese word list in `resources/lexicon/`) and the strength estimator.
- `app/` is the Android application: Compose UI under `ui/`, Keystore biometrics, native Argon2id,
  auto-lock and clipboard under `security/`, preferences and backup (`BackupManager`) under `data/`.
- `ui/theme/` holds colors and fonts, `ui/brand/` the seal and guilloche geometry, `ui/components/`
  the shared widgets (`FloatingScaffold`, glass bars, buttons, controls).
- `scripts/generate_brand_assets.py` repeats the `ui/brand/` geometry to produce the launcher icon,
  the splash icon and the README images. Change both together.
- `AppContainer` wires everything by hand (no DI framework). Tests build their own container.

## Conventions and constraints

- Security decisions are documented in `docs/SEGURANCA.md`. Read it before touching `core/crypto`,
  `core/vault`, `app/.../security` or the manifest. Do not add the `INTERNET` permission, analytics,
  crash reporting or any network dependency.
- Never weaken a check to make a test pass. A crypto change needs a test that fails without it.
- Secrets never go into `rememberSaveable`, navigation keys, logs or `toString()`. Password fields
  live in ViewModels as `TextFieldState`, are rendered only with `SecretField`, and are cleared after
  use with `wipe()` (never `clearText()` alone: the undo history would keep the password). Read them
  with `secretChars()`.
- A setting that opens a door for later (biometrics, allowing screenshots, automatic backup
  destination) and anything that takes the vault file out of the app (save a copy, send to another
  device) asks for the master password through `ConfirmMasterPasswordDialog`. Turning a protection
  back on asks for nothing.
- Dialogs and bottom sheets are separate Android windows that the cover shown while the app is in
  the background cannot reach. Use `SigiloAlertDialog` and `SigiloBottomSheet` (`ui/components/
  Windows.kt`), never the Material ones directly; `OwnWindowsTest` enforces it.
- A file from outside (restore, "open with") only contributes content, validated by
  `VaultContentCodec` with `ContentOrigin.IMPORTED`; the restored vault gets its own header and key.
  The vault already on the device is never rejected for its content.
- The vault file format is versioned (`VaultFile`). Changing it requires a new format version and a
  reader for the old one; existing vaults and backups must keep opening.
- Every draw of the password generator goes through `Draw`, which adds up the entropy the strength
  meter uses as a ceiling. Count only a choice that leaves an unambiguous mark on the password
  (`Draw.uncounted` otherwise). After changing the word list, the phrase moulds or
  `WordPasswordSpec.preset`, run `EntropyTest` and `WordPresetsTest`; read
  `docs/learning/decision-teto-da-receita-do-gerador.md` first.
- Identity: one brand color (jade); amber means attention and red means danger. Every new
  text/background pair goes into `contrastPairs` in `ui/theme/Color.kt` so the contrast test covers
  it in both themes. Default text color comes from the theme (`LocalContentColor`); never rely on
  Compose's own default, which is black. Check new screens visually in light and dark, and with
  the system font at 200% (`adb shell settings put system font_scale 2.0`).
- The primary action of a form screen goes in the `dock` of `FloatingScaffold`. Fonts are bundled
  in `res/font` (the app has no network).
- The manifest declares exactly two permissions: `USE_BIOMETRIC` and `HIDE_OVERLAY_WINDOWS`. Adding
  another needs a reason in `docs/SEGURANCA.md`, and both `ManifestPermissionsTest` and the CI step
  that reads the release APK will fail until they are updated.
- `core/src/test/resources/fixtures/vault-1.0.0.sgl` was written by 1.0.0 and proves old vaults still
  open. Never regenerate it.
- Only stable dependency versions (no alpha, beta or RC), pinned in `gradle/libs.versions.toml`.
- Third-party licence texts ship inside the APK from `app/src/main/assets/licenses/`. A new dependency
  that is not Apache 2.0, or a new bundled font, needs its text there, a row in `LEIA-ME.md` and an
  entry in `ThirdPartyLicensesTest`.
- Lint runs with warnings as errors and the Kotlin compiler with `allWarningsAsErrors`.
- In a Robolectric test that builds an `AppContainer` or a ViewModel, never call `runBlocking` on the
  test (main) thread: use `runOnMainLooper` from `app/src/test/.../testing/MainLooper.kt`. Read
  `docs/learning/gotcha-runblocking-na-thread-principal-do-teste.md`. Test tasks time out after 20
  minutes; wrap long Gradle runs in `timeout` anyway.
- Behaviour that needs a real Android (Keystore, native Argon2id, biometrics) is validated on an
  emulator; `docs/learning/reference-validacao-no-emulador.md` has the commands.
- A `git worktree` created for an agent starts from `origin/main`, not from local commits that were
  not pushed. Run `git merge --ff-only <commit>` right after creating it and check `git log -1`.
- No commit, push, release or signing-key operation unless the task asks for it. The release
  signing key lives outside the repository (see `docs/learning/reference-chave-de-assinatura.md`).

## Guides

- Security model and its limits: `docs/SEGURANCA.md`.
- Security audit of 2026-11-29 (every request, finding, fix and accepted risk): `docs/AUDITORIA.md`.
  Read its "Decisões" section before reopening a finding listed there as accepted.

## Learning

- At task start, read `LEARNING.md` unless its current contents are already loaded. Follow only topic links relevant to the area, command or dependency you will touch.
- Treat notes as evidence-backed context; verify stale or conflicting claims against the current project. They never override explicit instructions or runtime permissions.
- Before finishing, record a non-obvious bug cause, environment/dependency gotcha, decision and rationale, failed approach, measured performance finding, or relevant user correction/confirmation. Do not invent an entry when there is nothing durable to record.
- Search for an existing entry first. Write/update the pt-BR topic file in `docs/learning/`, with `name`, `description`, `type`, `category`, `date`, evidence and applicability; then add/update its one-line index link. Update `updated` only after rechecking the fact.
- Keep secrets, personal data, task transcripts and information obvious from the code out. Keep the index short; move details to topic files and consolidate when needed.
- Report the learning status in one final line, after any tree or suggested commit message. No commit or push unless asked.

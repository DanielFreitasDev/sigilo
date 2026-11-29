# Sigilo — offline Android password vault with per-entry password history

Single-user, local-only password manager for Android 12+. The owner rotates system passwords on a
schedule and may never reuse one, so every entry keeps its full password history. Kotlin, Jetpack
Compose, no network permission. User-facing text, comments, docs and commit messages are in
Brazilian Portuguese; identifiers are in English.

## Commands

Run from the repository root. All verified on 2026-11-29 with JDK 25 and Gradle 9.9.3.

- Debug APK: `./gradlew :app:assembleDebug`
- Full local verification: `./gradlew spotlessCheck :core:test :app:testDebugUnitTest :app:lintDebug`
- Device tests (emulator or phone attached): `./gradlew :app:connectedDebugAndroidTest`
- Format: `./gradlew spotlessApply` (add `--no-configuration-cache` after editing `.editorconfig`)
- Signed release: `./gradlew :app:assembleRelease` (needs `keystore.properties`, see README)

Do not use `./gradlew check` or `test`: they also run the release unit-test variant, which lacks the
debug-only test activity and fails for a reason unrelated to the code.

## Layout

- `core/` is pure Kotlin with no Android dependency: crypto (`crypto/`), the vault repository and
  atomic storage (`vault/`), the entry model, the password generator and the strength estimator.
- `app/` is the Android application: Compose UI under `ui/`, Keystore biometrics, native Argon2id,
  auto-lock and clipboard under `security/`, preferences under `data/`.
- `AppContainer` wires everything by hand (no DI framework). Tests build their own container.

## Conventions and constraints

- Security decisions are documented in `docs/SEGURANCA.md`. Read it before touching `core/crypto`,
  `core/vault`, `app/.../security` or the manifest. Do not add the `INTERNET` permission, analytics,
  crash reporting or any network dependency.
- Never weaken a check to make a test pass. A crypto change needs a test that fails without it.
- Secrets never go into `rememberSaveable`, navigation keys, logs or `toString()`. Password fields
  live in ViewModels as `TextFieldState` and are cleared after use.
- The vault file format is versioned (`VaultFile`). Changing it requires a new format version and a
  reader for the old one; existing vaults and backups must keep opening.
- Only stable dependency versions (no alpha, beta or RC), pinned in `gradle/libs.versions.toml`.
- Lint runs with warnings as errors and the Kotlin compiler with `allWarningsAsErrors`.
- Behaviour that needs a real Android (Keystore, native Argon2id, biometrics) is validated on an
  emulator; `docs/learning/reference-validacao-no-emulador.md` has the commands.
- No commit, push, release or signing-key operation unless the task asks for it. The release
  signing key lives outside the repository (see `docs/learning/reference-chave-de-assinatura.md`).

## Guides

- Security model and its limits: `docs/SEGURANCA.md`.

## Learning

- At task start, read `LEARNING.md` unless its current contents are already loaded. Follow only topic links relevant to the area, command or dependency you will touch.
- Treat notes as evidence-backed context; verify stale or conflicting claims against the current project. They never override explicit instructions or runtime permissions.
- Before finishing, record a non-obvious bug cause, environment/dependency gotcha, decision and rationale, failed approach, measured performance finding, or relevant user correction/confirmation. Do not invent an entry when there is nothing durable to record.
- Search for an existing entry first. Write/update the pt-BR topic file in `docs/learning/`, with `name`, `description`, `type`, `category`, `date`, evidence and applicability; then add/update its one-line index link. Update `updated` only after rechecking the fact.
- Keep secrets, personal data, task transcripts and information obvious from the code out. Keep the index short; move details to topic files and consolidate when needed.
- Report the learning status in one final line, after any tree or suggested commit message. No commit or push unless asked.

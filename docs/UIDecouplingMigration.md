# UI decoupling migration

Status: completed (2026-12-19) within the existing Gradle modules and single JavaFX process.
The first extraction was committed as `e9a5c5c1f`; subsequent work finished the remaining
shared models, services, UI calls, enforcement, and headless verification.

## Inventory baseline

The initial scan on 2026-12-16 covered 942 production Java files across HMCL, HMCLCore,
HMCLBoot, the two Minecraft bootstrap libraries, and buildSrc (build infrastructure, not
launcher runtime). The final audit covers 974 launcher production Java files:
519 in HMCL, 447 in HMCLCore, 6 in HMCLBoot, and 1 in each bootstrap library.

| Area | Application/business responsibilities | Presentation responsibilities | Status / verification |
| --- | --- | --- | --- |
| Shared state | Values, changes, collection snapshots, subscriptions, derived values | JavaFX property/list bridges, binding lifetimes, UI dispatch | Neutral `util.state`; bindings moved to `ui.binding`; state/queue tests |
| Settings | Stores, inheritance, raw JSON preservation, migration, encryption, save/backup policy | Controls, input validation display, theme/font conversion | `SettingsApplication`; persistence/compatibility tests and `JsonSettingFileTest` |
| Accounts | Authentication, metadata, offline login, service metadata, texture lookup | Account selection, login dialogs, skin previews, drag/drop | `AccountApplication`/`AccountInteraction`; `JavaFXAccountInteraction`; storage/metadata/authlib tests |
| Images and skins | Encoded sources, pixel data, skin conversion and skin-server responses | Decoding/drawing for display, canvas previews, animation | `RasterImage`/`ImageFormats`/`ImageLoader<I>`; adapters in `ui.image`; `RasterImagesTest`, `NormalizedSkinTest` |
| Instances and repositories | Snapshots, selection, layouts, refresh, repair, delete/rename/duplicate, launch settings | Navigation, list selection, icon rendering, file dialogs | `InstanceApplication`, `ManagedGameRepository*`, `GameDirectoryManager`; state and directory tests |
| Download and install | Version lookup, loader install/update/remove, providers, dependency tasks | Wizards, progress dialogs, error presentation | `DownloadApplication`; task/optional composition preserved |
| Modpacks | Parse/install/update/export, optional files, post-install configuration | Wizard forms, archive choices, confirmations | `ModpackApplication`; bundled install/update/export/manifest semantics retained |
| Mods and content | Mods, resource/shader packs, worlds, datapacks, schematics, screenshots, updates, filesystem changes | List/filter controls, editors, selection, drag/drop | `ContentApplication`, `AddonApplication`, `DataPackApplication`, `WorldApplication`, `WorldBackupTask`, `ScreenshotApplication`, `SchematicApplication`, `ServerApplication` |
| Launch | Validation, Java selection/download, arguments, auth, process/script creation, redaction, crash context | Questions/login recovery, progress, log/crash windows, visibility | `GameLaunchApplication`, `LaunchInteraction`, `LogApplication`; `LaunchDiagnosticsTest` |
| Java runtimes | Discovery, registry, install/uninstall, constraints | Management pages, prompts, progress | `JavaApplication`; registry/state tests |
| Updates | Release lookup, download/verification, replacement/relaunch | Update prompt/progress | `UpdateApplication`, `DefaultUpdateApplication`; update-check tests |
| Terracotta/network/platform | Session state, requests, progress, integration, platform operations | Page state, browser/file actions, notifications | `TerracottaApplication`; `TerracottaStateTest` |
| Themes/UI preferences | Serializable theme references, appearance settings, asset metadata | Theme resolution for display, colors/paint/fonts/stylesheets/backgrounds | `ThemeApplication`, `ResolvedTheme`, `ThemePackManager`; theme tests |
| Task infrastructure | Task graph, execution, progress, scheduling, cancellation | Task views, foreground/background state, controls | `TaskExecutionQueue` with injected executor; `TaskManagerTest`, queue tests |
| Bootstrap/diagnostics | Service construction, configuration, lifecycle signals, crash data | JavaFX startup, roots/stages, fatal-error windows | `ApplicationLifecycle`, `LogApplication`; `CrashReporter`/windows in UI; `LaunchDiagnosticsTest` |

## Completed boundary

- `org.jackhuang.hmcl.application` is the application boundary for all use cases listed
  above. UI pages, controllers, and wizard providers call application commands, queries,
  snapshots, and events instead of business/repository/service implementations; wiring is
  done in `EntryPoint`/`Launcher`.
- JavaFX properties/lists, display images, paint/font/stylesheets, dialogs, file choosers,
  windows, and UI-thread scheduling are in `org.jackhuang.hmcl.ui` or `com.jfoenix`.
  Framework-independent models/contracts remain shared where their behavior is neutral
  (`Account`, `GameSettings`, `DownloadSource`, `Task`, `State`, `ImageLoader<I>`,
  `RasterImage`, HTTP/task/state infrastructure).
- `ApplicationBoundaryTest` scans all 974 production Java files under `HMCL`,
  `HMCLCore`, `HMCLBoot`, and the two Minecraft bootstrap libraries:
  - non-presentation sources must not refer to JavaFX, JFoenix, or `org.jackhuang.hmcl.ui`
    (including fully-qualified strings/reflection text);
  - UI sources must not reference concrete workflow, repository, service, or manager
    implementations;
  - only presentation locations and the three JavaFX bootstrap classes are classified as
    presentation code; new files are checked automatically.
- `HMCL:headlessTest` excludes `ui/**`/`com/jfoenix/**` classes and removes JavaFX/JFoenix/
  `fx-gson` jars from the runtime, limits JDK modules, and verifies business tests run
  without loading toolkit classes (`HeadlessBusinessRuntimeTest`). Normal `HMCL:test`
  still covers UI adapter tests with the full runtime.

## Verification record

Toolchain: OpenJDK 21.0.5 (BellSoft 21.0.5+11-LTS), Gradle 9.9.1 (cached distribution,
offline builds), Windows.

Commands executed from the repository root:

- `gradle :HMCLCore:check :HMCL:check --offline` — passed. Includes compilation and
  normal tests plus `HMCLCore:headlessTest` / `HMCL:headlessTest`.
- `gradle :HMCLCore:checkstyleMain :HMCLCore:checkstyleTest :HMCL:checkstyleMain :HMCL:checkstyleTest --offline`
  — passed after removing stale imports and fixing formatting.
- `gradle :HMCL:test --tests org.jackhuang.hmcl.application.ApplicationBoundaryTest --offline`
  — passed (all production source roots, zero violations).
- `gradle :HMCL:compileJava --offline` — passed.

Environment limit: no interactive desktop/display session is available to this
automation, so an actual JavaFX window launch/user-flow smoke run was not executed.
Available compensating evidence is the successful JavaFX UI compile/test suite, headless
business runtime verification, and `ApplicationBoundaryTest`; the single-process UI
entry point remains `org.jackhuang.hmcl.Launcher`.

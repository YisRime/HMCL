# UI application boundary

HMCL keeps its existing JavaFX process and Gradle modules (`HMCL`, `HMCLCore`,
`HMCLBoot`). Business rules, application contracts, and models are framework-independent;
only presentation packages and the startup bootstrap compose JavaFX.

## Layers

- **Business and models** live in `HMCLCore` and the non-UI parts of `HMCL`. They use
  neutral state/events/executors (`util.state`, `TaskExecutionQueue`, `RasterImage`,
  `ImageLoader<I>`, `ImageFormats`) and preserve existing settings/account modpack formats.
- **Application contracts** live in `org.jackhuang.hmcl.application`. Commands, queries,
  task factories, snapshots, and interaction ports are grouped by use case:
  - `GameLaunchApplication`, `LaunchInteraction`, `LogApplication`, `ApplicationLifecycle`
  - `AccountApplication`, `AccountInteraction`, `AccountLoginMethod`
  - `SettingsApplication`, `ThemeApplication`, `UpdateApplication`
  - `GameDirectoryManager`, `InstanceApplication`, `InstanceReference`,
    `ManagedGameInstance`, `ManagedGameRepository`, `ManagedGameRepositorySnapshot`
  - `DownloadApplication`, `ModpackApplication`, `JavaApplication`
  - `ContentApplication`, `AddonApplication`, `DataPackApplication`, `WorldApplication`,
    `WorldBackupTask`, `ScreenshotApplication`, `SchematicApplication`, `ServerApplication`
  - `TerracottaApplication`
- **Presentation adapters** live in `org.jackhuang.hmcl.ui` and vendored `com.jfoenix`:
  JavaFX properties/bindings, image decoding and drawing, controls, dialogs, file choosers,
  windows, UI-thread dispatch, drag and drop, and startup UI wiring
  (`JavaFXLaunchInteraction`, `JavaFXAccountInteraction`, `TaskManager`, `FXThread`,
  `FontManager`, `Themes`, `StyleSheets`, `CrashReporter`).
- **Composition root** is `EntryPoint`/`Launcher` (plus `SelfDependencyPatcher`), which
  connects application entry points with their JavaFX adapters and starts the single process.

## Dependency rules

1. Non-presentation production sources must not reference JavaFX, JFoenix, or
   `org.jackhuang.hmcl.ui` through imports, fully-qualified names, strings, or reflection.
   The only allowed locations in `HMCL/src/main/java` are `org/jackhuang/hmcl/ui/**`,
   `com/jfoenix/**`, and the three bootstrap classes above; all other roots
   (`HMCL`, `HMCLCore`, `HMCLBoot`, and the two Minecraft bootstrap libraries) are audited.
2. UI code consumes application commands, queries, data/state contracts, and events. It must
   not reference concrete workflow/repository/service implementations such as
   `LauncherHelper`, `ModpackHelper`, `HMCLGameRepository`, `HMCLGameInstance`,
   `SettingsManager`, `AccountManager`, `DownloadProvider`, `LocalModFile`,
   `LocalAddonManager`, `JavaManager`, `TerracottaManager`, `ThemePackManager`,
   `LogExporter`, `CrashReportAnalyzer`, `UpdateChecker`, or `UpdateHandler`.
3. Framework-independent models and infrastructure (`Account`, `GameSettings`,
   `DownloadSource`, generic `Task`, `TaskExecutionQueue`, `State`, `ImageLoader<I>`,
   `RasterImage`) may be shared by application and UI code. Business behavior stays behind
   application entry points; pages/wizards own presentation and choice orchestration.
4. Business state never requires the JavaFX thread. UI bridges marshal notifications to the
   FX thread and release subscriptions when disposed.

`ApplicationBoundaryTest` enforces rules 1 and 2 on every Java source under all production
source roots, including newly added files. Presentation packages and bootstrap entry points
are classified by path, not exempted business logic; no directory outside those locations is
excluded.

## Headless verification

`HMCL:headlessTest` runs the migrated business/application tests in a dedicated test process:

- copies main classes while excluding `org/jackhuang/hmcl/ui/**` and `com/jfoenix/**`;
- removes JavaFX, JFoenix, and `fx-gson` jars from the runtime classpath;
- limits JDK modules (`java.se,jdk.unsupported,jdk.zipfs,jdk.attach,jdk.crypto.ec`) and sets
  `java.awt.headless=true`;
- runs representative settings, persistence, accounts, updates, Terracotta, diagnostic,
  and `HeadlessBusinessRuntimeTest` checks that `javafx.application.Platform`,
  `javafx.beans.property.Property`, and `com.jfoenix.controls.JFXButton` cannot be loaded.

Normal `HMCL:test` still compiles and runs JavaFX adapter/UI tests with the full runtime.
See `docs/UIDecouplingMigration.md` for the completed inventory and verification record.

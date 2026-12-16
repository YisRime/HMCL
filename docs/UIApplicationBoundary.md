# UI application boundary

HMCL keeps its existing JavaFX process and Gradle modules. Launch and modpack use cases
have entry points in `org.jackhuang.hmcl.application`:

- `GameLaunchApplication` starts a game, generates a script, and counts managed processes.
  Callers configure `Options` rather than receiving a `LauncherHelper`.
- `ModpackApplication` reads manifests/configurations and creates install/update tasks.
  Its task results, exception handling, optional-file selection, and scheduling remain those
  of the existing implementation.
- `LaunchInteraction` is the UI interaction port used by the launch workflow.
  `ui.JavaFXLaunchInteraction` implements it with the existing dialogs and windows.

UI pages must use these entry points instead of importing, constructing, or calling
`LauncherHelper` or `ModpackHelper`. The helpers remain behind the boundary to keep the
business implementation and diff small. Application APIs and these two workflows must
not reference `org.jackhuang.hmcl.ui`, JavaFX, or JFoenix directly.

The interaction port carries progress handles, confirmations, authentication recovery,
execution-policy prompts, process logs, crash presentation, and launcher visibility.
Its UI executor queues task continuations; `runInUi` may run immediately on the UI thread,
and `runLater` always queues. Java downloads retain the parent launch's task execution
slot. Log submission retains its existing batching and token redaction. A progress or
log handle belongs to its creating interaction implementation and launch.

To replace launch presentation, supply another `LaunchInteraction` implementation to
`GameLaunchApplication`; the launch workflow does not construct JavaFX controls.
The current JavaFX pages still own account selection, file choosers, navigation, and
presentation of modpack task results.

## Deliberately shared existing APIs

This is a use-case boundary, not complete separation of all UI and domain types.
`HMCLGameInstance`, `HMCLGameRepository`, account, settings, modpack, task, and log models
remain shared. Their existing observable properties, image types, repository operations,
and settings/JavaFX scheduling are retained. Other instance-management, download,
account-management, and settings UI still uses the existing APIs. Moving these to DTOs
and additional application interfaces is separate work with a larger diff.

`ApplicationBoundaryTest` guards the extracted source dependencies in the normal HMCL
test task. It does not claim that all other UI/business dependencies have been removed.
Existing progress-dialog and task-manager tests cover the reused lifecycle and queue.

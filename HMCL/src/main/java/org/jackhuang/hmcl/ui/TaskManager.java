// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui;

import javafx.beans.Observable;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import org.jackhuang.hmcl.task.TaskExecutionQueue;
import org.jackhuang.hmcl.task.TaskExecutor;
import org.jackhuang.hmcl.ui.binding.FXExecutors;
import org.jackhuang.hmcl.ui.construct.TaskDialogPane;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnmodifiableView;

import java.util.concurrent.CompletableFuture;

/// Serializes independent task executions and tracks their dialogs and pending completion actions.
///
/// All operations and access to the observable list must occur on the JavaFX application thread.
/// Entries remain registered while hidden. Completed entries remain until their pending action
/// is activated; entries without a pending action are removed when their executors stop.
/// Explicit child executions share their parent's execution slot. The next independent task
/// starts only after every executor in that slot has reported completion and its cleanup listeners
/// have run. Hiding or detaching a dialog does not release its slot.
@NotNullByDefault
public final class TaskManager {

    /// Summarizes tasks that need attention outside their progress dialogs.
    public enum Status {
        /// No task is queued, running in the background, or awaiting user action; foreground tasks may exist.
        IDLE,
        /// At least one task is running in the background without awaiting user action or an execution slot.
        RUNNING,
        /// At least one task awaits user action or an execution slot, with no task running in the background.
        PENDING
    }

    /// The application-wide task manager.
    private static final TaskManager INSTANCE = new TaskManager();

    /// Queued and active dialogs and completed dialogs awaiting user action.
    private final ObservableList<TaskDialogPane> tasks =
            FXCollections.observableArrayList(pane -> new Observable[]{pane.runningInBackgroundProperty(), pane.pendingActionProperty(), pane.queuedProperty()});

    /// The neutral queue that serializes executor work independently of its dialogs.
    private final TaskExecutionQueue executionQueue = new TaskExecutionQueue(FXExecutors.executor());

    /// A live view that prevents callers from modifying the task list.
    private final @UnmodifiableView ObservableList<TaskDialogPane> tasksView =
            FXCollections.unmodifiableObservableList(tasks);

    /// The aggregate status, with background execution taking priority over waiting tasks.
    private final ReadOnlyObjectWrapper<Status> status = new ReadOnlyObjectWrapper<>(this, "status", Status.IDLE);

    /// Creates the application-wide manager.
    private TaskManager() {
        status.bind(Bindings.createObjectBinding(() -> {
            boolean pending = false;
            for (TaskDialogPane pane : tasks) {
                if (pane.pendingActionProperty().get() != null || pane.queuedProperty().get())
                    pending = true;
                else if (pane.runningInBackgroundProperty().get())
                    return Status.RUNNING;
            }
            return pending ? Status.PENDING : Status.IDLE;
        }, tasks));
    }

    /// Returns the application-wide task manager.
    public static TaskManager getInstance() {
        return INSTANCE;
    }

    /// Returns an unmodifiable, observable view of queued tasks, active dialogs, and pending completion actions.
    public @UnmodifiableView ObservableList<TaskDialogPane> getTasks() {
        FXUtils.checkFxUserThread();
        return tasksView;
    }

    /// Returns the non-null aggregate task status as a read-only property.
    ///
    /// Background execution takes priority over queued tasks and pending user actions. Foreground tasks alone
    /// leave the status at [Status#IDLE]. Updates as tasks enter or leave these states.
    public ReadOnlyObjectProperty<Status> statusProperty() {
        FXUtils.checkFxUserThread();
        return status.getReadOnlyProperty();
    }

    /// Submits an unstarted executor, returning the same future while it remains registered.
    /// All executor listeners must be installed before submission. Callers must not subsequently
    /// invoke [TaskExecutor#start()] or [TaskExecutor#test()] directly.
    ///
    /// @param executor the executor to submit; an executor that has completed must not be resubmitted
    /// @param parent an executing parent whose slot this executor shares, or `null` to queue
    ///               an independent execution; a parent must still belong to the active group
    /// @return a future completed after the executor's stop listeners and their preceding JavaFX
    ///         callbacks have run; its value indicates execution success
    /// @throws IllegalArgumentException if `parent` is not executing in the active group
    public CompletableFuture<Boolean> submit(TaskExecutor executor, @Nullable TaskExecutor parent) {
        FXUtils.checkFxUserThread();
        return executionQueue.submit(executor, parent);
    }

    /// Registers a dialog; registering an existing entry has no effect.
    public void register(TaskDialogPane pane) {
        FXUtils.checkFxUserThread();
        if (!tasks.contains(pane))
            tasks.add(pane);
    }

    /// Removes a dialog; removing an absent entry has no effect.
    public void unregister(TaskDialogPane pane) {
        FXUtils.checkFxUserThread();
        tasks.remove(pane);
    }
}

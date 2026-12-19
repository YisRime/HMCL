// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.task;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/// Runs independent task executions one at a time and lets declared child executions share a slot.
///
/// The supplied completion executor determines where queue state is released after an executor
/// stops. It should preserve submission order for callbacks and must not reject completion work.
@NotNullByDefault
public final class TaskExecutionQueue {

    /// Serializes access to the queue and execution registry.
    private final Object lock = new Object();
    /// Dispatches completion callbacks after task listeners have run.
    private final Executor completionExecutor;
    /// Independent executions waiting in submission order.
    private final ArrayDeque<Execution> queue = new ArrayDeque<>();
    /// Submitted executions, retained independently of their dialogs' visibility or attachment.
    private final IdentityHashMap<TaskExecutor, Execution> executions = new IdentityHashMap<>();
    /// The group currently owning the execution slot, or `null` when idle.
    private @Nullable Group activeGroup;

    /// Creates a queue with an executor for task-stop completion callbacks.
    ///
    /// @param completionExecutor dispatches queue release after executor listeners complete
    public TaskExecutionQueue(Executor completionExecutor) {
        this.completionExecutor = completionExecutor;
    }

    /// Submits an unstarted executor, returning the same future while it remains registered.
    /// All executor listeners must be installed before submission. Callers must not subsequently
    /// invoke [TaskExecutor#start()] or [TaskExecutor#test()] directly.
    ///
    /// @param executor the executor to submit; a completed executor must not be resubmitted
    /// @param parent an executing parent whose slot this executor shares, or `null` to queue an
    ///               independent execution; a parent must still belong to the active group
    /// @return a future completed after the executor's stop listeners and preceding callbacks run;
    ///         its value indicates execution success
    /// @throws IllegalArgumentException if `parent` is not executing in the active group
    public CompletableFuture<Boolean> submit(TaskExecutor executor, @Nullable TaskExecutor parent) {
        final Execution execution;
        @Nullable Execution firstToStart;
        synchronized (lock) {
            @Nullable Execution existing = executions.get(executor);
            if (existing != null)
                return existing.completion;

            Group group;
            if (parent == null) {
                group = new Group();
            } else {
                @Nullable Execution owner = executions.get(parent);
                if (owner == null || owner.group != activeGroup)
                    throw new IllegalArgumentException("Parent executor is not running");
                group = owner.group;
            }

            execution = new Execution(executor, group);
            executions.put(executor, execution);
            executor.addTaskListener(new TaskListener() {
                /// Releases the slot after earlier stop listeners and their dispatched callbacks.
                @Override
                public void onStop(boolean success, TaskExecutor stoppedExecutor) {
                    completionExecutor.execute(() -> complete(execution, success));
                }
            });
            if (parent == null) {
                queue.addLast(execution);
                firstToStart = startNextLocked();
            } else {
                group.members++;
                firstToStart = execution;
            }
        }

        if (firstToStart != null)
            firstToStart.executor.start();
        return execution.completion;
    }

    /// Selects and marks the oldest independent execution when the slot is idle.
    private @Nullable Execution startNextLocked() {
        if (activeGroup != null || queue.isEmpty())
            return null;
        Execution next = queue.removeFirst();
        activeGroup = next.group;
        next.group.members++;
        return next;
    }

    /// Completes a submitted execution once and advances the queue after releasing its group.
    private void complete(Execution execution, boolean success) {
        synchronized (lock) {
            if (executions.remove(execution.executor) == null)
                return;
            if (--execution.group.members == 0)
                activeGroup = null;
        }

        execution.completion.complete(success);

        @Nullable Execution next;
        synchronized (lock) {
            next = startNextLocked();
        }
        if (next != null)
            next.executor.start();
    }

    /// Counts started members that have not yet released their shared execution slot.
    private static final class Group {
        /// The number of started group members whose stop notifications remain unprocessed.
        private int members;
    }

    /// Retains scheduling state even if the task's presentation is hidden or detached.
    private static final class Execution {
        /// The executor started when this execution's group owns the slot.
        private final TaskExecutor executor;
        /// The execution slot shared with explicitly declared child executors.
        private final Group group;
        /// Completion observed after stop listeners have run.
        private final CompletableFuture<Boolean> completion = new CompletableFuture<>();

        /// Creates an execution in the supplied group.
        ///
        /// @param executor the task executor
        /// @param group the execution slot shared with parent or child tasks
        private Execution(TaskExecutor executor, Group group) {
            this.executor = executor;
            this.group = group;
        }
    }
}

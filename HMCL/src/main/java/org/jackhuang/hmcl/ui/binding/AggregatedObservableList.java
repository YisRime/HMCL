// SPDX-FileCopyrightText: Copyright (C) 2021 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.UnmodifiableView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/// Maintains an observable concatenation of source lists while preserving their order and update events.
@NotNullByDefault
public final class AggregatedObservableList<T> {

    /// Source lists in their aggregate order.
    private final List<ObservableList<? extends T>> lists = new ArrayList<>();
    /// Last observed source-list sizes, parallel to [#lists].
    private final List<Integer> sizes = new ArrayList<>();
    /// Listeners attached to source lists, parallel to [#lists].
    private final List<InternalListModificationListener> listeners = new ArrayList<>();
    /// Mutable backing list updated from source-list changes.
    private final ObservableList<T> aggregatedList = FXCollections.observableArrayList();
    /// Read-only observable view of the aggregate.
    private final @UnmodifiableView ObservableList<T> aggregatedListView = FXCollections.unmodifiableObservableList(aggregatedList);

    /// Creates an empty observable aggregate.
    public AggregatedObservableList() {
    }

    /// Returns the read-only observable aggregate.
    ///
    /// @return a live unmodifiable view of the aggregated list
    public @UnmodifiableView ObservableList<T> getAggregatedList() {
        return aggregatedListView;
    }

    /// Adds a source list after all currently aggregated source lists.
    ///
    /// @param list the list whose changes will be mirrored
    public void appendList(@NotNull ObservableList<? extends T> list) {
        assert !lists.contains(list) : "List is already contained: " + list;
        lists.add(list);
        final InternalListModificationListener listener = new InternalListModificationListener(list);
        list.addListener(listener);
        //System.out.println("list = " + list + " puttingInMap=" + list.hashCode());
        sizes.add(list.size());
        aggregatedList.addAll(list);
        listeners.add(listener);
        assert lists.size() == sizes.size() && lists.size() == listeners.size() :
                "lists.size=" + lists.size() + " not equal to sizes.size=" + sizes.size() + " or not equal to listeners.size=" + listeners.size();
    }

    /// Adds a source list before all currently aggregated source lists.
    ///
    /// @param list the list whose changes will be mirrored
    public void prependList(@NotNull ObservableList<? extends T> list) {
        assert !lists.contains(list) : "List is already contained: " + list;
        lists.add(0, list);
        final InternalListModificationListener listener = new InternalListModificationListener(list);
        list.addListener(listener);
        //System.out.println("list = " + list + " puttingInMap=" + list.hashCode());
        sizes.add(0, list.size());
        aggregatedList.addAll(0, list);
        listeners.add(0, listener);
        assert lists.size() == sizes.size() && lists.size() == listeners.size() :
                "lists.size=" + lists.size() + " not equal to sizes.size=" + sizes.size() + " or not equal to listeners.size=" + listeners.size();
    }

    /// Removes a source list and detaches its change listener.
    ///
    /// @param list the source list to remove
    /// @throws IllegalArgumentException if the list is not part of this aggregate
    public void removeList(@NotNull ObservableList<? extends T> list) {
        assert lists.size() == sizes.size() && lists.size() == listeners.size() :
                "lists.size=" + lists.size() + " not equal to sizes.size=" + sizes.size() + " or not equal to listeners.size=" + listeners.size();
        final int index = lists.indexOf(list);
        if (index < 0) {
            throw new IllegalArgumentException("Cannot remove a list that is not contained: " + list + " lists=" + lists);
        }
        final int startIndex = getStartIndex(list);
        final int endIndex = getEndIndex(list, startIndex);
        // we want to find the start index of this list inside the aggregated List. End index will be start + size - 1.
        lists.remove(list);
        sizes.remove(index);
        final InternalListModificationListener listener = listeners.remove(index);
        list.removeListener(listener);
        aggregatedList.remove(startIndex, endIndex + 1); // end + 1 because end is exclusive
        assert lists.size() == sizes.size() && lists.size() == listeners.size() :
                "lists.size=" + lists.size() + " not equal to sizes.size=" + sizes.size() + " or not equal to listeners.size=" + listeners.size();
    }

    /// Returns the first aggregate index occupied by the specified source list.
    ///
    /// @param list a source list currently in the aggregate
    /// @return the source list's starting index
    private int getStartIndex(@NotNull ObservableList<? extends T> list) {
        int startIndex = 0;
        //System.out.println("=== searching startIndex of " + list);
        assert lists.size() == sizes.size() : "lists.size=" + lists.size() + " not equal to sizes.size=" + sizes.size();
        final int listIndex = lists.indexOf(list);
        for (int i = 0; i < listIndex; i++) {
            final Integer size = sizes.get(i);
            startIndex += size;
            //System.out.println(" startIndex = " + startIndex + " added=" + size);
        }
        //System.out.println("startIndex = " + startIndex);
        return startIndex;
    }

    /// Returns the last aggregate index occupied by the specified source list.
    ///
    /// @param list a source list currently in the aggregate
    /// @param startIndex the source list's starting index
    /// @return the source list's last index, or `startIndex - 1` when empty
    private int getEndIndex(@NotNull ObservableList<? extends T> list, int startIndex) {
        assert lists.size() == sizes.size() : "lists.size=" + lists.size() + " not equal to sizes.size=" + sizes.size();
        final int index = lists.indexOf(list);
        return startIndex + sizes.get(index) - 1;
    }

    /// Mirrors mutations from one source list into the concatenated aggregate.
    private final class InternalListModificationListener implements ListChangeListener<T> {

        /// Source list observed by this listener.
        private final ObservableList<? extends T> list;

        /// Creates a listener for one source list.
        ///
        /// @param list the source list to observe
        public InternalListModificationListener(ObservableList<? extends T> list) {
            this.list = list;
        }

        /// Applies one source-list change to the matching range in the aggregate.
        ///
        /// @param change the source-list change to mirror
        @Override
        public void onChanged(Change<? extends T> change) {
            final ObservableList<? extends T> changedList = change.getList();
            final int startIndex = getStartIndex(list);
            final int index = lists.indexOf(list);
            final int newSize = changedList.size();
            //System.out.println("onChanged for list=" + list + " aggregate=" + aggregatedList);
            while (change.next()) {
                final int from = change.getFrom();
                final int to = change.getTo();
                //System.out.println(" startIndex=" + startIndex + " from=" + from + " to=" + to);
                if (change.wasPermutated()) {
                    final ArrayList<T> copy = new ArrayList<>(aggregatedList.subList(startIndex + from, startIndex + to));
                    //System.out.println("  permutating sublist=" + copy);
                    for (int oldIndex = from; oldIndex < to; oldIndex++) {
                        int newIndex = change.getPermutation(oldIndex);
                        copy.set(newIndex - from, aggregatedList.get(startIndex + oldIndex));
                    }
                    //System.out.println("  permutating done sublist=" + copy);
                    aggregatedList.subList(startIndex + from, startIndex + to).clear();
                    aggregatedList.addAll(startIndex + from, copy);
                } else if (change.wasUpdated()) {
                    // do nothing
                } else {
                    if (change.wasRemoved()) {
                        List<? extends T> removed = change.getRemoved();
                        //System.out.println("  removed= " + removed);
                        // IMPORTANT! FROM == TO when removing items.
                        aggregatedList.remove(startIndex + from, startIndex + from + removed.size());
                    }
                    if (change.wasAdded()) {
                        List<? extends T> added = change.getAddedSubList();
                        //System.out.println("  added= " + added);
                        //add those elements to your data
                        aggregatedList.addAll(startIndex + from, added);
                    }
                }
            }
            // update the size of the list in the map
            //System.out.println("list = " + list + " puttingInMap=" + list.hashCode());
            sizes.set(index, newSize);
            //System.out.println("listSizesMap = " + sizes);
        }

    }

    /// Returns the aggregate contents formatted in list notation.
    public String dump() {
        return dump(x -> x);
    }

    /// Returns the aggregate contents formatted with the supplied element formatter.
    ///
    /// @param function converts each element to its displayed value
    /// @return the formatted aggregate
    public String dump(Function<T, Object> function) {
        StringBuilder sb = new StringBuilder();
        sb.append("[");
        aggregatedList.forEach(el -> sb.append(function.apply(el)).append(","));
        final int length = sb.length();
        sb.replace(length - 1, length, "");
        sb.append("]");
        return sb.toString();
    }
}

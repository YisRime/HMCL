// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.collections.transformation.TransformationList;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnmodifiableView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/// Maps each presentation list element while preserving additions, removals, replacements and permutations.
@NotNullByDefault
public final class MappedObservableList<E extends @Nullable Object, F extends @Nullable Object> extends TransformationList<E, F> {

    /// This method creates a mapping of `source`, using `mapper` as the converter.
    ///
    /// If an item is added to `source`, `mapper` will be invoked to create a corresponding item, which will also be added to the returned `ObservableList`.
    /// If an item is removed from `source`, the corresponding item in the returned `ObservableList` will also be removed.
    /// If `source` is permutated, the returned `ObservableList` will also be permutated in the same way.
    ///
    /// The returned `ObservableList` is unmodifiable.
    public static <T extends @Nullable Object, U extends @Nullable Object> @UnmodifiableView ObservableList<U> create(ObservableList<T> source, Function<T, U> mapper) {
        return new MappedObservableList<>(source, mapper);
    }

    /// Creates or refreshes a presentation element from its source element.
    private final Function<? super F, ? extends E> mapper;
    /// Mutable mapping cache owned exclusively by this transformation.
    private final List<E> elements;

    /// Creates the initial mapped list and observes all later source changes.
    public MappedObservableList(ObservableList<? extends F> source, Function<? super F, ? extends E> mapper) {
        super(source);
        this.mapper = mapper;
        this.elements = new ArrayList<>(source.size());
        for (F f : source) {
            elements.add(mapper.apply(f));
        }
    }

    /// Translates source changes and emits equivalent JavaFX change records for the cached elements.
    @Override
    @SuppressWarnings("unchecked")
    protected void sourceChanged(ListChangeListener.Change<? extends F> change) {
        beginChange();
        while (change.next()) {
            int from = change.getFrom();
            int to = change.getTo();

            if (change.wasPermutated()) {
                @Nullable Object[] temp = new @Nullable Object[to - from];
                int[] permutations = new int[to - from];

                for (int i = 0; i < temp.length; i++) {
                    temp[i] = elements.get(from + i);
                }

                for (int i = from; i < to; i++) {
                    int n = i - from;
                    int permutation = change.getPermutation(i);
                    permutations[n] = permutation;
                    elements.set(permutation, (E) temp[n]);
                }

                nextPermutation(from, to, permutations);
            } else if (change.wasUpdated()) {
                for (int i = from; i < to; i++) {
                    elements.set(i, mapper.apply(getSource().get(i)));
                    nextUpdate(i);
                }
            } else {
                List<E> removed = List.of();
                if (change.wasRemoved()) {
                    List<E> subList = elements.subList(from, from + change.getRemovedSize());
                    removed = new ArrayList<>(subList);
                    subList.clear();
                }

                if (change.wasAdded()) {
                    @Nullable Object[] temp = new @Nullable Object[to - from];
                    List<? extends F> addedSubList = change.getAddedSubList();
                    for (int i = 0; i < addedSubList.size(); i++) {
                        temp[i] = mapper.apply(addedSubList.get(i));
                    }
                    elements.addAll(from, (List<E>) Arrays.asList(temp));
                }

                if (change.wasRemoved() && change.wasAdded()) {
                    nextReplace(from, to, removed);
                } else if (change.wasRemoved()) {
                    nextRemove(from, removed);
                } else if (change.wasAdded()) {
                    nextAdd(from, to);
                }
            }
        }
        endChange();
    }

    /// Reads one mapped element.
    @Override
    public E get(int index) {
        return elements.get(index);
    }

    /// Returns the mapped size, identical to the source size.
    @Override
    public int size() {
        return elements.size();
    }

    /// Resolves a validated view index to the identical source index.
    @Override
    public int getSourceIndex(int index) {
        Objects.checkIndex(index, this.size());
        return index;
    }

    /// Resolves a validated source index to the identical view index.
    @Override
    public int getViewIndex(int index) {
        Objects.checkIndex(index, this.size());
        return index;
    }

}

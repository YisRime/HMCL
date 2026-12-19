// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.ObservableListBase;
import org.junit.jupiter.api.Test;
import org.jetbrains.annotations.NotNullByDefault;

import java.util.*;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/// Verifies presentation list mapping through mutations, source updates and permutations.
@NotNullByDefault
public class MappedObservableListTest {

    /// Initial elements map in source order.
    @Test
    public void testInitialMapping() {
        ObservableList<Integer> source = FXCollections.observableArrayList(1, 2, 3, 4, 5);
        ObservableList<String> mapped = MappedObservableList.create(source, i -> "Item-" + i);

        assertEquals(5, mapped.size());
        assertEquals("Item-1", mapped.get(0));
        assertEquals("Item-2", mapped.get(1));
        assertEquals("Item-3", mapped.get(2));
        assertEquals("Item-4", mapped.get(3));
        assertEquals("Item-5", mapped.get(4));
    }

    /// Appends and indexed insertions preserve mapped order.
    @Test
    public void testAdd() {
        ObservableList<Integer> source = FXCollections.observableArrayList(1, 2, 3);
        ObservableList<String> mapped = MappedObservableList.create(source, i -> "Item-" + i);

        source.add(4);
        assertEquals(4, mapped.size());
        assertEquals("Item-4", mapped.get(3));

        source.add(1, 10);
        assertEquals(5, mapped.size());
        assertEquals("Item-10", mapped.get(1));
        assertEquals("Item-2", mapped.get(2));
    }

    /// Single and ranged removals retain the remaining mapped values.
    @Test
    public void testRemove() {
        ObservableList<Integer> source = FXCollections.observableArrayList(1, 2, 3, 4, 5);
        ObservableList<String> mapped = MappedObservableList.create(source, i -> "Item-" + i);

        source.remove(2);
        assertEquals(4, mapped.size());
        assertEquals("Item-1", mapped.get(0));
        assertEquals("Item-2", mapped.get(1));
        assertEquals("Item-4", mapped.get(2));
        assertEquals("Item-5", mapped.get(3));

        source.remove(Integer.valueOf(1));
        assertEquals(3, mapped.size());
        assertEquals("Item-2", mapped.get(0));
        assertEquals("Item-4", mapped.get(1));
        assertEquals("Item-5", mapped.get(2));

        source.remove(1, 3);
        assertEquals(1, mapped.size());
        assertEquals("Item-2", mapped.get(0));
    }

    /// Replacing an item refreshes only its mapped position.
    @Test
    public void testSet() {
        ObservableList<Integer> source = FXCollections.observableArrayList(1, 2, 3, 4, 5);
        ObservableList<String> mapped = MappedObservableList.create(source, i -> "Item-" + i);

        source.set(2, 10);
        assertEquals(5, mapped.size());

        // Verify the actual values
        assertEquals("Item-1", mapped.get(0));
        assertEquals("Item-2", mapped.get(1));
        assertEquals("Item-10", mapped.get(2));
        assertEquals("Item-4", mapped.get(3));
        assertEquals("Item-5", mapped.get(4));
    }

    /// Source permutations reorder existing mapped values.
    @Test
    public void testSort() {
        ObservableList<Integer> source = FXCollections.observableArrayList(5, 3, 1, 4, 2);
        ObservableList<String> mapped = MappedObservableList.create(source, i -> "Item-" + i);

        FXCollections.sort(source);

        assertEquals(5, mapped.size());
        assertEquals("Item-1", mapped.get(0));
        assertEquals("Item-2", mapped.get(1));
        assertEquals("Item-3", mapped.get(2));
        assertEquals("Item-4", mapped.get(3));
        assertEquals("Item-5", mapped.get(4));
    }

    /// Clearing removes every cached mapping.
    @Test
    public void testClear() {
        ObservableList<Integer> source = FXCollections.observableArrayList(1, 2, 3, 4, 5);
        ObservableList<String> mapped = MappedObservableList.create(source, i -> "Item-" + i);

        source.clear();

        assertEquals(0, mapped.size());
        assertTrue(mapped.isEmpty());
        assertThrows(IndexOutOfBoundsException.class, () -> mapped.get(0));
    }

    /// Batch additions create every new mapping.
    @Test
    public void testAddAll() {
        ObservableList<Integer> source = FXCollections.observableArrayList(1, 2);
        ObservableList<String> mapped = MappedObservableList.create(source, i -> "Item-" + i);

        source.addAll(3, 4, 5);

        assertEquals(5, mapped.size());
        assertEquals("Item-3", mapped.get(2));
        assertEquals("Item-4", mapped.get(3));
        assertEquals("Item-5", mapped.get(4));
    }

    /// Batch removals retain unaffected mappings.
    @Test
    public void testRemoveAll() {
        ObservableList<Integer> source = FXCollections.observableArrayList(1, 2, 3, 4, 5);
        ObservableList<String> mapped = MappedObservableList.create(source, i -> "Item-" + i);

        source.removeAll(2, 4);

        assertEquals(3, mapped.size());
        assertEquals("Item-1", mapped.get(0));
        assertEquals("Item-3", mapped.get(1));
        assertEquals("Item-5", mapped.get(2));
    }

    /// Replacing the full source updates the mapped list.
    @Test
    public void testSetAll() {
        ObservableList<Integer> source = FXCollections.observableArrayList(1, 2, 3);
        ObservableList<String> mapped = MappedObservableList.create(source, i -> "Item-" + i);

        source.setAll(10, 20, 30, 40);

        assertEquals(4, mapped.size());
        assertEquals("Item-10", mapped.get(0));
        assertEquals("Item-20", mapped.get(1));
        assertEquals("Item-30", mapped.get(2));
        assertEquals("Item-40", mapped.get(3));
    }

    /// View indices resolve to matching source indices with bounds checks.
    @Test
    public void testGetSourceIndex() {
        ObservableList<Integer> source = FXCollections.observableArrayList(1, 2, 3, 4, 5);
        MappedObservableList<String, Integer> mapped = new MappedObservableList<>(source, i -> "Item-" + i);

        assertEquals(0, mapped.getSourceIndex(0));
        assertEquals(2, mapped.getSourceIndex(2));
        assertEquals(4, mapped.getSourceIndex(4));

        assertThrows(IndexOutOfBoundsException.class, () -> mapped.getSourceIndex(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> mapped.getSourceIndex(5));
    }

    /// Source indices resolve to matching view indices with bounds checks.
    @Test
    public void testGetViewIndex() {
        ObservableList<Integer> source = FXCollections.observableArrayList(1, 2, 3, 4, 5);
        MappedObservableList<String, Integer> mapped = new MappedObservableList<>(source, i -> "Item-" + i);

        assertEquals(0, mapped.getViewIndex(0));
        assertEquals(2, mapped.getViewIndex(2));
        assertEquals(4, mapped.getViewIndex(4));

        assertThrows(IndexOutOfBoundsException.class, () -> mapped.getViewIndex(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> mapped.getViewIndex(5));
    }

    /// Mixed mutations preserve mappings through insertions, removals and sorting.
    @Test
    public void testComplexOperations() {
        ObservableList<Integer> source = FXCollections.observableArrayList();
        ObservableList<String> mapped = MappedObservableList.create(source, i -> "Item-" + i);

        // Start with empty
        assertEquals(0, mapped.size());

        // Add some elements
        source.addAll(1, 2, 3, 4, 5);
        assertEquals(5, mapped.size());

        // Remove middle element
        source.remove(2);
        assertEquals(4, mapped.size());
        assertEquals("Item-4", mapped.get(2));

        // Sort
        FXCollections.sort(source, Collections.reverseOrder());
        assertEquals("Item-5", mapped.get(0));
        assertEquals("Item-4", mapped.get(1));
        assertEquals("Item-2", mapped.get(2));
        assertEquals("Item-1", mapped.get(3));

        // Add at specific position
        source.add(2, 3);
        assertEquals(5, mapped.size());
        assertEquals("Item-3", mapped.get(2));
    }

    /// Test for [javafx.collections.ListChangeListener.Change#wasUpdated()].
    @Test
    public void testUpdate() {
        /// Mutable test source capable of emitting in-place update events.
        @NotNullByDefault
        class TestUpdateList<T> extends ObservableListBase<T> {
            /// Source values changed by the explicit update command.
            private final List<T> backingList;

            /// Creates fixed-size mutable values for update events.
            @SafeVarargs
            public TestUpdateList(T... items) {
                this.backingList = Arrays.asList(items);
            }

            /// Returns the source element count.
            @Override
            public int size() {
                return backingList.size();
            }

            /// Reads the current source value at an index.
            @Override
            public T get(int index) {
                return backingList.get(index);
            }

            /// Transforms a range and emits one update per affected index.
            public void updateItem(int beginIndex, int endIndex, Function<T, T> mapper) {
                Objects.checkFromToIndex(beginIndex, endIndex, size());
                beginChange();
                for (int i = beginIndex; i < endIndex; i++) {
                    backingList.set(i, mapper.apply(backingList.get(i)));
                    nextUpdate(i);
                }
                endChange();
            }
        }

        TestUpdateList<Integer> source = new TestUpdateList<>(1, 2, 3, 4, 5);
        ObservableList<String> mapped = MappedObservableList.create(source, i -> "Item-" + i);

        source.updateItem(2, 4, i -> i * 10);
        assertEquals(5, mapped.size());
        assertEquals("Item-1", mapped.get(0));
        assertEquals("Item-2", mapped.get(1));
        assertEquals("Item-30", mapped.get(2));
        assertEquals("Item-40", mapped.get(3));
        assertEquals("Item-5", mapped.get(4));
    }
}

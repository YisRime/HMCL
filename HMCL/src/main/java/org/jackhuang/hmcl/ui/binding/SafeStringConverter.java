// SPDX-FileCopyrightText: Copyright (C) 2020 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;

import org.jackhuang.hmcl.util.function.ExceptionalFunction;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import javafx.util.StringConverter;

/// Parses UI text with explicit validation and configurable malformed-input fallback.
@NotNullByDefault
public final class SafeStringConverter<S extends T, T> extends StringConverter<T> {

    /// Parses integer text with zero as the fallback.
    public static SafeStringConverter<Integer, Number> fromInteger() {
        return new SafeStringConverter<Integer, Number>(Integer::parseInt, NumberFormatException.class)
                .fallbackTo(0);
    }

    /// Parses double text with zero as the fallback.
    public static SafeStringConverter<Double, Number> fromDouble() {
        return new SafeStringConverter<Double, Number>(Double::parseDouble, NumberFormatException.class)
                .fallbackTo(0.0);
    }

    /// Parses only finite doubles with zero as the fallback.
    public static SafeStringConverter<Double, Number> fromFiniteDouble() {
        return new SafeStringConverter<Double, Number>(Double::parseDouble, NumberFormatException.class)
                .restrict(Double::isFinite)
                .fallbackTo(0.0);
    }

    /// Conversion function that may throw a malformed-input exception.
    private final ExceptionalFunction<String, S, ?> converter;
    /// Exception type treated as invalid text rather than a programming failure.
    private final Class<?> malformedExceptionClass;
    /// Value returned when parsing fails or violates a restriction.
    private @Nullable S fallbackValue = null;
    /// Additional validation predicates applied in registration order.
    private final List<Predicate<S>> restrictions = new ArrayList<>();

    /// Creates a converter and declares its expected malformed-input exception type.
    public <E extends Exception> SafeStringConverter(ExceptionalFunction<String, S, E> converter, Class<E> malformedExceptionClass) {
        this.converter = converter;
        this.malformedExceptionClass = malformedExceptionClass;
    }

    /// Formats null as empty text and delegates other values to their string representation.
    @Override
    public String toString(@Nullable T object) {
        return object == null ? "" : object.toString();
    }

    /// Returns the parsed value or the configured fallback.
    @Override
    public @Nullable S fromString(@Nullable String string) {
        return tryParse(string).orElse(fallbackValue);
    }

    /// Parses non-null text and applies all restrictions, propagating unexpected failures.
    private Optional<S> tryParse(@Nullable String string) {
        if (string == null) {
            return Optional.empty();
        }

        S converted;
        try {
            converted = converter.apply(string);
        } catch (Exception e) {
            if (malformedExceptionClass.isInstance(e)) {
                return Optional.empty();
            }
            if (e instanceof RuntimeException) {
                throw (RuntimeException) e;
            } else {
                throw new RuntimeException(e);
            }
        }

        if (!filter(converted)) {
            return Optional.empty();
        }

        return Optional.of(converted);
    }

    /// Checks that every registered restriction accepts a parsed value.
    private boolean filter(S value) {
        for (Predicate<S> restriction : restrictions) {
            if (!restriction.test(value)) {
                return false;
            }
        }
        return true;
    }

    /// Sets the fallback returned for malformed or rejected input.
    public SafeStringConverter<S, T> fallbackTo(@Nullable S fallbackValue) {
        this.fallbackValue = fallbackValue;
        return this;
    }

    /// Adds a validation predicate and returns this converter.
    public SafeStringConverter<S, T> restrict(Predicate<S> condition) {
        this.restrictions.add(condition);
        return this;
    }

    /// Exposes parsing and restrictions as a validation predicate.
    public Predicate<String> asPredicate() {
        return string -> tryParse(string).isPresent();
    }

    /// Passes the validation predicate to a UI validator.
    public SafeStringConverter<S, T> asPredicate(Consumer<Predicate<String>> consumer) {
        consumer.accept(asPredicate());
        return this;
    }
}

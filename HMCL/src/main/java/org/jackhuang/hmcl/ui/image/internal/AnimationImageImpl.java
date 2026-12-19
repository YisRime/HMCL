// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.image.internal;

import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.beans.value.WritableValue;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.util.Duration;
import org.jackhuang.hmcl.ui.image.AnimationImage;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/// JavaFX image that displays decoded animation frames through a timeline.
@NotNullByDefault
public final class AnimationImageImpl extends WritableImage implements AnimationImage {
    /// Timeline that advances frames, or null before playback starts.
    private @Nullable Animation animation;
    /// Copied ARGB frame pixels in playback order.
    private final @Unmodifiable List<int @Unmodifiable []> frames;
    /// Frame durations in milliseconds.
    private final @Unmodifiable List<Integer> durations;
    /// Number of timeline cycles.
    private final int cycleCount;

    /// Creates an animated image from owned copies of the supplied frames and durations.
    ///
    /// @param width the frame width in pixels
    /// @param height the frame height in pixels
    /// @param frames ARGB pixels for each frame
    /// @param durations duration of each frame in milliseconds
    /// @param cycleCount timeline cycle count
    /// @throws IllegalArgumentException when the frame and duration counts differ
    public AnimationImageImpl(int width, int height, int[][] frames, int[] durations, int cycleCount) {
        super(width, height);
        if (frames.length != durations.length) {
            throw new IllegalArgumentException("frames.length != durations.length");
        }

        List<int @Unmodifiable []> copiedFrames = new ArrayList<>(frames.length);
        for (int[] frame : frames) {
            copiedFrames.add(frame.clone());
        }
        this.frames = List.copyOf(copiedFrames);
        this.durations = java.util.Arrays.stream(durations).boxed().toList();
        this.cycleCount = cycleCount;
        play();
    }

    /// Starts the frame timeline once and leaves an already running animation unchanged.
    public void play() {
        if (animation == null) {
            animation = new Animation(this);
            animation.timeline.play();
        }
    }

    /// Copies the selected frame into this image's pixel buffer.
    ///
    /// @param frameIndex the frame index to display
    private void updateImage(int frameIndex) {
        int width = (int) getWidth();
        int height = (int) getHeight();
        int[] frame = frames.get(frameIndex);
        getPixelWriter().setPixels(0, 0,
                width, height,
                PixelFormat.getIntArgbInstance(),
                frame, 0, width);
    }

    /// Drives the timeline and stops it when the owning image is reclaimed.
    @NotNullByDefault
    private static final class Animation implements WritableValue<Integer> {
        /// Timeline containing one discrete key frame per image frame.
        private final Timeline timeline = new Timeline();
        /// Weak owner reference so an abandoned image does not stay alive through the timeline.
        private final WeakReference<AnimationImageImpl> imageRef;
        /// Most recently selected frame index.
        private @Nullable Integer value;

        /// Builds frame keyframes and final duration from the owner snapshots.
        private Animation(AnimationImageImpl image) {
            this.imageRef = new WeakReference<>(image);
            timeline.setCycleCount(image.cycleCount);
            int elapsed = 0;
            for (int i = 0; i < image.frames.size(); i++) {
                timeline.getKeyFrames().add(new KeyFrame(Duration.millis(elapsed),
                        new KeyValue(this, i, Interpolator.DISCRETE)));
                elapsed += image.durations.get(i);
            }
            timeline.getKeyFrames().add(new KeyFrame(Duration.millis(elapsed)));
        }

        /// Returns the current frame index, or null before the timeline's first pulse.
        @Override
        public @Nullable Integer getValue() {
            return value;
        }

        /// Displays a frame or stops playback if the weakly held image no longer exists.
        @Override
        public void setValue(Integer value) {
            this.value = value;
            @Nullable AnimationImageImpl image = imageRef.get();
            if (image == null) {
                timeline.stop();
                return;
            }
            image.updateImage(value);
        }
    }
}

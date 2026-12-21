// SPDX-FileCopyrightText: Copyright (C) 2020 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.construct;

import com.jfoenix.utils.JFXNodeUtils;
import javafx.application.Platform;
import javafx.beans.InvalidationListener;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.value.ObservableBooleanValue;
import javafx.css.*;
import javafx.css.converter.InsetsConverter;
import javafx.css.converter.PaintConverter;
import javafx.css.converter.SizeConverter;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Background;
import javafx.scene.layout.BackgroundFill;
import javafx.scene.layout.CornerRadii;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.Paint;
import javafx.stage.Window;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/// Wraps content with uniform selection, hover, focus, and press color transitions behind it.
/// Feedback covers padding without replacing the background. Corners and margins follow the first
/// background fill of this pane, the wrapped [Region], or the nearest ancestor [Region] with a
/// rounded background, so a highlighted row keeps the shape of the surface it sits on. A stylesheet
/// may override the corners with `-jfx-feedback-radius` and the margins with
/// `-jfx-feedback-insets`; a negative radius or no margins keep them derived. Percentage radii use
/// this pane's dimensions. Only background presses trigger press feedback. Window focus loss cancels
/// press and focus feedback, but hover remains available. Construction and changes must occur on the
/// FX thread.
@NotNullByDefault
public class RipplerContainer extends StackPane {
    /// The CSS class assigned to this pane.
    private static final String DEFAULT_STYLE_CLASS = "rippler-container";

    /// Marks containers whose background presses produce visual feedback.
    private static final PseudoClass PRESS_FEEDBACK_ENABLED = PseudoClass.getPseudoClass("press-feedback-enabled");

    /// The fallback paint before a stylesheet supplies a theme color.
    private static final Color DEFAULT_FEEDBACK_FILL = Color.BLACK;

    /// Marks tooltip-bearing decorations whose mouse events still activate the surrounding row.
    private static final Object BACKGROUND_MOUSE_EVENTS = new Object();

    /// Treats mouse presses, releases, and clicks on the decoration and its descendants as
    /// background input in its nearest enclosing rippler. Nested ripplers handle their own input.
    /// Hover events remain available for tooltips, and the original mouse event bubbles normally.
    public static void enableBackgroundMouseEvents(Node node) {
        node.getProperties().put(BACKGROUND_MOUSE_EVENTS, Boolean.TRUE);
    }

    /// The content supplied by the caller.
    private final Node container;

    /// The sole feedback node, excluded from preferred-size calculations.
    private final InteractionLayer interactionLayer = new InteractionLayer();

    /// Tracks visibility of this wrapper and its ancestors.
    private final ObservableBooleanValue treeVisible = JFXNodeUtils.treeVisibleProperty(this);

    /// Updates feedback when control availability or window visibility changes.
    private final InvalidationListener availabilityListener = observable -> updateVisualState();

    /// Cancels press feedback when window focus is lost.
    private final InvalidationListener windowFocusListener = observable -> updateVisualState(!isWindowFocused());

    /// Reattaches window listeners when the scene moves between windows.
    private final InvalidationListener windowListener = observable -> observeWindow();

    /// The scene whose window property is currently observed.
    private @Nullable Scene observedScene;

    /// The window whose showing and focus properties are currently observed.
    private @Nullable Window observedWindow;

    /// Whether the pointer has entered without subsequently exiting.
    private boolean pointerInside;

    /// Wraps the content and sets its `pickOnBounds` to false for background input.
    ///
    /// @param container the content to wrap
    /// @throws NullPointerException if the content is null
    public RipplerContainer(Node container) {
        this.container = Objects.requireNonNull(container);
        getStyleClass().add(DEFAULT_STYLE_CLASS);
        pseudoClassStateChanged(PRESS_FEEDBACK_ENABLED, isPressFeedbackEnabled());
        setPickOnBounds(false);
        interactionLayer.setManaged(false);
        interactionLayer.setFill(getFeedbackFill());
        container.setPickOnBounds(false);
        getChildren().setAll(interactionLayer, container);
        InvalidationListener backgroundListener = observable -> updateCornerRadii();
        backgroundProperty().addListener(backgroundListener);
        if (container instanceof Region region)
            region.backgroundProperty().addListener(backgroundListener);
        parentProperty().addListener(backgroundListener);
        updateCornerRadii();

        addEventHandler(MouseEvent.MOUSE_PRESSED, event -> {
            if (isBackgroundEvent(event) && event.getButton() == MouseButton.PRIMARY
                    && isFeedbackAvailable() && isPressFeedbackEnabled())
                interactionLayer.press();
        });
        addEventHandler(MouseEvent.MOUSE_RELEASED, event -> {
            if (isBackgroundEvent(event) && event.getButton() == MouseButton.PRIMARY)
                interactionLayer.release();
        });
        addEventHandler(MouseEvent.MOUSE_CLICKED, this::handleBackgroundClick);
        addEventHandler(MouseEvent.MOUSE_ENTERED, event -> {
            pointerInside = true;
            updateVisualState();
            if (preparation != null)
                preparation.run();
        });
        addEventHandler(MouseEvent.MOUSE_EXITED, event -> {
            pointerInside = false;
            updateVisualState();
            interactionLayer.release();
        });
        focusedProperty().addListener(observable -> updateVisualState());
        disabledProperty().addListener(availabilityListener);
        treeVisible.addListener(availabilityListener);
        sceneProperty().addListener(observable -> observeScene());
        observeScene();
    }

    /// Resolves feedback geometry, preferring a stylesheet radius, then the nearest rounded fill.
    /// A rounded ancestor is used last so hovering a transparent row still follows the row background.
    /// Margins copy that fill unless a stylesheet supplies `-jfx-feedback-insets`.
    private void updateCornerRadii() {
        @Nullable BackgroundFill surface = resolveSurface();
        double radius = feedbackRadius.get();
        if (radius >= 0)
            interactionLayer.setCornerRadii(new CornerRadii(radius));
        else
            interactionLayer.setCornerRadii(surface == null ? CornerRadii.EMPTY : surface.getRadii());
        @Nullable Insets insets = feedbackInsets.get();
        interactionLayer.setInsets(insets != null ? insets
                : surface == null ? Insets.EMPTY : surface.getInsets());
    }

    /// Returns the first background fill with rounded corners on this pane, its content, or an ancestor.
    private @Nullable BackgroundFill resolveSurface() {
        @Nullable BackgroundFill fill = roundedFill(this);
        if (fill == null && container instanceof Region region)
            fill = roundedFill(region);
        for (@Nullable Node node = getParent(); fill == null && node != null; node = node.getParent()) {
            if (node instanceof Region region)
                fill = roundedFill(region);
        }
        return fill;
    }

    /// Returns the region's first background fill when it carries non-zero corners, otherwise null.
    private static @Nullable BackgroundFill roundedFill(Region region) {
        @Nullable Background background = region.getBackground();
        if (background == null || background.getFills().isEmpty())
            return null;
        BackgroundFill fill = background.getFills().get(0);
        return fill.getRadii().equals(CornerRadii.EMPTY) ? null : fill;
    }

    /// Removes listeners from the previous scene before observing the current one.
    private void observeScene() {
        if (observedScene != null)
            observedScene.windowProperty().removeListener(windowListener);
        observedScene = getScene();
        if (observedScene != null)
            observedScene.windowProperty().addListener(windowListener);
        observeWindow();
    }

    /// Transfers showing and focus listeners to the current scene's window.
    private void observeWindow() {
        if (observedWindow != null) {
            observedWindow.showingProperty().removeListener(availabilityListener);
            observedWindow.focusedProperty().removeListener(windowFocusListener);
        }
        observedWindow = observedScene == null ? null : observedScene.getWindow();
        if (observedWindow != null) {
            observedWindow.showingProperty().addListener(availabilityListener);
            observedWindow.focusedProperty().addListener(windowFocusListener);
        }
        updateVisualState(true);
    }

    /// Returns whether an enabled wrapper and its ancestors are visible in a showing window.
    private boolean isFeedbackAvailable() {
        return !isDisabled() && treeVisible.get() && observedWindow != null && observedWindow.isShowing();
    }

    /// Returns whether the observed window currently owns keyboard focus.
    private boolean isWindowFocused() {
        return observedWindow != null && observedWindow.isFocused();
    }

    /// Supplies hover and focus states independently of whether press feedback is enabled.
    private void updateVisualState() {
        updateVisualState(false);
    }

    /// Updates hover and focus and cancels unavailable presses, preserving selection.
    private void updateVisualState(boolean cancelPress) {
        boolean available = isFeedbackAvailable();
        interactionLayer.setHovered(available && pointerInside);
        interactionLayer.setFocusActive(available && isWindowFocused() && isFocused());
        if (cancelPress || !available)
            interactionLayer.reset();
    }

    /// Lays out content using normal StackPane constraints and fills the entire pane with feedback.
    @Override
    protected void layoutChildren() {
        super.layoutChildren();
        interactionLayer.resize(getWidth(), getHeight());
        interactionLayer.relocate(0, 0);
    }

    /// Returns the original content, which remains a direct child of this wrapper.
    public Node getContainer() {
        return container;
    }

    /// The lazily allocated action handler property.
    private @Nullable ObjectProperty<@Nullable EventHandler<ActionEvent>> onAction;

    /// Returns the handler property for actions targeted at this wrapper, initially null.
    /// Primary background clicks invoke [#fire()] independently of the handler, without consuming
    /// the mouse event or waiting for animation or preparation. Descendant actions bypass this
    /// handler but follow normal event dispatch. Keyboard activation is not provided.
    public ObjectProperty<@Nullable EventHandler<ActionEvent>> onActionProperty() {
        if (onAction == null) {
            onAction = new SimpleObjectProperty<>(this, "onAction") {
                /// Updates only the property-backed action handler.
                @Override
                protected void invalidated() {
                    setEventHandler(ActionEvent.ACTION, get() == null ? null : RipplerContainer.this::handleAction);
                }
            };
        }
        return onAction;
    }

    /// Returns the handler in [#onActionProperty()], or null.
    public @Nullable EventHandler<ActionEvent> getOnAction() {
        return onAction == null ? null : onAction.get();
    }

    /// Sets [#onActionProperty()]; null clears the handler.
    public void setOnAction(@Nullable EventHandler<ActionEvent> handler) {
        if (onAction != null || handler != null)
            onActionProperty().set(handler);
    }

    /// Fires an action with this wrapper as its source and target unless disabled.
    /// Does not change visual feedback or run pending preparation.
    public void fire() {
        if (!isDisabled())
            fireEvent(new ActionEvent(this, this));
    }

    /// Returns whether the event targets the feedback layer or an opted-in decoration in this wrapper.
    private boolean isBackgroundEvent(MouseEvent event) {
        if (event.getTarget() == interactionLayer)
            return true;
        if (!(event.getTarget() instanceof Node target))
            return false;
        boolean background = false;
        for (@Nullable Node node = target; node != this; node = node.getParent()) {
            if (node == null || node instanceof RipplerContainer)
                return false;
            background |= node.hasProperties() && Boolean.TRUE.equals(node.getProperties().get(BACKGROUND_MOUSE_EVENTS));
        }
        return background;
    }

    /// Dispatches primary background actions without consuming the original mouse event.
    private void handleBackgroundClick(MouseEvent event) {
        if (isBackgroundEvent(event) && event.getButton() == MouseButton.PRIMARY && !isDisabled()) {
            fire();
        }
    }

    /// Delivers this wrapper's actions without treating descendant actions as background activation.
    private void handleAction(ActionEvent event) {
        @Nullable EventHandler<ActionEvent> handler = getOnAction();
        if (event.getTarget() == this && handler != null)
            handler.handle(event);
    }

    /// The pending one-shot hover preparation.
    private @Nullable HoverPreparation preparation;

    /// Returns the pending preparation action, or null if none is registered or it was consumed.
    public @Nullable Runnable getPrepareAction() {
        return preparation == null ? null : preparation.action;
    }

    /// Registers an action to queue once on the FX thread when hovered feedback settles.
    /// An already-hovered state is checked immediately; execution is deferred even without animation.
    /// Assigning the same action reference is a no-op; replacement or null cancels pending or queued work.
    /// The registration is cleared before invocation.
    ///
    /// Leaving before settlement postpones scheduling until another entry. Once queued, only replacement
    /// or cancellation prevents invocation. Scheduling does not wait for display presentation.
    public void setPrepareAction(@Nullable Runnable action) {
        if (action == getPrepareAction())
            return;
        preparation = action == null ? null : new HoverPreparation(action);
        interactionLayer.setOnStateSettled(preparation);
        if (preparation != null)
            preparation.run();
    }

    /// The CSS-configurable paint shared by all visual feedback states.
    private final StyleableObjectProperty<@Nullable Paint> feedbackFill = new StyleableObjectProperty<>(DEFAULT_FEEDBACK_FILL) {
        /// Returns the wrapper owning this property.
        @Override
        public Object getBean() {
            return RipplerContainer.this;
        }

        /// Returns the JavaFX property name.
        @Override
        public String getName() {
            return "feedbackFill";
        }

        /// Returns the stylesheet metadata for the feedback paint.
        @Override
        public CssMetaData<? extends Styleable, @Nullable Paint> getCssMetaData() {
            return StyleableProperties.FEEDBACK_FILL;
        }

        /// Repaints the feedback background with the new paint.
        @Override
        protected void invalidated() {
            interactionLayer.setFill(get());
        }
    };

    /// Returns the feedback paint property, initially black and styled by `-jfx-feedback-fill`.
    /// Paint transparency multiplies feedback opacity; null hides feedback without affecting input.
    public StyleableObjectProperty<@Nullable Paint> feedbackFillProperty() {
        return feedbackFill;
    }

    /// Returns the paint in [#feedbackFillProperty()], or null.
    public @Nullable Paint getFeedbackFill() {
        return feedbackFill.get();
    }

    /// Sets [#feedbackFillProperty()].
    public void setFeedbackFill(@Nullable Paint value) {
        feedbackFill.set(value);
    }

    /// The uniform feedback corner radius, styled by `-jfx-feedback-radius`.
    /// The default requests automatic resolution from surrounding backgrounds.
    private final StyleableDoubleProperty feedbackRadius = new StyleableDoubleProperty(Region.USE_COMPUTED_SIZE) {
        /// Returns the wrapper owning this property.
        @Override
        public Object getBean() {
            return RipplerContainer.this;
        }

        /// Returns the JavaFX property name.
        @Override
        public String getName() {
            return "feedbackRadius";
        }

        /// Returns the stylesheet metadata for the feedback radius.
        @Override
        public CssMetaData<? extends Styleable, Number> getCssMetaData() {
            return StyleableProperties.FEEDBACK_RADIUS;
        }

        /// Re-resolves feedback corners when a stylesheet supplies a different radius.
        @Override
        protected void invalidated() {
            updateCornerRadii();
        }
    };

    /// Returns the uniform feedback corner radius, initially [Region#USE_COMPUTED_SIZE].
    /// A non-negative value overrides background-derived corners; a negative value keeps them automatic.
    public StyleableDoubleProperty feedbackRadiusProperty() {
        return feedbackRadius;
    }

    /// Returns the explicit feedback corner radius, or a negative value when automatically derived.
    public double getFeedbackRadius() {
        return feedbackRadius.get();
    }

    /// Sets the explicit feedback corner radius; a negative value restores automatic derivation.
    public void setFeedbackRadius(double value) {
        feedbackRadius.set(value);
    }

    /// The feedback margins, styled by `-jfx-feedback-insets`.
    /// The default keeps the margins of the highlighted surface.
    private final StyleableObjectProperty<@Nullable Insets> feedbackInsets =
            new StyleableObjectProperty<>((@Nullable Insets) null) {
                /// Returns the wrapper owning this property.
                @Override
                public Object getBean() {
                    return RipplerContainer.this;
                }

                /// Returns the JavaFX property name.
                @Override
                public String getName() {
                    return "feedbackInsets";
                }

                /// Returns the stylesheet metadata for the feedback margins.
                @Override
                public CssMetaData<? extends Styleable, @Nullable Insets> getCssMetaData() {
                    return StyleableProperties.FEEDBACK_INSETS;
                }

                /// Re-resolves the feedback background when a stylesheet supplies different margins.
                @Override
                protected void invalidated() {
                    updateCornerRadii();
                }
            };

    /// Returns the feedback margin property, initially null so the surface margins are used.
    /// Supplied margins override the margins of the highlighted background fill.
    public StyleableObjectProperty<@Nullable Insets> feedbackInsetsProperty() {
        return feedbackInsets;
    }

    /// Returns the explicit feedback margins, or null when the surface margins are used.
    public @Nullable Insets getFeedbackInsets() {
        return feedbackInsets.get();
    }

    /// Sets the explicit feedback margins; null restores the margins derived from the surface.
    public void setFeedbackInsets(@Nullable Insets value) {
        feedbackInsets.set(value);
    }

    /// Whether background presses produce visual feedback.
    private final BooleanProperty pressFeedbackEnabled = new SimpleBooleanProperty(this, "pressFeedbackEnabled", true) {
        /// Updates the CSS state and clears press feedback when disabled.
        @Override
        protected void invalidated() {
            pseudoClassStateChanged(PRESS_FEEDBACK_ENABLED, get());
            if (!get()) {
                interactionLayer.reset();
            }
        }
    };

    /// Returns the press feedback switch, initially true. Disabling it clears the held press
    /// and settles selection, hover, and focus feedback, preserving normal event delivery.
    /// The default stylesheet applies a hand cursor only while this property is true.
    /// Enabling it does not replay an existing press.
    public BooleanProperty pressFeedbackEnabledProperty() {
        return pressFeedbackEnabled;
    }

    /// Returns whether press feedback is enabled.
    public boolean isPressFeedbackEnabled() {
        return pressFeedbackEnabled.get();
    }

    /// Sets [#pressFeedbackEnabledProperty()].
    public void setPressFeedbackEnabled(boolean value) {
        pressFeedbackEnabled.set(value);
    }

    /// Sets persistent selection feedback for compound controls such as tab headers.
    /// Hidden or disabled containers settle immediately; selection survives transient resets.
    final void setSelectedFeedback(boolean selected) {
        interactionLayer.setSelected(selected);
        if (!isFeedbackAvailable())
            interactionLayer.reset();
    }

    /// Clears press feedback and immediately restores the current selection, hover, and focus.
    /// Suitable for clearing transient feedback when a virtualized cell is reused.
    public void resetFeedback() {
        interactionLayer.reset();
    }

    /// Queues one-shot hover preparation.
    @NotNullByDefault
    private final class HoverPreparation implements Runnable {
        /// The registered action.
        private final Runnable action;

        /// Whether the action has been queued.
        private boolean queued;

        /// Creates a pending registration.
        private HoverPreparation(Runnable action) {
            this.action = action;
        }

        /// Queues the action when hover feedback is available and settled.
        @Override
        public void run() {
            if (!queued && pointerInside && isFeedbackAvailable() && !interactionLayer.isStateTransitioning()) {
                queued = true;
                interactionLayer.setOnStateSettled(null);
                Platform.runLater(this::prepare);
            }
        }

        /// Consumes and invokes this registration if it is still current.
        private void prepare() {
            if (preparation == this) {
                setPrepareAction(null);
                action.run();
            }
        }
    }

    /// Returns this wrapper's stylesheet metadata, including inherited region properties.
    @Override
    public @Unmodifiable List<CssMetaData<? extends Styleable, ?>> getCssMetaData() {
        return getClassCssMetaData();
    }

    /// Returns the immutable stylesheet metadata shared by all wrappers.
    public static @Unmodifiable List<CssMetaData<? extends Styleable, ?>> getClassCssMetaData() {
        return StyleableProperties.STYLEABLES;
    }

    /// Shared stylesheet metadata.
    private static final class StyleableProperties {
        /// Maps the automatic feedback corner radius to the `-jfx-feedback-radius` stylesheet property.
        /// Negative values keep the radius derived from surrounding backgrounds.
        private static final CssMetaData<RipplerContainer, Number> FEEDBACK_RADIUS =
                new CssMetaData<>("-jfx-feedback-radius", SizeConverter.getInstance(), Region.USE_COMPUTED_SIZE) {
                    /// Reports whether CSS can assign this radius property.
                    @Override
                    public boolean isSettable(RipplerContainer styleable) {
                        return !styleable.feedbackRadius.isBound();
                    }

                    /// Returns the property receiving stylesheet radius values.
                    @Override
                    public StyleableProperty<Number> getStyleableProperty(RipplerContainer styleable) {
                        return styleable.feedbackRadiusProperty();
                    }
                };

        /// Maps the feedback paint to the `-jfx-feedback-fill` stylesheet property.
        private static final CssMetaData<RipplerContainer, @Nullable Paint> FEEDBACK_FILL = new CssMetaData<>("-jfx-feedback-fill", PaintConverter.getInstance(), DEFAULT_FEEDBACK_FILL) {
            /// Reports whether CSS can assign this paint property.
            @Override
            public boolean isSettable(RipplerContainer styleable) {
                return !styleable.feedbackFill.isBound();
            }

            /// Returns the paint property receiving stylesheet values.
            @Override
            public StyleableProperty<@Nullable Paint> getStyleableProperty(RipplerContainer styleable) {
                return styleable.feedbackFillProperty();
            }
        };

        /// Maps the feedback margins to the `-jfx-feedback-insets` stylesheet property.
        private static final CssMetaData<RipplerContainer, @Nullable Insets> FEEDBACK_INSETS =
                new CssMetaData<>("-jfx-feedback-insets", InsetsConverter.getInstance(), null) {
                    /// Reports whether CSS can assign this margin property.
                    @Override
                    public boolean isSettable(RipplerContainer styleable) {
                        return !styleable.feedbackInsets.isBound();
                    }

                    /// Returns the property receiving stylesheet margins.
                    @Override
                    public StyleableProperty<@Nullable Insets> getStyleableProperty(RipplerContainer styleable) {
                        return styleable.feedbackInsetsProperty();
                    }
                };

        /// The inherited region metadata followed by the feedback geometry and paint metadata.
        private static final @Unmodifiable List<CssMetaData<? extends Styleable, ?>> STYLEABLES;

        static {
            var styleables = new ArrayList<>(StackPane.getClassCssMetaData());
            styleables.add(FEEDBACK_RADIUS);
            styleables.add(FEEDBACK_INSETS);
            styleables.add(FEEDBACK_FILL);
            STYLEABLES = List.copyOf(styleables);
        }
    }
}

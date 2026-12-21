import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/// Generates every HMCL interface style from one shared component skeleton.
///
/// Sizes cannot travel through CSS custom properties in JavaFX (a `Size` value
/// cannot be produced from a colour-style variable), so each style file carries
/// literal values and the generator is the single source of truth.
public final class StyleGen {

    private static final String TEMPLATE = """
            /*
             * SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
             * SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
             *
             * {{NAME}} interface style.
             *
             * {{SUMMARY}}
             *
             * Every HMCL interface style follows this same component skeleton, so all
             * pages keep identical content and structure. A style may change shape,
             * spacing, density, elevation, strokes, control scale and typography, but
             * never which components are shown and never colours owned by the theme.
             */

            /*******************************************************************************
             * Window chrome
             ******************************************************************************/

            .content-background,
            .gray-background {
                -fx-background-color: {{CHROME_BG}};
            }

            .jfx-tool-bar {
                -fx-min-height: {{TOOLBAR_HEIGHT}}px;
                -fx-max-height: {{TOOLBAR_HEIGHT}}px;
                -fx-pref-height: {{TOOLBAR_HEIGHT}}px;
                -fx-padding: {{TOOLBAR_PADDING}};
                -fx-border-color: {{TOOLBAR_BORDER_COLOR}};
                -fx-border-width: {{TOOLBAR_BORDER_WIDTH}};
            }

            .jfx-tool-bar .jfx-decorator-title {
                -fx-font-size: {{TITLE_SIZE}}px;
                -fx-font-weight: {{TITLE_WEIGHT}};
            }

            .jfx-tool-bar .jfx-decorator-button {
                -fx-background-radius: {{DECORATOR_BUTTON_RADIUS}};
            }

            .jfx-tool-bar-button {
                -fx-background-radius: {{TOOLBAR_BUTTON_RADIUS}};
            }

            .jfx-decorator-title {
                -fx-font-size: {{TITLE_SIZE}}px;
            }

            .jfx-decorator-drawer {
                -fx-background-color: {{DRAWER_BG}};
                -fx-background-radius: {{DRAWER_RADIUS}};
                -fx-border-color: {{DRAWER_BORDER_COLOR}};
                -fx-border-width: {{DRAWER_BORDER_WIDTH}};
            }

            /*******************************************************************************
             * Navigation
             ******************************************************************************/

            .advanced-list-box-content {
                -fx-padding: {{NAV_CONTENT_PADDING}};
                -fx-spacing: {{NAV_SPACING}};
            }

            .advanced-list-item > .rippler-container > .container {
                -fx-padding: {{NAV_PADDING}};
                -fx-background-radius: {{NAV_RADIUS}};
                -fx-background-insets: {{NAV_INSETS}};
            {{NAV_BASE}}
            }

            .advanced-list-item > .rippler-container {
                -jfx-feedback-radius: {{NAV_RADIUS}};
                -jfx-feedback-insets: {{NAV_INSETS}};
            }

            .advanced-list-item:selected > .rippler-container > .container {
                -fx-background-color: {{NAV_SELECTED_BG}};
            {{NAV_SELECTED_EXTRA}}
            }

            .advanced-list-item > .rippler-container > .container > .title {
                -fx-font-size: {{NAV_TITLE_SIZE}}px;
                -fx-font-weight: {{NAV_TITLE_WEIGHT}};
                -fx-padding: {{NAV_TITLE_PADDING}};
            }

            .advanced-list-item > .rippler-container > .container > .subtitle {
                -fx-font-size: {{NAV_SUBTITLE_SIZE}}px;
                -fx-padding: {{NAV_SUBTITLE_PADDING}};
            }

            .game-directory-list-item > .rippler-container > .two-line-list-item {
                -fx-padding: {{GAME_ITEM_PADDING}};
                -fx-background-radius: {{GAME_ITEM_RADIUS}};
                -fx-background-insets: {{GAME_ITEM_INSETS}};
            {{GAME_ITEM_BASE}}
            }

            .game-directory-list-item > .rippler-container {
                -jfx-feedback-radius: {{GAME_ITEM_RADIUS}};
                -jfx-feedback-insets: {{GAME_ITEM_INSETS}};
            }

            .game-directory-list-item:selected > .rippler-container > .two-line-list-item {
                -fx-background-color: {{GAME_ITEM_SELECTED_BG}};
            }

            .game-directory-list-item > .rippler-container > .two-line-list-item > .title {
                -fx-font-size: {{GAME_ITEM_TITLE_SIZE}}px;
            }

            .game-directory-list-item > .rippler-container > .two-line-list-item > .subtitle {
                -fx-font-size: {{GAME_ITEM_SUBTITLE_SIZE}}px;
            }

            .class-title {
                -fx-padding: {{CLASS_TITLE_PADDING}};
            }

            .class-title > VBox {
                -fx-border-color: transparent;
                -fx-border-width: 0;
            }

            .class-title Text {
                -fx-font-size: {{CLASS_TITLE_SIZE}}px;
                -fx-font-weight: {{CLASS_TITLE_WEIGHT}};
            }

            .iconed-item,
            .iconed-menu-item {
                -jfx-feedback-radius: {{MENU_RADIUS}};
                -jfx-feedback-insets: {{MENU_ITEM_INSETS}};
            }

            /*******************************************************************************
             * Cards
             ******************************************************************************/

            .card,
            .card-no-padding,
            .card-non-transparent {
                -fx-background-color: {{CARD_BG}};
                -fx-background-radius: {{CARD_RADIUS}};
                -fx-padding: {{CARD_PADDING}};
            {{CARD_BASE}}
            }

            .card-no-padding {
                -fx-padding: 0;
            }

            .card-non-transparent {
                -fx-background-color: {{CARD_STRONG_BG}};
            {{CARD_STRONG_EXTRA}}
            }

            .card-list {
                -fx-padding: {{CARD_LIST_PADDING}};
                -fx-spacing: {{CARD_LIST_SPACING}};
            }

            .installer-item-wrapper {
                -fx-background-radius: {{CARD_RADIUS}};
                -fx-padding: {{INSTALLER_PADDING}};
            }

            /*******************************************************************************
             * Option lists
             ******************************************************************************/

            .options-list {
                -fx-background-color: transparent;
            {{LIST_BASE}}
            }

            .options-list-item {
                -fx-background-color: {{ITEM_BG}};
                -fx-padding: {{ITEM_PADDING}};
                -fx-font-size: {{ITEM_FONT_SIZE}}px;
                -fx-background-radius: {{ITEM_RADIUS}};
                -fx-background-insets: {{ITEM_INSETS}};
            {{ITEM_BASE}}
            }

            .options-list-item:first {
                -fx-background-radius: {{ITEM_RADIUS_FIRST}};
            {{ITEM_FIRST_BASE}}
            }

            .options-list-item:last {
                -fx-background-radius: {{ITEM_RADIUS_LAST}};
            {{ITEM_LAST_BASE}}
            }

            .options-list-item:first:last {
                -fx-background-radius: {{ITEM_RADIUS_SINGLE}};
            {{ITEM_SINGLE_BASE}}
            }

            .options-sublist {
                -fx-background-color: {{SUBLIST_BG}};
                -fx-background-radius: {{SUBLIST_RADIUS}};
            }

            .options-sublist .options-list-item {
                -fx-background-color: {{SUBLIST_ITEM_BG}};
            {{SUBLIST_ITEM_EXTRA}}
            }

            .options-sublist-wrapper > .container {
                -fx-background-color: transparent;
                -fx-background-radius: {{SUBLIST_RADIUS}};
            }

            /*
             * The platform list skin tints a whole cell on hover, which is a square strip that
             * ignores the rounded row inside it. Options lists paint the tint on the row instead,
             * so hovering keeps the same radius and margins as the row's own background.
             */

            .options-list .list-cell:filled:hover,
            .options-list .list-cell:filled:selected {
                -fx-background-color: transparent;
            }

            .options-list .options-list-item:hover {
                -fx-background-color: {{ITEM_HOVER_BG}};
            }

            .line-component .line-component-container {
                -fx-padding: {{LINE_PADDING}};
            }

            .line-component > .rippler-container {
                -jfx-feedback-radius: {{LINE_FEEDBACK_RADIUS}};
                -jfx-feedback-insets: {{LINE_FEEDBACK_INSETS}};
            }

            .line-component .title-label {
                -fx-font-size: {{LINE_TITLE_SIZE}}px;
                -fx-font-weight: {{LINE_TITLE_WEIGHT}};
            }

            .line-component .subtitle-label {
                -fx-font-size: {{LINE_SUBTITLE_SIZE}}px;
            }

            .line-component:large-title .title-label {
                -fx-font-size: {{LINE_LARGE_TITLE_SIZE}}px;
            }

            .md-list-cell {
                -fx-border-color: {{DIVIDER_COLOR}};
                -fx-border-width: 0 0 {{DIVIDER_WIDTH}}px 0;
                -fx-padding: {{MD_CELL_PADDING}};
                -fx-background-radius: {{MD_CELL_RADIUS}};
            }

            .md-list-cell:last {
                -fx-border-width: 0;
            }

            .md-list-cell:selected {
                -fx-background-radius: {{MD_CELL_RADIUS}};
            }

            .md-list-cell > .rippler-container {
                -jfx-feedback-radius: {{MD_CELL_RADIUS}};
                -jfx-feedback-insets: {{MD_CELL_FEEDBACK_INSETS}};
            }

            /*******************************************************************************
             * Buttons
             ******************************************************************************/

            .jfx-button {
                -fx-background-radius: {{BUTTON_RADIUS}};
                -fx-font-size: {{BUTTON_FONT_SIZE}}px;
            }

            .jfx-button-raised {
                -fx-background-radius: {{BUTTON_RADIUS}};
                -fx-padding: {{RAISED_PADDING}};
            }

            .jfx-button-border {
                -fx-background-radius: {{BUTTON_RADIUS}};
                -fx-border-radius: {{BUTTON_RADIUS}};
                -fx-border-width: {{BORDER_BTN_WIDTH}};
                -fx-padding: {{BORDER_BTN_PADDING}};
            }

            .jfx-button-raised-round {
                -fx-background-radius: {{ROUND_BUTTON_RADIUS}};
            }

            .dialog-accept,
            .dialog-cancel {
                -fx-background-radius: {{BUTTON_RADIUS}};
                -fx-padding: {{DIALOG_BTN_PADDING}};
            }

            .toggle-icon4,
            .toggle-icon-tiny,
            .announcement-close-button {
                -fx-background-radius: {{ICON_BUTTON_RADIUS}};
            }

            /*
             * A transparent button has no background fill, so its ripple mask cannot derive a
             * corner from the background. Declaring the arc keeps press and hover feedback inside
             * the visible pill or rounded rectangle instead of drawing a square overlay.
             */

            .jfx-button .jfx-rippler,
            .jfx-button-raised .jfx-rippler,
            .launch-pane > .jfx-button > StackPane > .jfx-rippler {
                -jfx-rippler-mask-arc: {{BUTTON_MASK_ARC}};
            }

            .jfx-tool-bar-button .jfx-rippler,
            .jfx-tool-bar .jfx-options-burger .jfx-rippler,
            .jfx-decorator-button .jfx-rippler {
                -jfx-rippler-mask-arc: {{TOOLBAR_BUTTON_MASK_ARC}};
            }

            .toggle-icon4 .jfx-rippler,
            .toggle-icon-tiny .jfx-rippler,
            .announcement-close-button .jfx-rippler {
                -jfx-rippler-mask-arc: {{ICON_BUTTON_MASK_ARC}};
            }

            .launch-pane > .jfx-button {
                -fx-background-radius: {{LAUNCH_RADIUS}};
            }

            .launch-pane > .jfx-button.launch-button {
                -fx-background-radius: {{LAUNCH_LEFT_RADIUS}};
            }

            .launch-pane > .jfx-button.menu-button {
                -fx-background-radius: {{LAUNCH_RIGHT_RADIUS}};
            }

            .menu-container {
                -fx-padding: {{MENU_PADDING}};
                -fx-background-radius: {{MENU_RADIUS}};
            }

            .popup-menu .rippler-container {
                -jfx-feedback-radius: {{MENU_RADIUS}};
                -jfx-feedback-insets: {{MENU_ITEM_INSETS}};
            }

            .line-select-button .menu-container:selected {
                -fx-background-color: {{MENU_SELECTED_BG}};
            }

            .iconed-menu-item .iconed-item-container {
                -fx-padding: {{MENU_PADDING}};
            }

            /*******************************************************************************
             * Inputs
             ******************************************************************************/

            .jfx-text-field,
            .jfx-password-field,
            .jfx-text-area,
            .jfx-combo-box {
                -fx-background-radius: {{FIELD_RADIUS}};
                -fx-padding: {{FIELD_PADDING}};
                -fx-font-size: {{FIELD_FONT_SIZE}}px;
            {{FIELD_BASE}}
            }

            .jfx-text-field:error,
            .jfx-password-field:error,
            .jfx-text-area:error,
            .jfx-combo-box:error {
                -fx-background-radius: {{FIELD_RADIUS}};
            {{FIELD_ERROR_EXTRA}}
            }

            .jfx-combo-box .text-field {
                -fx-background-radius: {{FIELD_RADIUS}};
                -fx-padding: {{FIELD_INNER_PADDING}};
            }

            .combo-box-popup .list-view .jfx-list-cell {
                -fx-padding: {{COMBO_CELL_PADDING}};
            }

            .combo-box-popup .list-view .list-cell:hover > .jfx-rippler > StackPane,
            .combo-box-popup .list-view .list-cell:selected > .jfx-rippler > StackPane {
                -fx-background-radius: {{COMBO_CELL_RADIUS}};
            }

            .combo-box-popup .list-view .jfx-rippler {
                -jfx-rippler-mask-arc: {{COMBO_MASK_ARC}};
            }

            /*******************************************************************************
             * Selection controls
             ******************************************************************************/

            .jfx-switch {
                -jfx-size: {{SWITCH_SIZE}};
            }

            .jfx-check-box {
                -fx-font-size: {{CONTROL_FONT_SIZE}}px;
                -fx-padding: {{CHECKBOX_PADDING}};
                -fx-min-height: {{CONTROL_MIN_HEIGHT}}px;
            }

            .jfx-radio-button {
                -fx-font-size: {{CONTROL_FONT_SIZE}}px;
                -fx-padding: {{RADIO_PADDING}};
                -fx-min-height: {{CONTROL_MIN_HEIGHT}}px;
            }

            .toggle-label {
                -fx-font-size: {{CONTROL_FONT_SIZE}}px;
            }

            /*******************************************************************************
             * Progress and sliders
             ******************************************************************************/

            .jfx-progress-bar > .track,
            .jfx-progress-bar > .bar {
                -fx-background-radius: {{PROGRESS_RADIUS}};
            }

            .jfx-progress-bar {
                -fx-min-height: {{PROGRESS_THICKNESS}}px;
                -fx-pref-height: {{PROGRESS_THICKNESS}}px;
                -fx-max-height: {{PROGRESS_THICKNESS}}px;
            }

            .memory-status-bar .track {
                -fx-background-radius: {{MEMORY_RADIUS}};
            }

            .jfx-slider .track {
                -fx-background-radius: {{SLIDER_TRACK_RADIUS}};
                -fx-pref-height: {{SLIDER_TRACK_THICKNESS}}px;
            }

            .jfx-slider:vertical .track {
                -fx-background-radius: {{SLIDER_TRACK_RADIUS}};
                -fx-pref-width: {{SLIDER_TRACK_THICKNESS}}px;
            }

            .jfx-slider .colored-track {
                -fx-background-radius: {{SLIDER_COLORED_RADIUS}};
            }

            .jfx-slider .thumb,
            .jfx-slider:focused .thumb {
                -fx-background-radius: {{SLIDER_THUMB_RADIUS}};
                -fx-pref-width: {{SLIDER_THUMB_SIZE}}px;
                -fx-pref-height: {{SLIDER_THUMB_SIZE}}px;
                -fx-background-color: {{SLIDER_THUMB_BG}};
            }

            .jfx-slider .animated-thumb {
                -fx-background-radius: {{SLIDER_BUBBLE_RADIUS}};
                -fx-pref-width: {{SLIDER_BUBBLE_SIZE}}px;
                -fx-pref-height: {{SLIDER_BUBBLE_SIZE}}px;
            }

            /*******************************************************************************
             * Lists, tables and trees
             ******************************************************************************/

            .jfx-list-cell,
            .list-cell {
                -fx-background-radius: {{LIST_CELL_RADIUS}};
                -fx-padding: {{LIST_CELL_PADDING}};
            }

            .table-row-cell {
                -fx-background-radius: {{TABLE_ROW_RADIUS}};
            }

            .table-cell {
                -fx-padding: {{TABLE_CELL_PADDING}};
            }

            .table-view .column-header {
                -fx-border-width: 0 0 {{DIVIDER_WIDTH}}px 0;
                -fx-padding: {{TABLE_HEADER_PADDING}};
            }

            .table-view .column-header .label {
                -fx-font-size: {{TABLE_HEADER_SIZE}}px;
                -fx-font-weight: {{TABLE_HEADER_WEIGHT}};
            }

            .tree-cell {
                -fx-background-radius: {{TREE_CELL_RADIUS}};
                -fx-padding: {{TREE_CELL_PADDING}};
            }

            .table-view {
                -fx-background-radius: {{SURFACE_RADIUS}};
                -fx-border-radius: {{SURFACE_RADIUS}};
            }

            .tree-view {
                -fx-background-radius: {{SURFACE_RADIUS}};
                -fx-border-radius: {{SURFACE_RADIUS}};
            }

            .jfx-list-cell .jfx-rippler,
            .tree-cell .jfx-rippler,
            .table-row-cell .jfx-rippler {
                -jfx-rippler-mask-arc: {{LIST_MASK_ARC}};
            }

            /*
             * JavaFX's platform stylesheet paints hover and selection on virtualized rows with
             * higher specificity than the shared launcher rules. Re-declaring the corners here
             * keeps those tints inside the rounded row instead of showing square corners.
             */

            .list-cell:filled:hover,
            .list-cell:filled:selected,
            .list-cell:filled:selected:hover,
            .jfx-list-cell:filled:hover,
            .jfx-list-cell:filled:selected,
            .jfx-list-cell:filled:selected:hover {
                -fx-background-radius: {{LIST_CELL_RADIUS}};
            }

            .tree-cell:filled:hover,
            .tree-cell:filled:selected,
            .tree-cell:filled:selected:hover {
                -fx-background-radius: {{TREE_CELL_RADIUS}};
            }

            .table-row-cell:filled:hover,
            .table-row-cell:filled:selected,
            .table-row-cell:filled:selected:hover {
                -fx-background-radius: {{TABLE_ROW_RADIUS}};
                -fx-border-radius: {{TABLE_ROW_RADIUS}};
            }

            .context-menu .menu-item:focused {
                -fx-background-radius: {{MENU_RADIUS}};
            }

            .jfx-list-view,
            .jfx-list-view-float {
                -jfx-vertical-gap: {{LIST_GAP}}px;
            }

            .image-container {
                -jfx-corner-radius: {{IMAGE_RADIUS}};
            }

            .log-window-list-cell {
                -fx-background-radius: {{LOG_CELL_RADIUS}};
                -fx-padding: {{LOG_CELL_PADDING}};
            }

            .addon-changelog {
                -fx-background-radius: {{SURFACE_RADIUS}};
                -fx-padding: {{CODE_PADDING}};
            }

            .addon-changelog .html-code-block {
                -fx-background-radius: {{CODE_RADIUS}};
            }

            .jfx-color-picker {
                -fx-background-radius: {{BUTTON_RADIUS}};
                -fx-min-height: {{COLOR_PICKER_HEIGHT}}px;
            }

            .jfx-spinner,
            .small-spinner,
            .small-spinner-pane .jfx-spinner {
                -jfx-radius: {{SPINNER_RADIUS}};
            }

            .scroll-bar:vertical {
                -fx-pref-width: {{SCROLLBAR_THICKNESS}}px;
            }

            .scroll-bar:horizontal {
                -fx-pref-height: {{SCROLLBAR_THICKNESS}}px;
            }

            .scroll-bar > .increment-button,
            .scroll-bar > .decrement-button {
                -fx-padding: {{SCROLLBAR_BUTTON_PADDING}};
            }

            .scroll-bar:vertical > .track-background,
            .scroll-bar:horizontal > .track-background {
                -fx-background-color: {{SCROLL_TRACK_BG}};
            }

            .scroll-bar:vertical .thumb,
            .scroll-bar:horizontal .thumb {
                -fx-background-color: {{SCROLL_THUMB_BG}};
                -fx-background-radius: {{SCROLL_THUMB_RADIUS}};
                -fx-background-insets: {{SCROLL_THUMB_INSETS}};
            }

            /*******************************************************************************
             * Tabs
             ******************************************************************************/

            .tab-header-background {
                -fx-background-color: {{TAB_HEADER_BG}};
            }

            .tab-selected-line {
                -fx-background-color: {{TAB_INDICATOR_BG}};
                -fx-background-radius: {{TAB_INDICATOR_RADIUS}};
                -fx-pref-height: {{TAB_INDICATOR_HEIGHT}}px;
            }

            .tab-label {
                -fx-padding: {{TAB_PADDING}};
                -fx-font-size: {{TAB_FONT_SIZE}}px;
                -fx-font-weight: {{TAB_FONT_WEIGHT}};
            }

            .jfx-tab-pane .jfx-rippler {
                -jfx-rippler-mask-arc: {{TAB_MASK_ARC}};
            }

            /*******************************************************************************
             * Dialogs and popups
             ******************************************************************************/

            .jfx-dialog-layout {
                -fx-background-radius: {{DIALOG_RADIUS}};
                -fx-background-color: {{DIALOG_BG}};
                -fx-padding: {{DIALOG_PADDING}};
                -fx-effect: {{DIALOG_SHADOW}};
            }

            .task-executor-dialog-layout {
                -fx-background-radius: {{DIALOG_RADIUS}};
                -fx-background-color: {{DIALOG_BG}};
                -fx-effect: {{DIALOG_SHADOW}};
            }

            .jfx-layout-heading {
                -fx-padding: {{HEADING_PADDING}};
                -fx-font-size: {{HEADING_SIZE}}px;
            }

            .jfx-layout-body {
                -fx-padding: {{BODY_PADDING}};
            }

            .jfx-popup-container {
                -fx-background-radius: {{POPUP_RADIUS}};
            }

            .popup-menu-content {
                -fx-padding: {{POPUP_CONTENT_PADDING}};
            }

            .jfx-snackbar-content {
                -fx-background-radius: {{SNACKBAR_RADIUS}};
            }

            .date-picker-popup {
                -fx-background-radius: {{POPUP_RADIUS}};
                -fx-padding: {{DATE_POPUP_PADDING}};
            }

            .date-picker-popup .day-cell {
                -fx-background-radius: {{DATE_DAY_RADIUS}};
                -fx-border-radius: {{DATE_DAY_RADIUS}};
            }

            .color-palette,
            .color-palette-region {
                -fx-background-radius: {{SURFACE_RADIUS}};
            }

            .bubble {
                -fx-background-radius: {{BUBBLE_RADIUS}};
            }

            /*******************************************************************************
             * Tooltips, chips and hints
             ******************************************************************************/

            .tooltip {
                -fx-background-radius: {{TOOLTIP_RADIUS}};
                -fx-padding: {{TOOLTIP_PADDING}};
                -fx-font-size: {{TOOLTIP_FONT_SIZE}}px;
            }

            .tag {
                -fx-background-radius: {{TAG_RADIUS}};
                -fx-padding: {{TAG_PADDING}};
                -fx-font-size: {{TAG_FONT_SIZE}}px;
            }

            .hint {
                -fx-background-radius: {{HINT_RADIUS}};
                -fx-border-radius: {{HINT_RADIUS}};
                -fx-border-color: {{DIVIDER_COLOR}};
                -fx-border-width: {{HINT_BORDER}};
                -fx-padding: {{HINT_PADDING}};
            }

            .announcement {
                -fx-padding: {{ANNOUNCEMENT_PADDING}};
            }

            .code-box {
                -fx-padding: {{CODE_PADDING}};
                -fx-background-radius: {{CODE_RADIUS}};
            }

            .method-title {
                -fx-font-size: {{METHOD_TITLE_SIZE}}px;
                -fx-font-weight: {{METHOD_TITLE_WEIGHT}};
            }
            """;

    /// Values shared by every non-default style and overridden per style.
    private static Map<String, String> base() {
        Map<String, String> v = new LinkedHashMap<>();
        v.put("CHROME_BG", "-monet-surface");
        v.put("TOOLBAR_PADDING", "0 8 0 8");
        v.put("TITLE_WEIGHT", "bold");
        v.put("TOOLBAR_BORDER_COLOR", "transparent");
        v.put("TOOLBAR_BORDER_WIDTH", "0");
        v.put("DRAWER_BORDER_COLOR", "transparent");
        v.put("DRAWER_BORDER_WIDTH", "0");
        v.put("TOOLBAR_BUTTON_RADIUS", "5px");
        v.put("TOOLBAR_BUTTON_MASK_ARC", "10");
        v.put("DRAWER_BG", "-monet-surface-container-low");
        v.put("DRAWER_RADIUS", "0px");
        v.put("NAV_SPACING", "0");
        v.put("NAV_BASE", "");
        v.put("NAV_INSETS", "0");
        v.put("NAV_SELECTED_EXTRA", "");
        v.put("NAV_TITLE_SIZE", "13");
        v.put("NAV_TITLE_WEIGHT", "normal");
        v.put("NAV_SUBTITLE_SIZE", "10");
        v.put("NAV_TITLE_PADDING", "0 0 0 10");
        v.put("NAV_SUBTITLE_PADDING", "0 0 0 10");
        v.put("GAME_ITEM_TITLE_SIZE", "13");
        v.put("GAME_ITEM_SUBTITLE_SIZE", "10");
        v.put("GAME_ITEM_BASE", "");
        v.put("GAME_ITEM_INSETS", "0");
        v.put("CLASS_TITLE_SIZE", "11");
        v.put("CLASS_TITLE_WEIGHT", "bold");
        v.put("CARD_BASE", "");
        v.put("CARD_STRONG_EXTRA", "");
        v.put("INSTALLER_PADDING", "12");
        v.put("LIST_BASE", "");
        v.put("ITEM_BASE", "");
        v.put("ITEM_HOVER_BG", "transparent");
        v.put("ITEM_INSETS", "0");
        v.put("ITEM_RADIUS", "4px");
        v.put("ITEM_FIRST_BASE", "");
        v.put("ITEM_LAST_BASE", "");
        v.put("ITEM_SINGLE_BASE", "");
        v.put("SUBLIST_RADIUS", "0px");
        v.put("SUBLIST_ITEM_BG", "transparent");
        v.put("SUBLIST_ITEM_EXTRA", "");
        v.put("LINE_LARGE_TITLE_SIZE", "15");
        v.put("LINE_TITLE_SIZE", "13");
        v.put("LINE_SUBTITLE_SIZE", "11");
        v.put("LINE_TITLE_WEIGHT", "normal");
        v.put("DIVIDER_COLOR", "-monet-outline-variant");
        v.put("DIVIDER_WIDTH", "1");
        v.put("MD_CELL_PADDING", "10");
        v.put("MD_CELL_RADIUS", "4px");
        v.put("MD_CELL_FEEDBACK_INSETS", "0");
        v.put("LINE_FEEDBACK_RADIUS", "0px");
        v.put("LINE_FEEDBACK_INSETS", "0");
        v.put("MENU_SELECTED_BG", "-monet-secondary-container-transparent-50");
        v.put("MENU_ITEM_INSETS", "0");
        v.put("BORDER_BTN_WIDTH", "1px");
        v.put("BUTTON_FONT_SIZE", "14");
        v.put("BUTTON_MASK_ARC", "8");
        v.put("ICON_BUTTON_MASK_ARC", "999");
        v.put("FIELD_BASE", "");
        v.put("FIELD_ERROR_EXTRA", "");
        v.put("FIELD_FONT_SIZE", "13");
        v.put("FIELD_INNER_PADDING", "0");
        v.put("COMBO_CELL_PADDING", "6 10 6 10");
        v.put("SWITCH_SIZE", "32");
        v.put("CONTROL_FONT_SIZE", "13");
        v.put("CONTROL_MIN_HEIGHT", "24");
        v.put("CHECKBOX_PADDING", "4 0 4 0");
        v.put("RADIO_PADDING", "4 0 4 0");
        v.put("PROGRESS_THICKNESS", "4");
        v.put("SLIDER_TRACK_RADIUS", "1px");
        v.put("SLIDER_COLORED_RADIUS", "1px");
        v.put("SLIDER_TRACK_THICKNESS", "2");
        v.put("SLIDER_THUMB_SIZE", "14");
        v.put("SLIDER_THUMB_BG", "-monet-primary");
        v.put("SLIDER_BUBBLE_SIZE", "30");
        v.put("SLIDER_BUBBLE_RADIUS", "50% 50% 50% 0%");
        v.put("LIST_CELL_PADDING", "4 6 4 6");
        v.put("TABLE_ROW_RADIUS", "0px");
        v.put("TABLE_CELL_PADDING", "8 12 8 12");
        v.put("TABLE_HEADER_PADDING", "8 12 8 12");
        v.put("TABLE_HEADER_SIZE", "13");
        v.put("TABLE_HEADER_WEIGHT", "bold");
        v.put("SURFACE_RADIUS", "6px");
        v.put("TREE_CELL_RADIUS", "4px");
        v.put("TREE_CELL_PADDING", "6 8 6 8");
        v.put("LIST_MASK_ARC", "0");
        v.put("LIST_GAP", "10");
        v.put("IMAGE_RADIUS", "6");
        v.put("LOG_CELL_RADIUS", "0px");
        v.put("LOG_CELL_PADDING", "4 6 4 6");
        v.put("SPINNER_RADIUS", "9");
        v.put("COLOR_PICKER_HEIGHT", "36");
        v.put("SCROLL_TRACK_BG", "transparent");
        v.put("SCROLL_THUMB_BG", "-monet-outline-variant");
        v.put("SCROLL_THUMB_RADIUS", "999px");
        v.put("SCROLL_THUMB_INSETS", "2");
        v.put("SCROLLBAR_THICKNESS", "14");
        v.put("SCROLLBAR_BUTTON_PADDING", "5 2 5 2");
        v.put("TAB_HEADER_BG", "transparent");
        v.put("TAB_INDICATOR_BG", "-monet-primary");
        v.put("TAB_INDICATOR_RADIUS", "0px");
        v.put("TAB_INDICATOR_HEIGHT", "2");
        v.put("TAB_PADDING", "10 17 10 17");
        v.put("TAB_FONT_SIZE", "14");
        v.put("TAB_FONT_WEIGHT", "normal");
        v.put("TAB_MASK_ARC", "0");
        v.put("COMBO_CELL_RADIUS", "0");
        v.put("COMBO_MASK_ARC", "0");
        v.put("DIALOG_SHADOW", "null");
        v.put("HEADING_PADDING", "0 0 12 0");
        v.put("HEADING_SIZE", "20");
        v.put("BODY_PADDING", "0 0 8 0");
        v.put("POPUP_CONTENT_PADDING", "6 0 6 0");
        v.put("DATE_POPUP_PADDING", "5");
        v.put("DATE_DAY_RADIUS", "20px");
        v.put("BUBBLE_RADIUS", "8px");
        v.put("TOOLTIP_PADDING", "6 10 6 10");
        v.put("TOOLTIP_FONT_SIZE", "12");
        v.put("TAG_PADDING", "2 8 2 8");
        v.put("TAG_FONT_SIZE", "11");
        v.put("HINT_BORDER", "1px");
        v.put("HINT_PADDING", "10");
        v.put("ANNOUNCEMENT_PADDING", "16");
        v.put("CODE_PADDING", "10");
        v.put("CODE_RADIUS", "6px");
        v.put("METHOD_TITLE_SIZE", "15");
        v.put("METHOD_TITLE_WEIGHT", "bold");
        return v;
    }

    /// Builds one style configuration on top of [#base()].
    private static Map<String, String> style(String name, String summary, String... overrides) {
        Map<String, String> v = base();
        v.put("NAME", name);
        v.put("SUMMARY", summary);
        if (overrides.length % 2 != 0)
            throw new IllegalArgumentException("unpaired override for " + name);
        for (int i = 0; i < overrides.length; i += 2)
            v.put(overrides[i], overrides[i + 1]);
        return v;
    }

    private static final Map<String, Map<String, String>> STYLES = new LinkedHashMap<>();

    static {
        STYLES.put("aurora", style("Aurora",
                "A soft, layered interface with large rounded surfaces, hairline borders and calm elevation.",
                "CHROME_BG", "-monet-surface-container-low",
                "DRAWER_BG", "-monet-surface-container-low-transparent-80",
                "TOOLBAR_HEIGHT", "48", "TITLE_SIZE", "15",
                "DECORATOR_BUTTON_RADIUS", "999px",
                "TOOLBAR_BUTTON_RADIUS", "999px", "TOOLBAR_BUTTON_MASK_ARC", "999",
                "NAV_CONTENT_PADDING", "14 8 12 8", "NAV_SPACING", "2",
                "NAV_PADDING", "9 12 9 12", "NAV_RADIUS", "14px",
                "NAV_INSETS", "1 0 1 0",
                "NAV_BASE", "",
                "NAV_SELECTED_BG", "-monet-secondary-container-transparent-80",
                "NAV_TITLE_PADDING", "0 0 0 8", "NAV_SUBTITLE_PADDING", "0 0 0 8",
                "NAV_TITLE_WEIGHT", "bold", "CLASS_TITLE_WEIGHT", "bold",
                "GAME_ITEM_PADDING", "8 8 8 12", "GAME_ITEM_RADIUS", "14px",
                "GAME_ITEM_INSETS", "1 4 1 4",
                "GAME_ITEM_BASE", "",
                "GAME_ITEM_SELECTED_BG", "-monet-secondary-container-transparent-80",
                "CLASS_TITLE_PADDING", "12 16 6 16", "CLASS_TITLE_SIZE", "11",
                "CARD_BG", "-monet-surface-container-low-transparent-80",
                "CARD_RADIUS", "20px", "CARD_PADDING", "8px",
                "CARD_BASE", """
                        -fx-border-color: -monet-outline-variant;
                            -fx-border-width: 0.5px;
                            -fx-border-radius: 20px;
                            -fx-effect: dropshadow(gaussian, rgba(0, 0, 0, 0.18), 18, 0.08, 0, 6);""",
                "CARD_STRONG_BG", "-monet-surface-container-high",
                "INSTALLER_PADDING", "14",
                "CARD_LIST_PADDING", "14", "CARD_LIST_SPACING", "14",
                "LIST_BASE", "    -fx-effect: dropshadow(gaussian, rgba(0, 0, 0, 0.16), 20, 0.1, 0, 8);",
                "ITEM_BG", "-monet-surface-container-low-transparent-80",
                "ITEM_HOVER_BG", "-monet-secondary-container-transparent-50",
                "ITEM_PADDING", "12 16 12 16", "ITEM_FONT_SIZE", "13",
                "ITEM_BASE", """
                        -fx-border-color: -monet-outline-variant;
                            -fx-border-width: 0.5px 0 0 0;""",
                "ITEM_INSETS", "0 1 0 1",
                "ITEM_RADIUS_FIRST", "20px 20px 0 0", "ITEM_RADIUS_LAST", "0 0 20px 20px",
                "ITEM_RADIUS_SINGLE", "20px", "ITEM_RADIUS", "0px",
                "LINE_FEEDBACK_RADIUS", "0px", "LINE_FEEDBACK_INSETS", "0 1 0 1",
                "ITEM_FIRST_BASE", """
                        -fx-border-width: 0.5px;
                            -fx-border-radius: 20px 20px 0 0;
                            -fx-background-insets: 0;""",
                "ITEM_LAST_BASE", """
                        -fx-border-width: 0.5px;
                            -fx-border-radius: 0 0 20px 20px;
                            -fx-background-insets: 0;""",
                "ITEM_SINGLE_BASE", """
                        -fx-border-width: 0.5px;
                            -fx-border-radius: 20px;
                            -fx-background-insets: 0;""",
                "SUBLIST_BG", "-monet-surface-container", "SUBLIST_RADIUS", "16px",
                "DIVIDER_WIDTH", "0.5",
                "LINE_PADDING", "12 16 12 16", "LINE_LARGE_TITLE_SIZE", "15",
                "LINE_TITLE_SIZE", "13", "LINE_TITLE_WEIGHT", "bold",
                "BUTTON_RADIUS", "999px", "RAISED_PADDING", "8 18 8 18",
                "BUTTON_FONT_SIZE", "14",
                "BORDER_BTN_WIDTH", "1px", "BORDER_BTN_PADDING", "8 16 8 16",
                "ROUND_BUTTON_RADIUS", "999px", "DIALOG_BTN_PADDING", "8 18 8 18",
                "ICON_BUTTON_RADIUS", "999px",
                "LAUNCH_RADIUS", "20px", "LAUNCH_LEFT_RADIUS", "20px 0 0 20px",
                "LAUNCH_RIGHT_RADIUS", "0 20px 20px 0",
                "MENU_PADDING", "10 14 10 14", "MENU_RADIUS", "14px",
                "FIELD_RADIUS", "14px", "FIELD_PADDING", "10", "FIELD_INNER_PADDING", "4",
                "SWITCH_SIZE", "34", "CHECKBOX_PADDING", "6 0 6 0", "RADIO_PADDING", "6 0 6 0",
                "PROGRESS_RADIUS", "999px", "PROGRESS_THICKNESS", "6", "MEMORY_RADIUS", "999px",
                "SLIDER_THUMB_RADIUS", "999px", "SLIDER_THUMB_SIZE", "16",
                "SLIDER_TRACK_RADIUS", "3px", "SLIDER_COLORED_RADIUS", "3px",
                "SLIDER_TRACK_THICKNESS", "6", "SLIDER_BUBBLE_SIZE", "34",
                "LIST_CELL_RADIUS", "14px", "LIST_CELL_PADDING", "6 8 6 8",
                "TABLE_ROW_RADIUS", "10px", "TABLE_CELL_PADDING", "9 14 9 14",
                "TREE_CELL_RADIUS", "10px", "TREE_CELL_PADDING", "7 10 7 10",
                "SCROLL_THUMB_INSETS", "3",
                "SCROLLBAR_THICKNESS", "12", "SCROLLBAR_BUTTON_PADDING", "0",
                "LIST_MASK_ARC", "28", "LIST_GAP", "10", "IMAGE_RADIUS", "12",
                "LOG_CELL_RADIUS", "10px", "LOG_CELL_PADDING", "6 10 6 10",
                "SPINNER_RADIUS", "10",
                "DATE_POPUP_PADDING", "12", "DATE_DAY_RADIUS", "999px",
                "TAB_INDICATOR_RADIUS", "999px", "TAB_INDICATOR_HEIGHT", "3",
                "TAB_PADDING", "10 20 10 20", "TAB_FONT_SIZE", "14",
                "TAB_MASK_ARC", "16",
                "DIALOG_RADIUS", "20px", "DIALOG_BG", "-monet-surface-container-high",
                "DIALOG_PADDING", "24px 24px 16px 24px",
                "DIALOG_SHADOW", "dropshadow(gaussian, rgba(0, 0, 0, 0.24), 28, 0.12, 0, 12)",
                "POPUP_RADIUS", "20px", "SNACKBAR_RADIUS", "20px", "BUBBLE_RADIUS", "14px",
                "TOOLTIP_RADIUS", "8px", "TAG_RADIUS", "999px",
                "HINT_RADIUS", "14px", "HINT_BORDER", "0.5px",
                "ANNOUNCEMENT_PADDING", "18", "CODE_PADDING", "12", "METHOD_TITLE_SIZE", "15",
                "HEADING_SIZE", "22", "TOOLTIP_FONT_SIZE", "12", "TABLE_HEADER_WEIGHT", "bold"));

        STYLES.put("material3", style("Material 3",
                "Google Material 3: extra-large tonal surfaces, pill controls and borderless grouped lists.",
                "CHROME_BG", "-monet-surface",
                "DRAWER_BG", "-monet-surface-container-low",
                "TOOLBAR_HEIGHT", "56", "TITLE_SIZE", "16",
                "DECORATOR_BUTTON_RADIUS", "999px",
                "TOOLBAR_BUTTON_RADIUS", "999px", "TOOLBAR_BUTTON_MASK_ARC", "999",
                "NAV_CONTENT_PADDING", "12 12 12 12", "NAV_SPACING", "0",
                "NAV_PADDING", "12 16 12 16", "NAV_RADIUS", "999px",
                "NAV_INSETS", "2 0 2 0",
                "NAV_BASE", "",
                "NAV_SELECTED_BG", "-monet-secondary-container",
                "NAV_TITLE_PADDING", "0 0 0 12", "NAV_SUBTITLE_PADDING", "0 0 0 12",
                "NAV_TITLE_WEIGHT", "bold", "CLASS_TITLE_WEIGHT", "bold",
                "GAME_ITEM_PADDING", "12 12 12 16", "GAME_ITEM_RADIUS", "999px",
                "GAME_ITEM_INSETS", "2 4 2 4",
                "GAME_ITEM_BASE", "",
                "GAME_ITEM_SELECTED_BG", "-monet-secondary-container",
                "CLASS_TITLE_PADDING", "16 20 8 20", "CLASS_TITLE_SIZE", "11",
                "CARD_BG", "-monet-surface-container-low",
                "CARD_RADIUS", "28px", "CARD_PADDING", "16px",
                "CARD_BASE", "    -fx-effect: dropshadow(gaussian, rgba(0, 0, 0, 0.12), 6, 0.02, 0, 2);",
                "CARD_STRONG_BG", "-monet-surface-container",
                "INSTALLER_PADDING", "16",
                "CARD_LIST_PADDING", "16", "CARD_LIST_SPACING", "16",
                "LIST_BASE", "",
                "ITEM_BG", "-monet-surface-container-lowest",
                "ITEM_HOVER_BG", "-monet-surface-container-high",
                "ITEM_PADDING", "16 16 16 16", "ITEM_FONT_SIZE", "13",
                "ITEM_BASE", "",
                "ITEM_INSETS", "0", "ITEM_RADIUS", "0px",
                "ITEM_RADIUS_FIRST", "28px 28px 0 0", "ITEM_RADIUS_LAST", "0 0 28px 28px",
                "ITEM_RADIUS_SINGLE", "28px",
                "ITEM_FIRST_BASE", "",
                "ITEM_LAST_BASE", "",
                "ITEM_SINGLE_BASE", "",
                "SUBLIST_BG", "-monet-surface-container-low", "SUBLIST_RADIUS", "24px",
                "DIVIDER_WIDTH", "0",
                "LINE_PADDING", "16 16 16 16", "LINE_LARGE_TITLE_SIZE", "16",
                "LINE_TITLE_SIZE", "14", "LINE_TITLE_WEIGHT", "bold",
                "METHOD_TITLE_WEIGHT", "bold",
                "BUTTON_RADIUS", "999px", "RAISED_PADDING", "10 24 10 24",
                "BUTTON_FONT_SIZE", "14",
                "BORDER_BTN_WIDTH", "1px", "BORDER_BTN_PADDING", "10 24 10 24",
                "ROUND_BUTTON_RADIUS", "999px", "DIALOG_BTN_PADDING", "10 20 10 20",
                "ICON_BUTTON_RADIUS", "999px",
                "LAUNCH_RADIUS", "999px", "LAUNCH_LEFT_RADIUS", "999px 0 0 999px",
                "LAUNCH_RIGHT_RADIUS", "0 999px 999px 0",
                "MENU_PADDING", "10 16 10 16", "MENU_RADIUS", "999px",
                "FIELD_RADIUS", "8px", "FIELD_PADDING", "12 12 12 12", "FIELD_INNER_PADDING", "2",
                "FIELD_BASE", """
                        -fx-border-color: -monet-outline;
                            -fx-border-width: 0 0 1px 0;
                            -fx-border-radius: 8px 8px 0 0;""",
                "SWITCH_SIZE", "32", "CHECKBOX_PADDING", "8 0 8 0", "RADIO_PADDING", "8 0 8 0",
                "PROGRESS_RADIUS", "999px", "PROGRESS_THICKNESS", "4", "MEMORY_RADIUS", "999px",
                "SLIDER_THUMB_RADIUS", "999px", "SLIDER_THUMB_SIZE", "16",
                "SLIDER_TRACK_RADIUS", "2px", "SLIDER_COLORED_RADIUS", "2px",
                "SLIDER_TRACK_THICKNESS", "4", "SLIDER_BUBBLE_SIZE", "32",
                "LIST_CELL_RADIUS", "0px", "LIST_CELL_PADDING", "6 8 6 8",
                "TABLE_ROW_RADIUS", "0px", "TABLE_CELL_PADDING", "10 16 10 16",
                "TABLE_HEADER_SIZE", "12", "TABLE_HEADER_PADDING", "12 16 12 16",
                "TREE_CELL_RADIUS", "999px", "TREE_CELL_PADDING", "8 12 8 12",
                "SCROLL_THUMB_INSETS", "2",
                "SCROLLBAR_THICKNESS", "12", "SCROLLBAR_BUTTON_PADDING", "0",
                "LIST_MASK_ARC", "28", "LIST_GAP", "0", "IMAGE_RADIUS", "16",
                "LOG_CELL_RADIUS", "0px", "LOG_CELL_PADDING", "6 10 6 10",
                "SPINNER_RADIUS", "9",
                "DATE_POPUP_PADDING", "12", "DATE_DAY_RADIUS", "999px",
                "TAB_INDICATOR_RADIUS", "3px 3px 0 0", "TAB_INDICATOR_HEIGHT", "3",
                "TAB_PADDING", "10 24 10 24", "TAB_FONT_SIZE", "14",
                "TAB_FONT_WEIGHT", "bold", "TAB_MASK_ARC", "999",
                "MD_CELL_RADIUS", "0px", "SURFACE_RADIUS", "28px", "CODE_RADIUS", "16px",
                "ITEM_RADIUS", "0px", "COMBO_CELL_RADIUS", "999px", "COMBO_MASK_ARC", "999",
                "DIALOG_RADIUS", "28px", "DIALOG_BG", "-monet-surface-container-high",
                "DIALOG_PADDING", "24px 24px 20px 24px",
                "DIALOG_SHADOW", "dropshadow(gaussian, rgba(0, 0, 0, 0.15), 30, 0.1, 0, 10)",
                "POPUP_RADIUS", "16px", "SNACKBAR_RADIUS", "8px", "BUBBLE_RADIUS", "16px",
                "TOOLTIP_RADIUS", "4px", "TAG_RADIUS", "8px",
                "HINT_RADIUS", "16px", "HINT_BORDER", "0px",
                "ANNOUNCEMENT_PADDING", "20", "CODE_PADDING", "14", "METHOD_TITLE_SIZE", "16",
                "HEADING_SIZE", "24", "TOOLTIP_FONT_SIZE", "12", "TABLE_HEADER_WEIGHT", "bold"));

        STYLES.put("miuix", style("MIUIX",
                "Xiaomi MIUI/HyperOS: every row is its own rounded block above a soft grouped surface.",
                "CHROME_BG", "-monet-surface-container-lowest",
                "DRAWER_BG", "-monet-surface-container-low",
                "TOOLBAR_HEIGHT", "52", "TITLE_SIZE", "15",
                "DECORATOR_BUTTON_RADIUS", "999px",
                "TOOLBAR_BUTTON_RADIUS", "999px", "TOOLBAR_BUTTON_MASK_ARC", "999",
                "NAV_CONTENT_PADDING", "12 8 12 8", "NAV_SPACING", "4",
                "NAV_PADDING", "10 14 10 14", "NAV_RADIUS", "16px",
                "NAV_INSETS", "0 4 0 4",
                "NAV_BASE", "",
                "NAV_SELECTED_BG", "-monet-secondary-container",
                "NAV_TITLE_PADDING", "0 0 0 10", "NAV_SUBTITLE_PADDING", "0 0 0 10",
                "NAV_TITLE_WEIGHT", "bold", "CLASS_TITLE_WEIGHT", "bold",
                "GAME_ITEM_PADDING", "10 12 10 14", "GAME_ITEM_RADIUS", "16px",
                "GAME_ITEM_INSETS", "0 4 0 4",
                "GAME_ITEM_BASE", "",
                "GAME_ITEM_SELECTED_BG", "-monet-secondary-container-transparent-80",
                "CLASS_TITLE_PADDING", "16 20 6 20", "CLASS_TITLE_SIZE", "11",
                "CARD_BG", "-monet-surface",
                "CARD_RADIUS", "16px", "CARD_PADDING", "12px",
                "CARD_BASE", "    -fx-effect: dropshadow(gaussian, rgba(0, 0, 0, 0.10), 10, 0.03, 0, 3);",
                "CARD_STRONG_BG", "-monet-surface-container",
                "INSTALLER_PADDING", "12",
                "CARD_LIST_PADDING", "12", "CARD_LIST_SPACING", "14",
                "LIST_BASE", "",
                "ITEM_BG", "-monet-surface",
                "ITEM_HOVER_BG", "-monet-surface-container-high",
                "ITEM_PADDING", "12 16 12 16", "ITEM_FONT_SIZE", "13",
                "ITEM_BASE", "",
                "ITEM_INSETS", "4 8 4 8", "ITEM_RADIUS", "16px",
                "LINE_FEEDBACK_RADIUS", "16px", "LINE_FEEDBACK_INSETS", "4 8 4 8",
                "ITEM_RADIUS_FIRST", "16px", "ITEM_RADIUS_LAST", "16px",
                "ITEM_RADIUS_SINGLE", "16px",
                "ITEM_FIRST_BASE", "",
                "ITEM_LAST_BASE", "",
                "ITEM_SINGLE_BASE", "",
                "SUBLIST_BG", "-monet-surface-container-low", "SUBLIST_RADIUS", "14px",
                "DIVIDER_WIDTH", "0",
                "LINE_PADDING", "14 18 14 18", "LINE_LARGE_TITLE_SIZE", "15",
                "LINE_TITLE_SIZE", "14", "LINE_TITLE_WEIGHT", "bold",
                "BUTTON_RADIUS", "999px", "RAISED_PADDING", "9 20 9 20",
                "BUTTON_FONT_SIZE", "14",
                "BORDER_BTN_WIDTH", "1px", "BORDER_BTN_PADDING", "9 18 9 18",
                "ROUND_BUTTON_RADIUS", "999px", "DIALOG_BTN_PADDING", "9 18 9 18",
                "ICON_BUTTON_RADIUS", "999px",
                "LAUNCH_RADIUS", "16px", "LAUNCH_LEFT_RADIUS", "16px 0 0 16px",
                "LAUNCH_RIGHT_RADIUS", "0 16px 16px 0",
                "MENU_PADDING", "10 14 10 14", "MENU_RADIUS", "14px",
                "FIELD_RADIUS", "12px", "FIELD_PADDING", "10 12 10 12", "FIELD_INNER_PADDING", "2",
                "SWITCH_SIZE", "30", "CHECKBOX_PADDING", "6 0 6 0", "RADIO_PADDING", "6 0 6 0",
                "PROGRESS_RADIUS", "999px", "PROGRESS_THICKNESS", "5", "MEMORY_RADIUS", "999px",
                "SLIDER_THUMB_RADIUS", "999px", "SLIDER_THUMB_SIZE", "16",
                "SLIDER_TRACK_RADIUS", "3px", "SLIDER_COLORED_RADIUS", "3px",
                "SLIDER_TRACK_THICKNESS", "6", "SLIDER_BUBBLE_SIZE", "32",
                "LIST_CELL_RADIUS", "14px", "LIST_CELL_PADDING", "6 8 6 8",
                "TABLE_ROW_RADIUS", "12px", "TABLE_CELL_PADDING", "10 14 10 14",
                "TREE_CELL_RADIUS", "12px", "TREE_CELL_PADDING", "7 10 7 10",
                "SCROLL_THUMB_INSETS", "2",
                "SCROLLBAR_THICKNESS", "12", "SCROLLBAR_BUTTON_PADDING", "0",
                "LIST_MASK_ARC", "32", "LIST_GAP", "4", "IMAGE_RADIUS", "14",
                "LOG_CELL_RADIUS", "14px", "LOG_CELL_PADDING", "6 10 6 10",
                "SPINNER_RADIUS", "9",
                "DATE_POPUP_PADDING", "8", "DATE_DAY_RADIUS", "999px",
                "TAB_INDICATOR_RADIUS", "999px", "TAB_INDICATOR_HEIGHT", "3",
                "TAB_PADDING", "10 18 10 18", "TAB_FONT_SIZE", "14",
                "TAB_FONT_WEIGHT", "bold", "TAB_MASK_ARC", "999",
                "COMBO_CELL_RADIUS", "14px", "COMBO_MASK_ARC", "28",
                "MD_CELL_RADIUS", "14px", "SURFACE_RADIUS", "16px", "CODE_RADIUS", "12px",
                "TABLE_HEADER_SIZE", "12", "TABLE_HEADER_PADDING", "10 14 10 14",
                "DIALOG_RADIUS", "20px", "DIALOG_BG", "-monet-surface-container-high",
                "DIALOG_PADDING", "20px 20px 16px 20px",
                "DIALOG_SHADOW", "dropshadow(gaussian, rgba(0, 0, 0, 0.18), 22, 0.08, 0, 8)",
                "POPUP_RADIUS", "16px", "SNACKBAR_RADIUS", "999px", "BUBBLE_RADIUS", "16px",
                "TOOLTIP_RADIUS", "8px", "TAG_RADIUS", "999px",
                "HINT_RADIUS", "14px", "HINT_BORDER", "0px",
                "ANNOUNCEMENT_PADDING", "16", "CODE_PADDING", "12", "METHOD_TITLE_SIZE", "15",
                "HEADING_SIZE", "20", "TOOLTIP_FONT_SIZE", "12", "TABLE_HEADER_WEIGHT", "bold"));

        STYLES.put("fluent", style("Fluent",
                "Microsoft Fluent: small corner radii, crisp strokes, compact density and a selection accent bar.",
                "CHROME_BG", "-monet-surface",
                "DRAWER_BG", "-monet-surface-container-low",
                "TOOLBAR_HEIGHT", "48", "TITLE_SIZE", "14",
                "DECORATOR_BUTTON_RADIUS", "4px",
                "TOOLBAR_BUTTON_RADIUS", "4px", "TOOLBAR_BUTTON_MASK_ARC", "8",
                "NAV_CONTENT_PADDING", "8 6 8 6", "NAV_SPACING", "1",
                "NAV_PADDING", "8 12 8 12", "NAV_RADIUS", "4px",
                "NAV_INSETS", "0",
                "NAV_BASE", "",
                "NAV_SELECTED_BG", "-monet-secondary-container-transparent-80",
                "NAV_SELECTED_EXTRA", """
                        -fx-border-color: -monet-primary;
                            -fx-border-width: 0 0 0 3px;
                            -fx-border-radius: 4px;""",
                "NAV_TITLE_PADDING", "0 0 0 8", "NAV_SUBTITLE_PADDING", "0 0 0 8",
                "NAV_TITLE_WEIGHT", "normal", "CLASS_TITLE_WEIGHT", "normal",
                "TOOLBAR_BORDER_COLOR", "-monet-outline-variant", "TOOLBAR_BORDER_WIDTH", "0 0 1px 0",
                "GAME_ITEM_PADDING", "7 8 7 10", "GAME_ITEM_RADIUS", "4px",
                "GAME_ITEM_INSETS", "0 4 0 4",
                "GAME_ITEM_BASE", "",
                "GAME_ITEM_SELECTED_BG", "-monet-secondary-container-transparent-50",
                "CLASS_TITLE_PADDING", "10 16 4 16", "CLASS_TITLE_SIZE", "11",
                "CARD_BG", "-monet-surface-container-low",
                "CARD_RADIUS", "8px", "CARD_PADDING", "10px",
                "CARD_BASE", """
                        -fx-border-color: -monet-outline-variant;
                            -fx-border-width: 1px;
                            -fx-border-radius: 8px;
                            -fx-effect: dropshadow(gaussian, rgba(0, 0, 0, 0.10), 8, 0.02, 0, 2);""",
                "CARD_STRONG_BG", "-monet-surface-container",
                "INSTALLER_PADDING", "10",
                "CARD_LIST_PADDING", "10", "CARD_LIST_SPACING", "10",
                "LIST_BASE", "",
                "ITEM_BG", "-monet-surface",
                "ITEM_HOVER_BG", "-monet-surface-container-high",
                "ITEM_PADDING", "8 14 8 14", "ITEM_FONT_SIZE", "12",
                "ITEM_BASE", """
                        -fx-border-color: -monet-outline-variant;
                            -fx-border-width: 0 0 1px 0;""",
                "ITEM_INSETS", "0", "ITEM_RADIUS", "0px",
                "ITEM_RADIUS_FIRST", "6px 6px 0 0", "ITEM_RADIUS_LAST", "0 0 6px 6px",
                "ITEM_RADIUS_SINGLE", "6px",
                "ITEM_FIRST_BASE", "",
                "ITEM_LAST_BASE", "    -fx-border-width: 0;",
                "ITEM_SINGLE_BASE", "    -fx-border-width: 0;",
                "SUBLIST_BG", "-monet-surface-container-low", "SUBLIST_RADIUS", "6px",
                "DIVIDER_WIDTH", "1",
                "LINE_PADDING", "9 14 9 14", "LINE_LARGE_TITLE_SIZE", "14",
                "LINE_TITLE_SIZE", "13", "LINE_TITLE_WEIGHT", "normal",
                "METHOD_TITLE_WEIGHT", "bold",
                "BUTTON_RADIUS", "4px", "RAISED_PADDING", "6 16 6 16",
                "BUTTON_FONT_SIZE", "13",
                "BORDER_BTN_WIDTH", "1px", "BORDER_BTN_PADDING", "6 14 6 14",
                "ROUND_BUTTON_RADIUS", "999px", "DIALOG_BTN_PADDING", "6 16 6 16",
                "ICON_BUTTON_RADIUS", "4px",
                "LAUNCH_RADIUS", "6px", "LAUNCH_LEFT_RADIUS", "6px 0 0 6px",
                "LAUNCH_RIGHT_RADIUS", "0 6px 6px 0",
                "MENU_PADDING", "8 12 8 12", "MENU_RADIUS", "4px",
                "FIELD_RADIUS", "4px", "FIELD_PADDING", "8 10 8 10", "FIELD_INNER_PADDING", "2",
                "FIELD_BASE", """
                        -fx-border-color: -monet-outline;
                            -fx-border-width: 0 0 1px 0;
                            -fx-border-radius: 4px;""",
                "SWITCH_SIZE", "30", "CHECKBOX_PADDING", "4 0 4 0", "RADIO_PADDING", "4 0 4 0",
                "PROGRESS_RADIUS", "0px", "PROGRESS_THICKNESS", "4", "MEMORY_RADIUS", "0px",
                "SLIDER_THUMB_RADIUS", "999px", "SLIDER_THUMB_SIZE", "12",
                "SLIDER_TRACK_RADIUS", "0px", "SLIDER_COLORED_RADIUS", "0px",
                "SLIDER_TRACK_THICKNESS", "4", "SLIDER_BUBBLE_SIZE", "28",
                "SLIDER_BUBBLE_RADIUS", "4px",
                "LIST_CELL_RADIUS", "4px", "LIST_CELL_PADDING", "4 6 4 6",
                "TABLE_ROW_RADIUS", "0px", "TABLE_CELL_PADDING", "7 12 7 12",
                "TABLE_HEADER_SIZE", "13", "TABLE_HEADER_PADDING", "7 12 7 12",
                "TREE_CELL_RADIUS", "4px", "TREE_CELL_PADDING", "5 8 5 8",
                "SCROLL_THUMB_INSETS", "3",
                "SCROLLBAR_THICKNESS", "12", "SCROLLBAR_BUTTON_PADDING", "0",
                "LIST_MASK_ARC", "8", "LIST_GAP", "0", "IMAGE_RADIUS", "4",
                "LOG_CELL_RADIUS", "2px", "LOG_CELL_PADDING", "3 6 3 6",
                "SPINNER_RADIUS", "9",
                "DATE_POPUP_PADDING", "6", "DATE_DAY_RADIUS", "4px",
                "TAB_INDICATOR_RADIUS", "0px", "TAB_INDICATOR_HEIGHT", "2",
                "TAB_PADDING", "8 14 8 14", "TAB_FONT_SIZE", "13",
                "TAB_MASK_ARC", "8",
                "COMBO_CELL_RADIUS", "4px",
                "COMBO_MASK_ARC", "8", "MD_CELL_RADIUS", "4px", "SURFACE_RADIUS", "8px",
                "CODE_RADIUS", "4px",
                "DIALOG_RADIUS", "8px", "DIALOG_BG", "-monet-surface-container-high",
                "DIALOG_PADDING", "18px 18px 14px 18px",
                "DIALOG_SHADOW", "dropshadow(gaussian, rgba(0, 0, 0, 0.175), 12, 0.04, 0, 3)",
                "POPUP_RADIUS", "8px", "SNACKBAR_RADIUS", "4px", "BUBBLE_RADIUS", "6px",
                "TOOLTIP_RADIUS", "4px", "TAG_RADIUS", "4px",
                "HINT_RADIUS", "4px", "HINT_BORDER", "1px",
                "ANNOUNCEMENT_PADDING", "14", "CODE_PADDING", "9", "METHOD_TITLE_SIZE", "14",
                "HEADING_SIZE", "19", "TOOLTIP_FONT_SIZE", "11", "TABLE_HEADER_WEIGHT", "bold"));

        STYLES.put("cupertino", style("Cupertino",
                "Apple iOS and macOS: inset grouped lists on a soft page, hairline separators and no drop shadows.",
                "CHROME_BG", "-monet-surface-container-lowest",
                "DRAWER_BG", "-monet-surface-container-lowest",
                "TOOLBAR_HEIGHT", "52", "TITLE_SIZE", "16",
                "DECORATOR_BUTTON_RADIUS", "999px",
                "TOOLBAR_BUTTON_RADIUS", "999px", "TOOLBAR_BUTTON_MASK_ARC", "999",
                "NAV_CONTENT_PADDING", "10 8 10 8", "NAV_SPACING", "2",
                "NAV_PADDING", "10 12 10 12", "NAV_RADIUS", "10px",
                "NAV_INSETS", "0 4 0 4",
                "NAV_BASE", "",
                "NAV_SELECTED_BG", "-monet-secondary-container",
                "NAV_TITLE_PADDING", "0 0 0 10", "NAV_SUBTITLE_PADDING", "0 0 0 10",
                "NAV_TITLE_WEIGHT", "bold", "CLASS_TITLE_WEIGHT", "normal",
                "TOOLBAR_BORDER_COLOR", "-monet-outline-variant", "TOOLBAR_BORDER_WIDTH", "0 0 0.5px 0",
                "DRAWER_BORDER_COLOR", "-monet-outline-variant", "DRAWER_BORDER_WIDTH", "0 0.5px 0 0",
                "GAME_ITEM_PADDING", "9 10 9 12", "GAME_ITEM_RADIUS", "10px",
                "GAME_ITEM_INSETS", "0 4 0 4",
                "GAME_ITEM_BASE", "",
                "GAME_ITEM_SELECTED_BG", "-monet-secondary-container",
                "CLASS_TITLE_PADDING", "14 24 6 24", "CLASS_TITLE_SIZE", "11",
                "CARD_BG", "-monet-surface",
                "CARD_RADIUS", "14px", "CARD_PADDING", "0px",
                "CARD_BASE", "    -fx-effect: null;",
                "CARD_STRONG_BG", "-monet-surface",
                "INSTALLER_PADDING", "12",
                "CARD_LIST_PADDING", "16", "CARD_LIST_SPACING", "22",
                "LIST_BASE", "    -fx-effect: null;",
                "ITEM_BG", "-monet-surface",
                "ITEM_HOVER_BG", "-monet-surface-container-high",
                "ITEM_PADDING", "11 16 11 16", "ITEM_FONT_SIZE", "13",
                "ITEM_BASE", """
                        -fx-border-color: -monet-outline-variant;
                            -fx-border-width: 0 0 0.5px 0;
                            -fx-border-insets: 0 10 0 10;""",
                "ITEM_INSETS", "0 10 0 10", "ITEM_RADIUS", "0px",
                "LINE_FEEDBACK_RADIUS", "0px", "LINE_FEEDBACK_INSETS", "0 10 0 10",
                "ITEM_RADIUS_FIRST", "12px 12px 0 0", "ITEM_RADIUS_LAST", "0 0 12px 12px",
                "ITEM_RADIUS_SINGLE", "12px",
                "ITEM_FIRST_BASE", "",
                "ITEM_LAST_BASE", "    -fx-border-width: 0;",
                "ITEM_SINGLE_BASE", "    -fx-border-width: 0;",
                "SUBLIST_BG", "-monet-surface-container-low", "SUBLIST_RADIUS", "10px",
                "DIVIDER_WIDTH", "0.5",
                "LINE_PADDING", "11 16 11 16", "LINE_LARGE_TITLE_SIZE", "16",
                "LINE_TITLE_SIZE", "14", "LINE_TITLE_WEIGHT", "normal",
                "LINE_SUBTITLE_SIZE", "12",
                "BUTTON_RADIUS", "10px", "RAISED_PADDING", "8 18 8 18",
                "BUTTON_FONT_SIZE", "14",
                "BORDER_BTN_WIDTH", "1px", "BORDER_BTN_PADDING", "8 16 8 16",
                "ROUND_BUTTON_RADIUS", "999px", "DIALOG_BTN_PADDING", "9 18 9 18",
                "ICON_BUTTON_RADIUS", "999px",
                "LAUNCH_RADIUS", "12px", "LAUNCH_LEFT_RADIUS", "12px 0 0 12px",
                "LAUNCH_RIGHT_RADIUS", "0 12px 12px 0",
                "MENU_PADDING", "10 12 10 12", "MENU_RADIUS", "10px",
                "FIELD_RADIUS", "10px", "FIELD_PADDING", "9 12 9 12", "FIELD_INNER_PADDING", "2",
                "SWITCH_SIZE", "30", "CHECKBOX_PADDING", "6 0 6 0", "RADIO_PADDING", "6 0 6 0",
                "PROGRESS_RADIUS", "999px", "PROGRESS_THICKNESS", "4", "MEMORY_RADIUS", "999px",
                "SLIDER_THUMB_RADIUS", "999px", "SLIDER_THUMB_SIZE", "18",
                "SLIDER_TRACK_RADIUS", "2px", "SLIDER_COLORED_RADIUS", "2px",
                "SLIDER_TRACK_THICKNESS", "4", "SLIDER_BUBBLE_SIZE", "34",
                "LIST_CELL_RADIUS", "10px", "LIST_CELL_PADDING", "6 10 6 10",
                "TABLE_ROW_RADIUS", "10px", "TABLE_CELL_PADDING", "9 14 9 14",
                "TABLE_HEADER_SIZE", "14", "TABLE_HEADER_PADDING", "9 14 9 14",
                "TREE_CELL_RADIUS", "8px", "TREE_CELL_PADDING", "6 10 6 10",
                "SCROLL_THUMB_INSETS", "3",
                "SCROLLBAR_THICKNESS", "12", "SCROLLBAR_BUTTON_PADDING", "0",
                "LIST_MASK_ARC", "20", "LIST_GAP", "0", "IMAGE_RADIUS", "8",
                "LOG_CELL_RADIUS", "8px", "LOG_CELL_PADDING", "5 8 5 8",
                "SPINNER_RADIUS", "10",
                "DATE_POPUP_PADDING", "10", "DATE_DAY_RADIUS", "999px",
                "TAB_INDICATOR_RADIUS", "999px", "TAB_INDICATOR_HEIGHT", "3",
                "TAB_PADDING", "9 16 9 16", "TAB_FONT_SIZE", "15",
                "TAB_MASK_ARC", "14",
                "COMBO_CELL_RADIUS", "10px", "COMBO_MASK_ARC", "20",
                "MD_CELL_RADIUS", "10px", "SURFACE_RADIUS", "14px", "CODE_RADIUS", "10px",
                "DIALOG_RADIUS", "14px", "DIALOG_BG", "-monet-surface-container-high",
                "DIALOG_PADDING", "20px 20px 16px 20px",
                "DIALOG_SHADOW", "dropshadow(gaussian, rgba(0, 0, 0, 0.20), 34, 0.10, 0, 14)",
                "POPUP_RADIUS", "14px", "SNACKBAR_RADIUS", "14px", "BUBBLE_RADIUS", "14px",
                "TOOLTIP_RADIUS", "6px", "TAG_RADIUS", "6px",
                "HINT_RADIUS", "10px", "HINT_BORDER", "0.5px",
                "ANNOUNCEMENT_PADDING", "16", "CODE_PADDING", "12", "METHOD_TITLE_SIZE", "16",
                "HEADING_SIZE", "21", "TOOLTIP_FONT_SIZE", "12", "TABLE_HEADER_WEIGHT", "normal"));

        STYLES.put("adwaita", style("Adwaita",
                "GNOME Adwaita: boxed grouped lists with clear borders, flat surfaces and compact controls.",
                "CHROME_BG", "-monet-surface",
                "DRAWER_BG", "-monet-surface-container-low",
                "TOOLBAR_HEIGHT", "46", "TITLE_SIZE", "15",
                "DECORATOR_BUTTON_RADIUS", "999px",
                "TOOLBAR_BUTTON_RADIUS", "6px", "TOOLBAR_BUTTON_MASK_ARC", "12",
                "NAV_CONTENT_PADDING", "8 8 8 8", "NAV_SPACING", "0",
                "NAV_PADDING", "7 12 7 12", "NAV_RADIUS", "6px",
                "NAV_INSETS", "0 2 0 2",
                "NAV_BASE", "",
                "NAV_SELECTED_BG", "-monet-secondary-container",
                "NAV_TITLE_PADDING", "0 0 0 8", "NAV_SUBTITLE_PADDING", "0 0 0 8",
                "NAV_TITLE_WEIGHT", "bold", "CLASS_TITLE_WEIGHT", "bold",
                "DRAWER_BORDER_COLOR", "-monet-outline-variant", "DRAWER_BORDER_WIDTH", "0 1px 0 0",
                "GAME_ITEM_PADDING", "6 8 6 10", "GAME_ITEM_RADIUS", "6px",
                "GAME_ITEM_INSETS", "0 2 0 2",
                "GAME_ITEM_BASE", "",
                "GAME_ITEM_SELECTED_BG", "-monet-secondary-container",
                "CLASS_TITLE_PADDING", "10 14 4 14", "CLASS_TITLE_SIZE", "11",
                "CARD_BG", "-monet-surface-container-low",
                "CARD_RADIUS", "12px", "CARD_PADDING", "10px",
                "CARD_BASE", """
                        -fx-border-color: -monet-outline-variant;
                            -fx-border-width: 1px;
                            -fx-border-radius: 12px;
                            -fx-effect: null;""",
                "CARD_STRONG_BG", "-monet-surface-container",
                "INSTALLER_PADDING", "10",
                "CARD_LIST_PADDING", "10", "CARD_LIST_SPACING", "12",
                "LIST_BASE", "    -fx-effect: null;",
                "ITEM_BG", "-monet-surface-container-lowest",
                "ITEM_HOVER_BG", "-monet-surface-container-high",
                "ITEM_PADDING", "8 14 8 14", "ITEM_FONT_SIZE", "12",
                "ITEM_BASE", """
                        -fx-border-color: -monet-outline-variant;
                            -fx-border-width: 1px 1px 0 1px;""",
                "ITEM_INSETS", "0", "ITEM_RADIUS", "0px",
                "ITEM_RADIUS_FIRST", "8px 8px 0 0", "ITEM_RADIUS_LAST", "0 0 8px 8px",
                "ITEM_RADIUS_SINGLE", "8px",
                "ITEM_FIRST_BASE", "",
                "ITEM_LAST_BASE", "    -fx-border-width: 1px;",
                "ITEM_SINGLE_BASE", "    -fx-border-width: 1px;",
                "SUBLIST_BG", "-monet-surface-container", "SUBLIST_RADIUS", "8px",
                "DIVIDER_WIDTH", "1",
                "LINE_PADDING", "8 14 8 14", "LINE_LARGE_TITLE_SIZE", "14",
                "LINE_TITLE_SIZE", "13", "LINE_TITLE_WEIGHT", "bold",
                "BUTTON_RADIUS", "6px", "RAISED_PADDING", "6 14 6 14",
                "BUTTON_FONT_SIZE", "13",
                "BORDER_BTN_WIDTH", "1px", "BORDER_BTN_PADDING", "6 14 6 14",
                "ROUND_BUTTON_RADIUS", "999px", "DIALOG_BTN_PADDING", "6 14 6 14",
                "ICON_BUTTON_RADIUS", "6px",
                "LAUNCH_RADIUS", "8px", "LAUNCH_LEFT_RADIUS", "8px 0 0 8px",
                "LAUNCH_RIGHT_RADIUS", "0 8px 8px 0",
                "MENU_PADDING", "7 12 7 12", "MENU_RADIUS", "6px",
                "FIELD_RADIUS", "6px", "FIELD_PADDING", "7 10 7 10", "FIELD_INNER_PADDING", "2",
                "FIELD_BASE", """
                        -fx-border-color: -monet-outline;
                            -fx-border-width: 1px;
                            -fx-border-radius: 6px;""",
                "SWITCH_SIZE", "30", "CHECKBOX_PADDING", "4 0 4 0", "RADIO_PADDING", "4 0 4 0",
                "PROGRESS_RADIUS", "999px", "PROGRESS_THICKNESS", "4", "MEMORY_RADIUS", "999px",
                "SLIDER_THUMB_RADIUS", "999px", "SLIDER_THUMB_SIZE", "14",
                "SLIDER_TRACK_RADIUS", "2px", "SLIDER_COLORED_RADIUS", "2px",
                "SLIDER_TRACK_THICKNESS", "4", "SLIDER_BUBBLE_SIZE", "30",
                "LIST_CELL_RADIUS", "6px", "LIST_CELL_PADDING", "4 6 4 6",
                "TABLE_ROW_RADIUS", "0px", "TABLE_CELL_PADDING", "7 12 7 12",
                "TABLE_HEADER_SIZE", "12", "TABLE_HEADER_PADDING", "7 10 7 10",
                "TREE_CELL_RADIUS", "6px", "TREE_CELL_PADDING", "5 8 5 8",
                "SCROLL_THUMB_INSETS", "2",
                "SCROLLBAR_THICKNESS", "13", "SCROLLBAR_BUTTON_PADDING", "2 2 2 2",
                "LIST_MASK_ARC", "12", "LIST_GAP", "0", "IMAGE_RADIUS", "6",
                "LOG_CELL_RADIUS", "4px", "LOG_CELL_PADDING", "3 6 3 6",
                "SPINNER_RADIUS", "9",
                "DATE_POPUP_PADDING", "6", "DATE_DAY_RADIUS", "999px",
                "TAB_INDICATOR_RADIUS", "0px", "TAB_INDICATOR_HEIGHT", "3",
                "TAB_PADDING", "8 14 8 14", "TAB_FONT_SIZE", "13",
                "TAB_FONT_WEIGHT", "bold", "TAB_MASK_ARC", "8",
                "COMBO_CELL_RADIUS", "6px", "COMBO_MASK_ARC", "12",
                "MD_CELL_RADIUS", "6px", "SURFACE_RADIUS", "8px", "CODE_RADIUS", "6px",
                "DIALOG_RADIUS", "12px", "DIALOG_BG", "-monet-surface-container-high",
                "DIALOG_PADDING", "18px 18px 14px 18px",
                "DIALOG_SHADOW", "dropshadow(gaussian, rgba(0, 0, 0, 0.22), 16, 0.05, 0, 4)",
                "POPUP_RADIUS", "12px", "SNACKBAR_RADIUS", "6px", "BUBBLE_RADIUS", "6px",
                "TOOLTIP_RADIUS", "6px", "TAG_RADIUS", "6px",
                "HINT_RADIUS", "6px", "HINT_BORDER", "1px",
                "ANNOUNCEMENT_PADDING", "14", "CODE_PADDING", "9", "METHOD_TITLE_SIZE", "14",
                "HEADING_SIZE", "19", "TOOLTIP_FONT_SIZE", "11", "TABLE_HEADER_WEIGHT", "bold"));

        STYLES.put("bootstrap", style("Bootstrap",
                "Bootstrap 5: compact flat cards, one-pixel borders everywhere and tight spacing.",
                "CHROME_BG", "-monet-surface",
                "DRAWER_BG", "-monet-surface-container-low",
                "TOOLBAR_HEIGHT", "44", "TITLE_SIZE", "14",
                "DECORATOR_BUTTON_RADIUS", "6px",
                "TOOLBAR_BUTTON_RADIUS", "6px", "TOOLBAR_BUTTON_MASK_ARC", "12",
                "NAV_CONTENT_PADDING", "8 6 8 6", "NAV_SPACING", "0",
                "NAV_PADDING", "6 12 6 12", "NAV_RADIUS", "6px",
                "NAV_INSETS", "0",
                "NAV_BASE", "",
                "NAV_SELECTED_BG", "-monet-primary-container",
                "NAV_TITLE_PADDING", "0 0 0 8", "NAV_SUBTITLE_PADDING", "0 0 0 8",
                "NAV_TITLE_WEIGHT", "normal", "CLASS_TITLE_WEIGHT", "bold",
                "TOOLBAR_BORDER_COLOR", "-monet-outline-variant", "TOOLBAR_BORDER_WIDTH", "0 0 1px 0",
                "GAME_ITEM_PADDING", "6 8 6 10", "GAME_ITEM_RADIUS", "6px",
                "GAME_ITEM_INSETS", "0 2 0 2",
                "GAME_ITEM_BASE", "",
                "GAME_ITEM_SELECTED_BG", "-monet-primary-container",
                "CLASS_TITLE_PADDING", "10 14 4 14", "CLASS_TITLE_SIZE", "11",
                "CARD_BG", "-monet-surface",
                "CARD_RADIUS", "6px", "CARD_PADDING", "10px",
                "CARD_BASE", """
                        -fx-border-color: -monet-outline-variant;
                            -fx-border-width: 1px;
                            -fx-border-radius: 6px;
                            -fx-effect: null;""",
                "CARD_STRONG_BG", "-monet-surface-container",
                "INSTALLER_PADDING", "10",
                "CARD_LIST_PADDING", "10", "CARD_LIST_SPACING", "10",
                "LIST_BASE", "    -fx-effect: null;",
                "ITEM_BG", "-monet-surface",
                "ITEM_HOVER_BG", "-monet-surface-container-high",
                "ITEM_PADDING", "7 12 7 12", "ITEM_FONT_SIZE", "12",
                "ITEM_BASE", """
                        -fx-border-color: -monet-outline-variant;
                            -fx-border-width: 1px 1px 0 1px;""",
                "ITEM_INSETS", "0", "ITEM_RADIUS", "0px",
                "ITEM_RADIUS_FIRST", "6px 6px 0 0", "ITEM_RADIUS_LAST", "0 0 6px 6px",
                "ITEM_RADIUS_SINGLE", "6px",
                "ITEM_FIRST_BASE", "",
                "ITEM_LAST_BASE", "    -fx-border-width: 1px;",
                "ITEM_SINGLE_BASE", "    -fx-border-width: 1px;",
                "SUBLIST_BG", "-monet-surface-container-low", "SUBLIST_RADIUS", "6px",
                "DIVIDER_WIDTH", "1",
                "LINE_PADDING", "7 12 7 12", "LINE_LARGE_TITLE_SIZE", "14",
                "LINE_TITLE_SIZE", "12", "LINE_TITLE_WEIGHT", "normal",
                "LINE_SUBTITLE_SIZE", "11", "METHOD_TITLE_WEIGHT", "bold",
                "BUTTON_RADIUS", "6px", "RAISED_PADDING", "5 12 5 12",
                "BUTTON_FONT_SIZE", "12",
                "BORDER_BTN_WIDTH", "1px", "BORDER_BTN_PADDING", "5 12 5 12",
                "ROUND_BUTTON_RADIUS", "999px", "DIALOG_BTN_PADDING", "5 12 5 12",
                "ICON_BUTTON_RADIUS", "6px",
                "LAUNCH_RADIUS", "6px", "LAUNCH_LEFT_RADIUS", "6px 0 0 6px",
                "LAUNCH_RIGHT_RADIUS", "0 6px 6px 0",
                "MENU_PADDING", "6 10 6 10", "MENU_RADIUS", "6px",
                "FIELD_RADIUS", "6px", "FIELD_PADDING", "6 8 6 8", "FIELD_INNER_PADDING", "2",
                "FIELD_BASE", """
                        -fx-border-color: -monet-outline;
                            -fx-border-width: 1px;
                            -fx-border-radius: 6px;""",
                "SWITCH_SIZE", "26", "CONTROL_FONT_SIZE", "12",
                "CHECKBOX_PADDING", "2 0 2 0", "RADIO_PADDING", "2 0 2 0",
                "PROGRESS_RADIUS", "6px", "PROGRESS_THICKNESS", "6", "MEMORY_RADIUS", "6px",
                "SLIDER_THUMB_RADIUS", "999px", "SLIDER_THUMB_SIZE", "12",
                "SLIDER_TRACK_RADIUS", "3px", "SLIDER_COLORED_RADIUS", "3px",
                "SLIDER_TRACK_THICKNESS", "6", "SLIDER_BUBBLE_SIZE", "26",
                "SLIDER_BUBBLE_RADIUS", "6px",
                "LIST_CELL_RADIUS", "0px", "LIST_CELL_PADDING", "3 5 3 5",
                "TABLE_ROW_RADIUS", "0px", "TABLE_CELL_PADDING", "6 10 6 10",
                "TREE_CELL_RADIUS", "0px", "TREE_CELL_PADDING", "4 7 4 7",
                "SCROLL_THUMB_INSETS", "3",
                "SCROLLBAR_THICKNESS", "14", "SCROLLBAR_BUTTON_PADDING", "5 2 5 2",
                "LIST_MASK_ARC", "0", "LIST_GAP", "0", "IMAGE_RADIUS", "6",
                "LOG_CELL_RADIUS", "0px", "LOG_CELL_PADDING", "2 5 2 5",
                "SPINNER_RADIUS", "9",
                "DATE_POPUP_PADDING", "8", "DATE_DAY_RADIUS", "6px",
                "TAB_INDICATOR_RADIUS", "0px", "TAB_INDICATOR_HEIGHT", "2",
                "TAB_PADDING", "7 12 7 12", "TAB_FONT_SIZE", "13",
                "TAB_MASK_ARC", "8",
                "DIALOG_RADIUS", "8px", "DIALOG_BG", "-monet-surface-container-high",
                "DIALOG_PADDING", "16px 16px 12px 16px",
                "DIALOG_SHADOW", "dropshadow(gaussian, rgba(0, 0, 0, 0.25), 20, 0.06, 0, 5)",
                "POPUP_RADIUS", "6px", "SNACKBAR_RADIUS", "6px", "BUBBLE_RADIUS", "6px",
                "TOOLTIP_RADIUS", "4px", "TAG_RADIUS", "4px",
                "HINT_RADIUS", "6px", "HINT_BORDER", "1px",
                "ANNOUNCEMENT_PADDING", "12", "CODE_PADDING", "8", "METHOD_TITLE_SIZE", "14",
                "HEADING_SIZE", "20", "TOOLTIP_FONT_SIZE", "12", "TABLE_HEADER_WEIGHT", "bold"));
    }

    /// Renders one style by substituting every placeholder with its literal value.
    private static String render(Map<String, String> values) {
        String text = TEMPLATE;
        for (Map.Entry<String, String> entry : values.entrySet()) {
            String value = entry.getValue();
            if (value.indexOf('\n') >= 0) {
                // Multi-line blocks always sit at declaration indentation, whatever the
                // text block's own common-indent stripping produced.
                StringBuilder block = new StringBuilder();
                for (String line : value.strip().split("\n")) {
                    if (block.length() > 0)
                        block.append('\n');
                    block.append("    ").append(line.strip());
                }
                value = block.toString();
            }
            text = text.replace("{{" + entry.getKey() + "}}", value);
        }

        if (text.contains("{{")) {
            int at = text.indexOf("{{");
            throw new IllegalStateException(values.get("NAME") + " has unresolved placeholder "
                    + text.substring(at, text.indexOf("}}", at) + 2));
        }

        // Remove the blank line left behind when an optional block is empty.
        text = text.replaceAll("(?m)^[ \\t]+\\n", "");
        return text.stripTrailing() + "\n";
    }

    /// Writes every style stylesheet into the launcher resource directory.
    ///
    /// @param args optionally the output directory, defaulting to the in-repo style directory
    public static void main(String[] args) throws IOException {
        Path dir = args.length > 0
                ? Path.of(args[0])
                : Path.of("HMCL", "src", "main", "resources", "assets", "css", "style");
        for (Map.Entry<String, Map<String, String>> entry : STYLES.entrySet()) {
            Path file = dir.resolve(entry.getKey().toLowerCase(Locale.ROOT) + ".css");
            Files.writeString(file, render(entry.getValue()), StandardCharsets.UTF_8);
            System.out.println("wrote " + file);
        }
    }
}

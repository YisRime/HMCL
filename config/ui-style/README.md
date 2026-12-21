# Interface style generator

`StyleGen.java` is the single source of truth for every HMCL interface style.
It renders all styles from one shared component skeleton, so every style targets
exactly the same selectors and pages keep identical content and structure.

## Why a generator

JavaFX cannot pass sizes through CSS custom properties: storing `20px` in a
variable and using it for `-fx-background-radius` throws
`ClassCastException: Double cannot be cast to Size`, and the corner radii silently
fall back to zero. Colours do travel correctly, but every dimension has to be a
literal in the final stylesheet. Keeping eight hand-written files in sync is not
maintainable, so all metrics live in this generator instead.

## Usage

Run from the repository root with JDK 17 or newer:

```shell
javac -d build/ui-style config/ui-style/StyleGen.java
java -cp build/ui-style StyleGen
```

This rewrites `HMCL/src/main/resources/assets/css/style/*.css` and reports any
placeholder that a style forgot to fill in. `default.css` is intentionally not
generated: it is an empty overlay that keeps the original launcher look.

## Rules for a style

`UiStyleStylesheetTest` enforces these at build time:

- Every non-default style declares exactly the same selector set.
- A style may only set visual properties from the allow list in that test.
- A style never defines custom properties such as `-style-*`; nothing would read them.
- Referenced `-monet-*` variables must exist in the theme layer.

Content, labels, visibility and layout structure are owned by `root.css` and the
Java views, so a style cannot change what the launcher shows.

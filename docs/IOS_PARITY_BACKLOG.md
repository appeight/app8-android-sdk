# Android parity backlog for DSL 0.7.26

This file lists what the Android engine lacks compared with the iOS engine and the web
renderer after the 0.7.26 work. Each entry is one feature. An agent should be able to
implement an entry from this file, the spec and the iOS source alone.

## How to use this file

- Work from top to bottom. Entries are ordered so that an entry comes after the entries it
  depends on. "Depends on" names them.
- Read the spec section first. The spec is `app8-dsl` (pinned in `dsl.lock`); the 0.7.26
  pages are listed in `releases/0.7.26.md`. Where the spec and the iOS code
  disagree, the repository rule applies: follow the iOS code and flag the drift
  (`CLAUDE.md`, "Parity rules"). Known disagreements are listed at the end.
- iOS paths are relative to `Sources/App8Engine/` in `app8-ios-sdk`. All of it is in release 0.7.26.
- The web renderer is the second reference implementation. It lives outside this repository.
- Android paths use two short prefixes:
  - `core/` = `engine-core/src/main/kotlin/dev/app8/engine/core/`
  - `eng/` = `engine/src/main/kotlin/dev/app8/engine/`
- Conformance fixtures are in `app8-conformance/fixtures/apps/`. Where no fixture covers an
  entry, the iOS unit test is named; write the Android test next to the existing ones
  (`engine-core/src/test/...` for decoding and variables, `engine/src/test/...` for rendering).
- When an entry is done, set its status to `done`, add the Android commit, and update the
  Android column of the row in `app8-dsl/docs/platforms.md` (rows marked 0.7.26).

### What was verified

"Android today" in each entry was found by reading the Android source at `60bd7b3`
(Version 0.7.25). File and line numbers refer to that commit. Nothing was built or run: no
Gradle, no emulator, no device, no simulator. "Not checked" means the code was not read far
enough to be sure. The iOS and web behaviour was also taken from reading code and their unit
tests, not from running them.

## Summary

| # | Feature | Android today | Depends on | Status |
|---|---------|---------------|------------|--------|
| 1 | Shadow as a plain list | Same bug as old iOS: layer dropped | | open |
| 2 | Percentage sizes (`"80%"`) | Same bug as old iOS: value dropped | | open |
| 3 | `interaction` takes plain values | Same bug as old iOS: value dropped | | open |
| 4 | Templates used inside templates | Same bug as old iOS for screen instances | | open |
| 5 | `width` / `height` expressions on every component | Supported; needs a test | | open |
| 6 | Reserved `screen` variable | Missing | | open |
| 7 | Numbers that follow the screen | Missing: value dropped | 6 | open |
| 8 | `corner.corners` | Missing: all corners round | | open |
| 9 | `edgeFade` | Missing | | open |
| 10 | `visualEffect.blurRadius` and `taper` | Missing: full system blur drawn | | open |
| 11 | `symbolWeight` | Missing: fixed weight | | open |
| 12 | Picker `showsCheckmark` and option icon on the button | Missing | | open |
| 13 | `app.operations` and the operation runner | Missing | | open |
| 14 | Query variables | Missing: variable stays null | 13 | open |
| 15 | `runOperation` | Missing: skipped as unknown | 13 | open |
| 16 | Array actions on a query, `patchArrayItem` | Missing | 14 | open |
| 17 | `reloadQuery` and `loadMore` | Missing: skipped as unknown | 14 | open |
| 18 | `pagination` on by default, `pagination.screens` | Same bug as old iOS: needs `enabled: true` | | open |
| 19 | Collection `query`, loading / empty / error states | Missing; `loadingState` and `errorState` never shown | 14 | open |
| 20 | Pull to refresh reloads the query and spins | Spinner never spins | 17, 19 | open |
| 21 | A query list pages, short pages load the next one | Missing | 17, 18, 19 | open |
| 22 | Section `key` as an expression | Missing: key used as written | | open |
| 23 | `groupBy` in a section definition | Missing: one section | 22 | open |
| 24 | `itemWidth: "auto"` and `"fill"` in section layouts | Missing: 120 pt | | open |
| 25 | Section backgrounds (cards) | Missing | 23 | open |
| 26 | A section with no items and no header takes no space | Supported; needs a test | | open |
| 27 | Animated changes (`changes`) | Missing | 22, 23 | open |
| 28 | Auto-width items with several labels | Not checked | | open |
| 29 | App `background` behind every screen | Missing: key unknown, screens keep their own fill | | open |
| 30 | Transition springs: UIKit's stiffness and `initialVelocity` | Different curve: stiffness from 4/(ζ·d), velocity dropped | | open |
| 31 | A button-started pop or dismiss plays the authored animation | Custom modals settle with ease-in-out | | open |

Already at parity, no entry: `scrollOffsetVariable` on collections (the 0.7.26 web fix) is
written by `eng/render/components/CollectionKind.kt:628-650`.

---

## Part A. Decoding fixes and screen size

### 1. Shadow written as a plain list

- Spec: `docs/styles.md`, "Shadow" (the note under the layer table: "`shadow` in a material
  layer is the list itself").
- iOS: `Styles/Shadow/Shadow.swift`, `Styles/Shadow/ShadowLayer.swift`; since 0.7.26.
- Depends on: nothing.
- Expected behaviour:
  - `{ "shadow": [ {layer}, {layer} ] }` is the documented form. Each element is one shadow
    layer.
  - `{ "shadow": { "layers": [ ... ] } }` keeps working.
  - A bad element is dropped and the others stay (iOS `FailableDecodable`).
  - `offset` is optional and defaults to `{ x: 0, y: 0 }`. A missing `x` or `y` is 0.
  - The same decoding applies where a screen transition has a `shadow`.
  - Fixed iOS bug: up to 0.7.25 iOS dropped the list form without a message and drew no
    shadow. Apps written in the documented form now show shadows.
- Android today (verified by reading code): same bug. `decodeShadow` calls `c.obj()` and
  reads `layers` (`core/model/style/Materials.kt:127-130`). A list fails there, and the
  material layer is dropped by the lenient material list (`Materials.kt:109-110`). `offset`
  is required with both keys (`Materials.kt:137`), so a layer without it is dropped too. The
  transition shadow uses the same function (`core/model/ScreenTransition.kt:341`).
- Implement in: `decodeShadow` (accept an array or an object with `layers`, both lenient per
  element) and `decodeShadowLayer` (optional `offset`, optional `x` / `y`).
- Proof: iOS `Tests/App8EngineTests/Engine0726Tests.swift`
  `testShadowIsAListOrWrappedInLayers`. Add an engine-core decoding test with both forms, a bad
  element and a layer without `offset`.
- Status: open

### 2. Percentage sizes

- Spec: `docs/layout.md`, "Relative Dimensions" ("A percentage of the parent's size. The long
  form is `{ "type": "fraction", "value": 0.8 }`").
- iOS: `DSLModels/Layout.swift` (dimension decoder); since 0.7.26.
- Depends on: nothing.
- Expected behaviour:
  - A dimension written as a string that ends in `%` is a fraction of the superview. iOS trims
    spaces at both ends, requires the `%` suffix, and parses the rest as a number (a space
    before `%` does not parse). `"80%"` becomes the fraction `0.8`.
  - It applies wherever a layout `Dimension` is decoded: `width`, `height`, `leading`,
    `trailing`, `top`, `bottom`.
  - A string with `{{` is still an expression, as before.
  - Fixed iOS bug: up to 0.7.25 iOS ignored the percentage form.
- Android today (verified by reading code): same bug. `decodeDimension`
  (`core/model/Layout.kt:95-102`) takes a number, then a string with `{{`, then requires an
  object with `type`. `"80%"` fails there; the lenient decoder removes the value and records
  it as ignored (`core/model/Decoding.kt:241-262`), so the component has no width. The solver
  already handles fractions (`core/layout/LayoutSolver.kt:513`).
- Implement in: `decodeDimension`, before the object branch:
  `stringOrNull()?.trim()?.takeIf { it.endsWith("%") }?.dropLast(1)?.trim()?.toFloatOrNull()`
  gives `Layout.Dimension.Fraction(value / 100)`. Corner radii already accept `"50%"`
  (`core/model/style/Materials.kt:89`); reuse the same parsing.
- Proof: fixture `EdgeFadeBlur` (two tiles with `"width": "50%"`). iOS test
  `Engine0726Tests.testPercentageSizes`.
- Status: open

### 3. `interaction` takes plain values

- Spec: `docs/components.md` (universal `interaction`: `enabled`, `clipsToBounds`, `zIndex`,
  each "value or expression"); release note "`interaction` takes plain values as well as
  expressions".
- iOS: `DSLModels/Interaction.swift`; since 0.7.26.
- Depends on: nothing.
- Expected behaviour:
  - `"enabled": false`, `"clipsToBounds": true` and `"zIndex": 10` work as well as
    `"{{…}}"` strings. A plain value is stored as its JSON text and resolved like a literal.
  - Fixed iOS bug: up to 0.7.25 a plain value failed to decode.
- Android today (verified by reading code): same bug. `decodeInteraction` uses `optString`
  for all three keys (`core/model/Action.kt:312-315`), and `optString` fails on a boolean or
  number (`core/model/Decoding.kt:109-113`, `:175`). The lenient decoder then drops the value
  with a warning, so `"enabled": false` leaves the component enabled. The values are read in
  `eng/render/Nodes.kt:91-93`.
- Implement in: `decodeInteraction`, use `optScalar` (`core/model/Decoding.kt:176`), which
  turns `true` / `10` into their JSON text. Check that `node.bool("false")` and
  `node.number("10")` resolve literals; they already do for other scalar fields.
- Proof: iOS test `Engine0726Tests.testInteractionTakesPlainValues`. Add an engine-core
  decoding test and a renderer test where `"enabled": false` blocks a tap.
- Status: open

### 4. Templates used inside templates

- Spec: `docs/components.md` / templates section (template instances with `templateId`,
  `variables` and `content` overrides); release note "A template used inside another
  template with overrides is no longer empty."
- iOS: `Components/TemplateResolver.swift` (`expandNestedTemplates`); since 0.7.26.
- Depends on: nothing.
- Expected behaviour:
  - After all templates are resolved, every template body has the template instances inside
    it expanded, exactly as an instance on a screen is expanded: the inner template's content
    deep-merged with the instance's `content`, the instance's `variables` replacing the
    template's variables of the same name, `type` taken from the template when the instance
    has none, `templateId` and `variables` removed from the instance.
  - Expansion is depth first: a template's inner templates are expanded before it is.
  - A template that contains itself, directly or through others, keeps the bare reference
    where the cycle closes, and resolving ends.
  - Fixed iOS bug: the inner instance rendered empty.
- Android today (verified by reading code): same bug for instances on a screen.
  `TemplatePreprocessor.processObject` (`core/model/Templates.kt:74-96`) processes the
  instance's own keys, then merges in the template body from `resolvedTemplates`, but never
  processes the merged body. `TemplateResolver` (`Templates.kt:40-58`) only follows
  `templateId` inheritance between template definitions; it does not expand instances inside
  a body. So an inner instance keeps `type: "template"`, `templateId` and `variables`, and the
  lenient child list drops it (unknown type). A template used by name as a collection cell is
  not affected: `App8Runtime.resolveTemplate` processes the whole body
  (`eng/runtime/App8Runtime.kt:316-334`).
- Implement in: `TemplateResolver`, after the `init` loop: expand nested instances in each
  resolved body with a `TemplatePreprocessor` over the already expanded templates, depth first,
  removing templates on the current path from the lookup to stop cycles (port of
  `expandNestedTemplates`).
- Proof: iOS test `Engine0726Tests.testTemplateInsideATemplateIsExpanded` (a `Card` template
  with an inner `Title` instance that sets `value`, and a `Loop` template that contains
  itself). Port it to `engine-core/src/test/.../TemplatePreprocessorTest.kt`.
- Status: open

### 5. `width` and `height` expressions on every component

- Spec: `docs/layout.md`, "Expression Dimensions" ("Expressions work for `width` and `height`
  of every component since 0.7.26").
- iOS: `Components/Common/CommonComponentProps.swift` (`bindSize`); since 0.7.26.
- Depends on: nothing (entry 6 makes `screen.width` available to these expressions).
- Expected behaviour:
  - `layout.width` / `layout.height` given as an expression size any component, not only
    `view`. The size follows the expression live when a variable it reads changes.
  - A value that is not a number, or is negative, sets nothing.
  - Fixed iOS bug: up to 0.7.25 iOS resolved them only on `view`.
- Android today (verified by reading code): supported. Every node's layout goes through
  `LayoutMapping.map` (`eng/render/LayoutTree.kt:83`), which turns an expression into a fixed
  size in the node's scope (`eng/render/LayoutMapping.kt:26`). Not checked: that a variable
  change re-runs the mapping for every component type, and how a negative value is treated
  (iOS skips it).
- Implement in: nothing, unless the test fails. Add a guard so a negative value is dropped,
  as on iOS.
- Proof: iOS test `Engine0726Tests.testSizeExpressionsWorkOnEveryComponent`. Add a renderer
  test with a `label`, an `image` and a `button` sized by a variable that then changes.
- Status: open (test missing)

### 6. Reserved `screen` variable

- Spec: `docs/variables.md`, "Reserved `screen` size".
- iOS: `App8/App8Service.swift` (`appVariableStore`, `windowDidResize`, `screenValue`),
  `Navigation/ScreenViewController.swift` (`viewDidLayoutSubviews`); width and height in
  since 0.7.26, `safeArea` too.
- Depends on: nothing.
- Expected behaviour:
  - An app-scope variable `screen` of type object:
    `{ width, height, safeArea: { top, bottom, left, right } }`, all numbers in points (dp on
    Android). `width` and `height` are the app window's size. `safeArea` is the window's safe
    area: the status bar and the home indicator / gesture bar (on Android also display
    cutouts). Navigation bars and tab bars drawn by the engine do not count.
  - It exists before any app variable is defined, so computed app variables can read it.
  - When the window changes size (rotation, split screen, foldables) or the safe area becomes
    known, the value is replaced and everything that reads it updates. iOS ignores a size with
    width 0 and skips writes when nothing changed.
  - An app variable named `screen` in `app.json` replaces it. From then on the engine never
    writes `screen` again.
  - Edge case: the first value comes from the key window when the app store is created; the
    first layout pass then corrects it.
- Android today (verified by reading code): missing. Nothing defines `screen`
  (no match in `core/` or `eng/` apart from `Tab.screen`). `{{screen.width}}` resolves to
  nothing, so a size expression that reads it is dropped (`eng/render/LayoutMapping.kt:26`).
- Implement in: `eng/runtime/App8Runtime.kt`: define `screen` in `appStore` before
  `defineAppVariables` (`App8Runtime.kt:236`, `:356-360`); let `defineAppVariables` replace it
  when `app.json` defines `screen` and remember that. Add `windowDidResize(widthDp, heightDp,
  insets)`. Call it from the root composable of the instance (`eng/App8View.kt` or the flow
  host) with `LocalWindowInfo.current.containerSize` in dp and
  `WindowInsets.safeDrawing` (top, bottom, left, right in dp), inside a `LaunchedEffect` keyed
  on those values.
- Proof: fixture `EdgeFadeBlur` (a bar with `"width": "{{screen.width / 2}}"`). iOS test
  `Engine0726Tests.testScreenSizeFollowsTheWindowUnlessTheAppHasItsOwn`. Add an engine test
  that sets a size, reads `screen.safeArea.top`, then defines an app variable `screen` and
  checks that a later resize does not overwrite it.
- Status: open

### 7. Numbers that follow the screen

- Spec: `docs/variables.md`, "Numbers that follow the screen".
- iOS: `DSLModels/ScreenNumbers.swift` (new file), `App8/App8Service.swift`
  (`resolveScreenNumbers`, `screenNumberNames`), `App8/App8DataSource.swift`
  (`prepareDocument`), `App8/App8.swift` (`followingScreen`); since 0.7.26.
- Depends on: 6.
- Expected behaviour:
  - Layout and style properties that are plain numbers also take a `{{…}}` string, but only
    when the expression reads nothing but `screen` and app variables computed from it.
  - The keys, by name, at any depth of a document: `leading`, `trailing`, `top`, `bottom`,
    `left`, `right`, `constant`, `spacing`, `itemSpacing`, `lineSpacing`, `inset`,
    `separatorInset`, `length`, `itemWidth`, `itemHeight`, `estimatedItemWidth`,
    `estimatedItemHeight`, `estimatedWidth`, `estimatedHeight`, `radius`, `cornerRadius`,
    `blurRadius`, `lineWidth`, `size`, `fontSize`, `symbolFontSize`, `lineHeight`,
    `letterSpacing`, `numberOfLines`, `columns`, `indicatorSize`, `indicatorSpacing`.
    `width`, `height` and `alpha` are not in the list: they take any expression and follow it
    live.
  - The set of allowed names: `screen`, plus every app variable whose `computed` expression
    reads only allowed names, found by repeating until nothing is added. When `app.json`
    defines its own `screen`, the set is empty and nothing is replaced.
  - The work is done on the raw JSON of each document before decoding: screens (also streamed
    screen updates), `components/` templates, and style sheets (also streamed style updates).
    A string under one of the keys that contains `{{`, whose names are all allowed, and that
    resolves to a number is replaced by that number. Anything else stays as it was.
  - The numbers are fixed when the document loads. An open screen keeps its numbers when the
    window changes size.
  - Edge cases from the iOS test: `"itemSpacing": "{{count * unit}}"` stays a string when
    `count` is a plain app variable; `"width": "{{screen.width / 2}}"` and
    `"text": "{{screen.width}}"` stay strings; `"numberOfLines": "{{screen.width < 350 ? 1 :
    2}}"` becomes a number; a document with no `{{` or no allowed name is returned unchanged.
- Android today (verified by reading code): missing. These fields are decoded with
  `optDouble` / `optInt` (for example `core/model/ContainerContents.kt:401-416`,
  `core/model/Layout.kt:114`), which fail on a string. The lenient decoder then drops the
  value (`core/model/Decoding.kt:241-262`, `eng/runtime/DegradingDecode.kt`), so the default
  applies.
- Implement in: a new `core/model/ScreenNumbers.kt` that rewrites a `JsonElement` (pure
  Kotlin, testable in engine-core), using `DependencyExtractor` for the names an expression
  reads. Call it in `eng/runtime/App8Runtime.kt` where documents are parsed: `decodeScreen`
  (`:294-296`, before `TemplatePreprocessor`), the style sheets in `ensureReady` (`:241`) and
  `applyStyleUpdate` (`:303-304`), and the templates (`:253`). App variables must be defined
  before the first screen and style sheet are decoded.
- Proof: iOS test `Engine0726Tests.testNumbersThatFollowTheScreenAreWorkedOutWhenADocumentLoads`
  (port it with the same document and expected values). No fixture yet.
- Status: open

---

## Part B. Styles and controls

### 8. Rounding only some corners

- Spec: `docs/styles.md`, "Corner" (`corners`).
- iOS: `Styles/Corner.swift` (`corners`, `mask`, `path(in:radius:)`,
  `uiCornerConfiguration`), `Styles/Outline/Outline.swift`, `Styles/Shadow/ShadowLayer.swift`,
  `Styles/Material/MaterialView.swift`; since 0.7.26.
- Depends on: nothing.
- Expected behaviour:
  - `corner.corners` is a list of `topLeft`, `topRight`, `bottomLeft`, `bottomRight`. Only the
    named corners get the radius; the others are square. Without `corners` all four round.
  - Unknown names are ignored. An empty list rounds nothing.
  - The corners are physical: iOS does not mirror them in right-to-left layouts.
  - The same shape is used for fills, outlines (both edges of the ring), shadows, clipping and
    blur / glass layers.
  - The radius is clamped to half the shorter side, as for all corners.
- Android today (verified by reading code): missing. `Corner` has only `radius` and `curve`
  (`core/model/style/Materials.kt:53`, decode `:78-84`). Shapes are built with one radius for
  all corners (`eng/style/MaterialModifier.kt:346-347`, `:355-359`).
  `ContinuousRoundedShape` and `CornerRadii` already take four radii
  (`eng/style/ContinuousRoundedShape.kt:23-28`, `eng/style/CornerGeometry.kt:24`).
- Implement in: `Corner` (add `corners: Set<Position>?`, decoded leniently), then build
  `CornerRadii(topLeft, topRight, bottomRight, bottomLeft)` from it in `ShapePaths`,
  `drawShadow`, outline geometry and `dslClip`.
- Proof: fixture `EdgeFadeBlur` (three tiles: top corners only, bottom left only, all four).
  iOS test `Engine0726Tests.testOnlyTheNamedCornersAreRounded`.
- Status: open

### 9. Edge fade

- Spec: `docs/styles.md`, "Edge Fade".
- iOS: `Styles/ComponentStyles/ViewStyle.swift` (`EdgeFade`), `Components/View/EdgeFadeView.swift`
  (new), `Components/View/CView.swift` (`setEdgeFade`); since 0.7.26.
- Depends on: nothing.
- Expected behaviour:
  - `style.edgeFade` on a `view` masks its content (children, material, everything it draws)
    so that it fades to clear towards the named sides: `top`, `bottom`, `leading`, `trailing`.
  - Per side: `length` (points from clear to opaque, required), `inset` (clear points between
    the edge and the start of the fade, default 0), `safeArea` (default `true`: the fade starts
    after the part of the view that lies in the safe area).
  - With `safeArea`, the clear part is `inset` plus the view's own safe-area inset on that
    side (the part of the view under the status bar or the home indicator). The web renderer
    counts `max(0, safeTop - frameY)` and the same on the other sides.
  - The mask is two gradients multiplied: vertical (top, bottom) and horizontal (leading,
    trailing). Stops: clear from 0 to the clear end, opaque from the clear end plus `length`.
    Positions are clamped to the view.
  - `leading` and `trailing` swap in right-to-left layouts.
  - The mask follows the view's size and safe area live.
- Android today (verified by reading code): missing. `ViewStyle` has no `edgeFade`
  (`core/model/style/ComponentStyles.kt:67-77`). `ViewKind` draws children in a plain `Box`
  (`eng/render/components/ComponentRegistry.kt:49-54`).
- Implement in: `ViewStyle` and `decodeViewStyle` (`ComponentStyles.kt:87`); in the modifier
  chain for `view` (`eng/render/Nodes.kt:145-165`), add a layer with
  `CompositingStrategy.Offscreen` and `drawWithContent { drawContent(); drawRect(verticalBrush,
  blendMode = DstIn); drawRect(horizontalBrush, blendMode = DstIn) }`. Take the safe-area part
  from the view's position in the window and `WindowInsets.safeDrawing`.
- Proof: fixture `EdgeFadeBlur` (top tile: 40 pt fades at both ends, 10 clear points at the
  bottom).
- Status: open

### 10. Blur by radius, with taper

- Spec: `docs/styles.md`, "VisualEffect" (`blurRadius`, `taper`) and "Blur Radius".
- iOS: `Styles/VisualEffects/VisualEffect.swift`, `Styles/VisualEffects/RadiusBlurView.swift`
  (new), `Styles/Material/MaterialView.swift`; since 0.7.26.
- Depends on: 7 only for `blurRadius` written as an expression.
- Expected behaviour:
  - `visualEffect.blurRadius` (a number) blurs what is behind the view by that radius and adds
    no tint, saturation boost or fallback colour of a system material. It wins over `blur` and
    `glass` in the same layer.
  - The radius is a standard deviation in points, as CSS `blur()`. It is clamped to 0…30.
  - The web renderer also raises saturation by `1 + 0.8 * r / 30` (measured against the iOS
    system blur); the spec says "A strong blur also deepens the colors behind it a little".
  - `taper` (`top`, `bottom`, `leading`, `trailing`) names the edge where the blur has gone to
    nothing. iOS and web draw 4 steps. Step n (1…4) has its own radius
    `sqrt(reach(n)^2 - reach(n-1)^2)` with `reach(n) = r * n / 4`, so stacked steps add up to
    `r`. Step n is masked by a linear gradient from the blurred side towards the taper edge:
    opaque until `p((n)/4)`, clear from `p((n-1)/4)`, where `p(s) = acos(s) * 2 / pi` is the
    position (0…1) along the view. The result holds the blur near the opposite edge and lets
    go near the taper edge.
  - The layer takes the corner of the material, like other layers.
- Android today (verified by reading code): missing. `VisualEffect` decodes only `blur`,
  `glass` and `container` (`core/model/style/Materials.kt:163-179`). An effect without `blur`
  or `glass` draws `BackgroundBlur.regular` with its tint
  (`eng/style/VisualEffects.kt:117-118`), so `blurRadius` alone draws a strong tinted blur.
- Implement in: `VisualEffect` model (add `blurRadius: Double?`, `taper: Edge?`);
  `VisualEffect.effectSpec` returns `EffectSpec(blurSigmaDp = r, saturation = 1 + 0.8f * r /
  30, brightness = 1, tint = Transparent, fallback = Transparent)`
  (`eng/style/VisualEffects.kt:32-47`). For `taper`, draw the 4 steps as separate effect
  layers, each clipped by its gradient mask, in `DslMaterialNode.drawEffect`
  (`eng/style/MaterialModifier.kt:283-323`).
- Proof: fixture `EdgeFadeBlur` (middle tile: left half evenly blurred, right half sharp at the
  bottom and more blurred towards the top). iOS tests
  `Engine0726Tests.testTaperedBlurStepsAddUpToTheRadius`, `testBlurHoldsNoAnimation`.
- Status: open

### 11. Symbol weight

- Spec: `docs/styles.md`, "IconStyle" (`symbolWeight`); `docs/components/icon.md`.
- iOS: `Styles/ComponentStyles/IconStyle.swift`, `Components/Icon/CIconView.swift`; since 0.7.26.
- Depends on: nothing.
- Expected behaviour:
  - `style.symbolWeight` takes the `fontWeight` names (`ultraLight` … `black`) and sets the
    stroke weight of a symbol icon. Without it the default weight applies.
  - Changing it redraws the icon.
- Android today (verified by reading code): missing. `IconStyle` has no `symbolWeight`
  (`core/model/style/ComponentStyles.kt:159-188`). The icon draws Material Symbols at weight
  400 always (`eng/render/components/MediaKinds.kt:161`). The bundled font keeps the `wght`
  axis (`eng/icons/MaterialSymbols.kt:108-126`, `scripts/subset-icons.py`), whose range is
  100…700.
- Implement in: `IconStyle` (decode with the `fontWeight` enum used by text styles), then pass
  `symbolWeight.toFontWeight().weight.coerceIn(100, 700)` (`eng/style/TextStyles.kt:148`) to
  `MaterialSymbols.family` in `MediaKinds.kt:161`.
- Proof: fixture `EdgeFadeBlur` (a regular and a bold star).
- Status: open

### 12. Picker: `showsCheckmark` and the selected option's icon on the button

- Spec: `docs/components/picker.md`, properties table (`showsCheckmark`) and "Option Icons".
- iOS: `Components/Picker/CPickerModel.swift`, `Components/Picker/CPickerView.swift`; since 0.7.26.
- Depends on: nothing.
- Expected behaviour:
  - `properties.showsCheckmark` (default `true`), `menu` mode: `false` leaves the mark off the
    selected option in the open menu.
  - In the open menu, an option's `icon` stands before its label.
  - The selected option's `icon` takes the place of the indicator on the closed button, in the
    indicator's size and colour (`indicatorSize`, `indicatorColor`), whatever `showsCheckmark`
    is. An option without an icon shows the indicator. An empty `indicator` (`""`) shows
    neither.
  - Fixed iOS bug: up to the first 0.7.26 commit iOS put the option icon on the button only
    with `showsCheckmark: false`; with the default the indicator stayed.
  - The gap between label and indicator is exactly `indicatorSpacing` (default 6). iOS 0.7.26
    redraws the symbol into a plain image for this; it moved the indicator by up to 3 pt.
- Android today (verified by reading code): missing. `PickerProperties` has no
  `showsCheckmark` (`core/model/ComponentProperties.kt:334-346`). The pull-down look always
  shows the indicator (`eng/render/components/ControlKinds.kt:400`) and its menu puts a check
  in the leading slot and never shows option icons (`ControlKinds.kt:432-441`). The plain menu
  mode shows option icons and always a trailing check (`ControlKinds.kt:358-362`), with a fixed
  `unfold_more` symbol on the button (`ControlKinds.kt:349-353`). Not checked: whether the
  Material glyph's side bearing makes the gap wider than `indicatorSpacing`.
- Implement in: `PickerProperties` and its decoder; `PullDown` (`ControlKinds.kt:384-445`):
  resolve the selected option's icon before the indicator glyph, show option icons in the
  leading slot and the check only when `showsCheckmark != false`; the menu mode block
  (`ControlKinds.kt:337-370`) the same.
- Proof: no fixture. iOS tests `Engine0726Tests.testSelectedOptionIconReplacesTheIndicatorWithTheCheckmark`
  and the `showsCheckmark: false` picker tests. Add a renderer test: options with icons, once
  with the default and once with `showsCheckmark: false`; the closed button shows the selected
  option's icon both times, an option without an icon shows the indicator, and only the second
  menu has no check.
- Status: open

---

## Part C. Operations and queries

### 13. `app.operations` and the operation runner

- Spec: `docs/operations.md`, "Defining operations" and "Paging".
- iOS: `DSLModels/Operation.swift`, `DSLModels/App.swift`, `Operations/OperationRunner.swift`,
  `App8/App8.swift` (`operations.define`); since 0.7.26.
- Depends on: nothing.
- Expected behaviour:
  - `app.operations` is a map from name to operation: `method` (default `GET`), `url`
    (required), `headers` (values accept expressions), `body` (any JSON, expressions resolve at
    any depth; not sent with `GET`), `result` (expression, default the whole response body),
    `paging` (`size`, default 20; `next`, an expression), `itemId` (default `"id"`).
  - Expressions in an operation see `params` (the inputs), `page` (paged operations only:
    `cursor`, `null` on the first page; `size`; `index`, 0-based) and the app's variables.
    They never see a screen's variables. `result` and `paging.next` also see `response`
    (`{ status, body, headers }`, as for `request`).
  - An expression that has no value (a missing key) is `null`, not its own text.
  - Every call goes through the host's `prepareRequest` hook with the same timeout, success
    (2xx) and error rules as the `request` action.
  - The answer of one call: the response, the `result` (null on failure), and the next cursor.
    A `next` that is `null`, missing or an empty string means this was the last page.
  - An unknown operation name logs a warning (`operation.unknown`) and answers like a network
    failure: status 0, no result.
  - Engines that do not know `operations` ignore the key.
- Android today (verified by reading code): missing. `App` has no `operations`
  (`core/model/App.kt:6-25`); the key is ignored. The `request` action already builds and
  sends calls through `prepareRequest` (`eng/actions/ActionDispatcher.kt:276-312`,
  `eng/runtime/App8Runtime.kt:103-116`).
- Implement in: `core/model/App.kt` (an `Operation` model and decoder);
  a new `eng/runtime/OperationRunner.kt` owned by `App8Runtime`, reusing `resolveDeep`, the URL
  and method checks of `request` and `runtime.send`. Context: `VariableContext(appStore)`
  overlaid with `params`, `page`, then `response`.
- Proof: fixture `QueryList` (its `app.json` defines `listMembers` with paging and `setMuted`;
  needs the conformance mock server). iOS test `OperationTests.testUnknownOperationRunsOnError`.
- Status: open

### 14. Query variables

- Spec: `docs/operations.md`, "Queries".
- iOS: `Operations/QueryRegistry.swift` (`QueryValue`, `Query`, `QueryRegistry`),
  `Variables/Models/VariableDefinition.swift` (`query`), `App8/App8Service.swift`
  (`defineAppVariables`), `Components/CBaseViewModel.swift` (screen and component
  variables); since 0.7.26.
- Depends on: 13.
- Expected behaviour:
  - A variable with `query: { operation, params, load }` holds an object:
    `data`, `status` (`idle`, `loading`, `loaded`, `failed`), `isLoading`, `isRefreshing`,
    `isLoadingMore`, `hasMore`, `error` (`{ status, body }` or null).
  - It is defined with the idle value first. After every variable of the scope exists, the
    query starts, because `params` may read the other variables.
  - `load: "auto"` (default) loads the first page at once and again whenever a resolved param
    changes. iOS watches only the variables that the params read (bulk changes count), and
    compares resolved params before reloading. `load: "manual"` stays `idle` until
    `reloadQuery`.
  - Changed params start over: `data` becomes null, `status` `loading`, the cursor and page
    index reset. Every first-page load has a generation number; an answer of an older
    generation is dropped. So a late answer to old params never shows.
  - First page success: `data` = result, `status` `loaded`, `hasMore` = a next cursor exists,
    `error` null. For an array result, items whose `itemId` value repeats an earlier item of
    the same page are dropped; items without that key are kept.
  - First page failure without data: `status` `failed`, `error` set, `data` null.
  - A refresh (reload while data exists): `isRefreshing` true, `data` kept. Success replaces
    `data`. Failure keeps `data`, sets `isRefreshing` false and `error`; `status` stays
    `loaded`.
  - A query is a screen, component or app variable and lives as long as its scope. Answers
    for a scope that is gone are dropped. A query is found by name from a scope and its
    parents (an app query is found from a screen).
  - Signal for the refresh control: an event each time a first-page load or refresh ends.
  - Earlier engines leave the variable empty.
- Android today (verified by reading code): missing. `VariableDefinition` has no `query`, and
  decoding ignores unknown keys (`core/vars/Definitions.kt:76-117`,
  `eng/runtime/App8Runtime.kt:391-401`), so the variable is an object with value null.
  Variables are defined in three places: app (`App8Runtime.kt:356-360`), screen
  (`eng/render/ScreenSession.kt:102-121`) and component (`eng/render/RenderNode.kt:205-212`).
  The store has a change publisher (`anyVariableChanged`) and the parent link
  (`getParentStore`) needed here (`core/vars/VariableStoreProtocol.kt`).
- Implement in: `VariableDefinition` (add `query` and keep it through `withResolvedValue`);
  a new `eng/runtime/Queries.kt` with `Query` and a registry on `App8Runtime`; start queries
  after `defineVariables` in the three places above; stop a screen's queries in
  `ScreenSession.dispose` (`ScreenSession.kt:75-81`). Run network work on
  `runtime.actionScope`.
- Proof: fixture `QueryList` (states `loaded`, `loading`). iOS tests
  `OperationTests.testLoadsTheFirstPageAndFeedsTheList`,
  `testChangedParamsStartOverAndDropTheOldAnswer`,
  `testFailureShowsTheErrorStateAndAFailedRefreshKeepsTheItems`, `testManualQueryWaitsForReload`.
- Status: open

### 15. `runOperation` action

- Spec: `docs/operations.md`, "runOperation".
- iOS: `DSLModels/Action.swift` (`operation`), `Components/CBaseViewModel.swift`
  (`runOperation`); since 0.7.26.
- Depends on: 13.
- Expected behaviour:
  - `{ type: "runOperation", operation, params, resultVariable, onSuccess, onError }`.
    `params` values are resolved in the action's scope when the action runs.
  - Asynchronous; the action list goes on at once. Lifetime as for `request`: after the
    screen is gone, `resultVariable` is still written when it is an app variable, and the
    callbacks do not run.
  - On a 2xx answer, `resultVariable` receives the result (not the whole response), then
    `onSuccess` runs with `result` and `response` in scope.
  - On any failure `onError` runs with `response` in scope. An unknown operation fails with
    status 0.
  - A paged operation returns its first page.
  - Without `operation`: a warning, nothing runs.
- Android today (verified by reading code): missing. `Action.Type` has no `runOperation`
  (`core/model/Action.kt:112-126`); the decoder maps it to `unknown`
  (`Action.kt:158-164`), and the dispatcher skips it with `action.unknown`
  (`eng/actions/ActionDispatcher.kt:254`).
- Implement in: `Action.Type` and the action model (`operation`, reuse `params`,
  `resultVariable`, `onSuccess`, `onError`); `ActionDispatcher`, next to `request`
  (`ActionDispatcher.kt:211`, copy the lifetime logic of `:290-311`).
- Proof: fixture `QueryList` (state `muted`: the mute button runs `setMuted`). iOS test
  `OperationTests.testRunOperationThenPatchChangesOneItemAndKeepsTheStatus`.
- Status: open

### 16. Array actions on a query variable, and `patchArrayItem`

- Spec: `docs/operations.md`, "Changing items" and "patchArrayItem"; `docs/actions.md`,
  "Array action rules".
- iOS: `Variables/Actions/VariableActionHandler.swift` (`arrayValue`, `writeArray`,
  `handlePatchArrayItem`), `DSLModels/Action.swift` (`set`, `patchArrayItem` in
  `isVariableAction`); since 0.7.26.
- Depends on: 14.
- Expected behaviour:
  - `toggleArrayValue`, `appendToArray`, `incrementArrayItem`, `insertArrayItem`,
    `upsertArrayItem`, `removeArrayItem` and `patchArrayItem` on a query variable read and
    write the array in its `data`, and keep every other field (`status`, `hasMore`, …) as it
    is. A value counts as a query value when it is an object with `status`, `hasMore` and
    `isLoadingMore`.
  - `patchArrayItem`: `{ variableName, matchBy, value, set }`. `value` may be an object, in
    which case its `matchBy` key is used. Every element that is an object and whose `matchBy`
    key equals the value (same comparison as the other array actions) gets the `set` fields
    merged in; its other fields stay. `set` values resolve at any depth. No match, or a null
    key: nothing is written. Missing `variableName`, `matchBy` or `value`: the action fails
    with an error, as other array actions do.
  - A null or unset variable counts as an empty array.
- Android today (verified by reading code): missing. There is no `patchArrayItem`
  (`core/model/Action.kt:112-126`). The array handlers read and write the variable itself
  (`core/vars/actions/VariableActionHandler.kt:88`, `:126`, `:180-186`), so on a query value
  (an object) they fail with a type mismatch.
- Implement in: `VariableActionHandler`: one `arrayValue` / `writeArray` pair used by every
  array handler, and `handlePatchArrayItem`; the action model (`set`) and the dispatcher's
  list of variable actions (`eng/actions/ActionDispatcher.kt:193-196`).
- Proof: fixture `QueryList` (state `muted`). iOS test
  `OperationTests.testRunOperationThenPatchChangesOneItemAndKeepsTheStatus`.
- Status: open

### 17. `reloadQuery` and `loadMore` actions

- Spec: `docs/operations.md`, "reloadQuery" and "loadMore".
- iOS: `Components/CBaseViewModel.swift` (`.reloadQuery, .loadMore`),
  `Operations/QueryRegistry.swift` (`reload`, `loadMore`); since 0.7.26.
- Depends on: 14.
- Expected behaviour:
  - `reloadQuery { variableName }`: re-resolve the params and load the first page again,
    keeping `data` until the answer replaces it (a refresh, see entry 14). On a query with no
    data yet (for example `idle`), it is a first load with `status` `loading`.
  - `loadMore { variableName }`: load the next page. Nothing happens when there is no next
    cursor, a page is already loading, `status` is not `loaded`, or a refresh is running.
    While it runs, `isLoadingMore` is true. Success appends the new items to `data`, minus
    items whose `itemId` value is already in `data`; sets `hasMore` from the new cursor and
    clears `error`. Failure keeps `data`, `hasMore` and the cursor and sets `error`, so the
    next attempt asks for the same page. A first-page load that starts meanwhile drops the
    page's answer.
  - `page.index` grows by one for every loaded page.
  - The query is looked up from the action's scope up through its parents. A name that is
    not a query logs a warning and does nothing.
  - `loadMore` reports whether it started a load; the collection uses that (entry 21).
- Android today (verified by reading code): missing; both are skipped as unknown action types
  (`core/model/Action.kt:158-164`, `eng/actions/ActionDispatcher.kt:254`).
- Implement in: `Action.Type`, `ActionDispatcher`, and `Query.reload()` / `Query.loadMore()`
  from entry 14.
- Proof: iOS test `OperationTests.testLoadMoreAppendsOnceAndSkipsRepeatedItems`. No fixture
  uses these actions directly; add an engine test.
- Status: open

---

## Part D. Collections

### 18. `pagination` is on by default, and `pagination.screens`

- Spec: `docs/collections.md`, "Pagination".
- iOS: `Components/Collection/CCollectionModel.swift` (`Pagination.screens`, `isOn`),
  `Components/Collection/CCollectionView.swift` (`loadMoreIfNearEnd`),
  `Components/Collection/CCollectionViewModel.swift` (`handleLoadMore`); since 0.7.26.
- Depends on: nothing.
- Expected behaviour:
  - `pagination` is on whenever it is present, unless `enabled` is `false`.
  - Loading starts when the distance from the end of the content is less than the threshold:
    `screens * the collection's own height` when `screens` is set, else `threshold * 44`
    points (`threshold` default 5).
  - For a list of `data`, `onLoadMore` runs. For a list of a query, see entry 21.
  - Horizontal collections do not load more (web skips them; iOS measures the vertical
    offset only).
  - Fixed iOS bug: up to 0.7.25 iOS loaded more only with an explicit `enabled: true`.
- Android today (verified by reading code): same bug. `ScrollEffects` takes pagination only
  when `enabled == true` (`eng/render/components/CollectionKind.kt:633`). `screens` is not
  decoded (`core/model/ContainerContents.kt:262`, `:370`). The threshold is
  `threshold * 44` (`eng/render/collection/CollectionPlan.kt:398`). The effect fires once each
  time the end comes near and re-arms when the row count changes (`CollectionKind.kt:639-659`).
- Implement in: `CollectionProperties.Pagination` (add `screens: Double?`, an `isOn` that is
  `enabled != false`); `CollectionPlan.nearEnd` (take the viewport height in points);
  `ScrollEffects`.
- Proof: fixture `QueryList` (`"pagination": { "screens": 0.5 }` without `enabled`). Add a
  renderer test with `pagination: {}` and a `data` list.
- Status: open

### 19. A collection fed by a query, with loading, empty and error states

- Spec: `docs/operations.md`, "Queries in collections"; `docs/collections.md`,
  "Empty / Loading / Error States".
- iOS: `Components/Collection/CCollectionModel.swift` (`query`),
  `Components/Collection/CCollectionViewModel.swift` (`observeQuery`, `showQueryStatus`,
  `refreshData`, `queryName`), `Components/Collection/CCollectionView.swift` (state views);
  since 0.7.26.
- Depends on: 14.
- Expected behaviour:
  - `properties.query` names a query variable and replaces `data`. It may be an expression
    that gives the name (`"{{tab == 'mine' ? 'myMembers' : 'members'}}"`); the list follows
    when the name changes.
  - The items are the query's `data` (null shows no items). `groupBy`, `templateKey` and
    templates work as with `data`.
  - What shows:

    | Query | Shown |
    |-------|-------|
    | `status` `loading` | `loadingState`; without one, an empty list (never `emptyState`) |
    | `failed`, no data | `errorState`; without one, `emptyState` |
    | loaded, no items | `emptyState` |
    | loaded, with items | the items |
    | `idle` | an empty list, no `emptyState` |

  - A state view replaces the list and is laid out in the collection's frame.
  - `emptyState` for a list of `data` keeps its old rule: it shows when `data` is an empty
    array.
  - With `sectionDefinitions`, the sections supply the items and `query` only drives refresh
    and paging. The state views are not used.
- Android today (verified by reading code): missing. `CollectionProperties` has no `query`
  (`core/model/ContainerContents.kt:237-254`). `loadingState` and `errorState` are decoded
  (`ContainerContents.kt:341-343`, `:461-463`) but nothing renders them; only `emptyState`
  shows, whenever all sections are empty (`eng/render/components/CollectionKind.kt:347-351`,
  `:365-371`). So a loading query list would show `emptyState`.
- Implement in: `CollectionProperties` (`query`); `CollectionModel.buildSections`
  (`eng/render/collection/CollectionModel.kt:68-88`): read `data` of the named query when
  there are no `sectionDefinitions`; `CollectionKind` (`:347-351`): pick the state view from
  the table above. Reuse `EmptyState` for all three views.
- Proof: fixture `QueryList` (scenarios `loading`, `empty`, `broken`). iOS tests
  `OperationTests.testEmptyStateWaitsForTheAnswer`,
  `testFailureWithoutAnErrorStateShowsTheEmptyState`,
  `testFailureShowsTheErrorStateAndAFailedRefreshKeepsTheItems`.
- Status: open

### 20. Pull to refresh reloads the query and spins until the answer

- Spec: `docs/collections.md`, "Pull to Refresh"; `docs/operations.md`, "Queries in
  collections".
- iOS: `Components/Collection/CCollectionView.swift` (`handleRefresh`),
  `Components/Collection/CCollectionViewModel.swift` (`handleRefresh(done:)`); since 0.7.26.
- Depends on: 17, 19.
- Expected behaviour:
  - On a list of a query, pulling reloads the query (entry 17) and the control spins until
    that load ends, success or failure. `onRefresh` runs as well.
  - On a list of `data`, `onRefresh` runs and the control stops at once (as before).
  - With `sectionDefinitions` and `query`, the pull reloads the query too.
- Android today (verified by reading code): the control never spins.
  `PullToRefreshBox(isRefreshing = false, …)` only dispatches `onRefresh`
  (`eng/render/components/CollectionKind.kt:458-462`).
- Implement in: `CollectionKind`: `isRefreshing` from the query's `isRefreshing` (or a local
  flag cleared by the query's "load ended" event, as iOS does), `onRefresh` reloads the query,
  then dispatches `onRefresh`.
- Proof: fixture `QueryList` (`pullToRefresh: true`). Add a renderer test that the indicator
  stays until the answer arrives.
- Status: open

### 21. A query list pages, and a short page loads the next one

- Spec: `docs/operations.md`, "Queries in collections" ("That includes a page too short to fill
  the list: the next one is asked for at once").
- iOS: `Components/Collection/CCollectionViewModel.swift` (`handleLoadMore`, `isFedByQuery`),
  `Components/Collection/CCollectionView.swift` (`loadMoreIfShort`, `rowsAtShortCheck`,
  `loadMoreIfNearEnd`); since 0.7.26.
- Depends on: 17, 18, 19.
- Expected behaviour:
  - Near the end (entry 18), a list of a query calls the query's `loadMore`. `onLoadMore`
    runs only when `loadMore` started a load.
  - After the rows change (and after layout), if the list is fed by a query, is not
    horizontal, has at least one row, and its content does not reach the threshold from the
    end, the next page is asked for at once. This repeats while pages stay short and
    `hasMore` is true.
  - iOS checks once for each row count, so a failed page is not asked for again and again;
    the next scroll tries again. A check that runs while the view is not on screen or has no
    height is forgotten and runs again later.
  - With `sectionDefinitions`, the query named by `query` still pages.
- Android today (verified by reading code): missing; there is no query. For a `data` list
  with `enabled: true`, the scroll effect already fires `onLoadMore` when the content is
  shorter than the viewport, and again whenever the row count changes
  (`eng/render/components/CollectionKind.kt:639-659`). Not checked on a device.
- Implement in: `ScrollEffects` (`CollectionKind.kt:628-660`): when the list has a query,
  call its `loadMore()` and dispatch `onLoadMore` only if it returned true. Keep the
  per-row-count arming, which already gives the "once for each number of rows" rule.
- Proof: fixture `QueryList` (the next page loads near the end). iOS tests
  `OperationTests.testLoadMoreAppendsOnceAndSkipsRepeatedItems`,
  `testAShortFirstPageLoadsTheNextOne`.
- Status: open

### 22. Section `key` as an expression

- Spec: `docs/collections.md`, "Multiple Independent Sections" (the `key` row: "may be an
  expression, such as `"items-{{tab}}"`").
- iOS: `Components/Collection/CCollectionViewModel.swift` (`observeStaticSections`); since 0.7.26.
- Depends on: nothing.
- Expected behaviour:
  - A section definition's `key` that contains `{{` is resolved in the collection's scope and
    its text is the section key. The sections rebuild when a variable it reads changes.
  - The resolved key is used for `sectionLayouts`, `sectionHeaders`, `section.key` in headers,
    and as the section's identity for animated changes (entry 27).
- Android today (verified by reading code): missing. `buildSections` uses `def.key` as
  written (`eng/render/collection/CollectionModel.kt:78`). Lookups use `s.key`
  (`eng/render/components/CollectionKind.kt:267-268`,
  `eng/render/collection/CollectionModel.kt:156`). Section rebuilding already follows any
  variable read during `buildSections`, because it is a `derivedStateOf`
  (`CollectionModel.kt:64`); not checked whether `node.resolve` reads are snapshot-tracked
  for keys as they are for `data`.
- Implement in: `CollectionModel.buildSections`: resolve `def.key` with
  `node.resolveToString` when it contains `{{`.
- Proof: no fixture. Add a renderer test with `"key": "tasks-{{tab}}"` and
  `sectionLayouts["tasks-open"]`, then change `tab`.
- Status: open

### 23. `groupBy` inside a section definition

- Spec: `docs/collections.md`, "Groups inside a Definition".
- iOS: `Components/Collection/CCollectionModel.swift` (`SectionDefinition.groupBy`),
  `Components/Collection/CCollectionViewModel.swift` (`Section.definition`, `Section.id`,
  `entry(in:)`, `observeStaticSections`), `Components/Collection/CCollectionView.swift`
  (`sectionLayout(at:)`, header lookup); since 0.7.26.
- Depends on: 22.
- Expected behaviour:
  - A definition with `groupBy` (for example `"item.month"`) becomes one section per value, in
    the order in which the values first appear. Grouping works as the collection-level
    `groupBy`.
  - Each group's section key is the group's value; `section.key` in a header is that value.
    The group also remembers its definition's key.
  - `sectionHeaders` and `sectionLayouts` are looked up by the group's value first, then by
    the definition's key, then the default header or layout applies. So
    `"sectionLayouts": { "months": … }` sets the layout of every month.
  - A section's identity is `definitionKey/groupValue` for groups and the key for plain
    sections, because groups of two definitions may share a value. Use the identity for item
    keys, cell caches and animations, and the key for lookups.
  - An empty definition gives no group.
- Android today (verified by reading code): missing. `SectionDefinition` has no `groupBy`
  (`core/model/ContainerContents.kt:255`, decode `:353-357`). Each definition becomes exactly
  one section (`eng/render/collection/CollectionModel.kt:70-80`).
- Implement in: `SectionDefinition` and its decoder; `CollectionSection` (add `definition`
  and an `id`); `buildSections` (reuse `groupKey`, `CollectionModel.kt:112-124`); every lookup
  in `CollectionKind.styles` (`:263-273`), `headerTemplate` (`CollectionModel.kt:156`) and
  header rows; lazy-list keys from the identity (`CollectionPlan.rows`, `:259`).
- Proof: fixture `SectionCards` (a summary definition, then one with `groupBy`: June, May,
  April). iOS test `Engine0726Tests.testOneDefinitionSplitsIntoAGroupPerValue`.
- Status: open

### 24. `itemWidth: "auto"` and `"fill"` in section layouts

- Spec: `docs/collections.md`, "Auto-width items" (the bullet "It works for a collection whose
  own layout is horizontal and, since 0.7.26, for horizontal sections in
  `defaultSectionLayout` and `sectionLayouts`").
- iOS: `Components/Collection/CCollectionView.swift` (`buildHorizontalSection`,
  `cellsSelfSizeWidth(inSection:)`), `Components/Collection/CCollectionCell.swift`
  (`pixelCeil`); since 0.7.26.
- Depends on: nothing.
- Expected behaviour:
  - In a horizontal section of a mixed collection, `itemWidth: "auto"` makes each item as wide
    as its content (estimated `estimatedItemWidth`, default 80, before it is measured).
  - `itemWidth: "fill"` makes each item as wide as the section's width minus its insets.
  - A fixed template width still wins over both. Without any width the item is 120 wide.
  - iOS rounds a self-sized width up to the next device pixel, not the next whole point, so a
    long strip does not drift.
  - Up to 0.7.25 `"auto"` in a section was the default 120.
- Android today (verified by reading code): missing. `mixedStyle` sets
  `itemWidth = templateSize.first ?: config.itemWidth ?: 120.0` and never sets
  `selfSizingWidth` (`eng/render/collection/CollectionPlan.kt:209`). `itemWidth` is null for
  both `"auto"` and `"fill"` (`core/model/ContainerContents.kt:405-408`), so both become 120.
  The top-level horizontal layout already handles both (`CollectionPlan.kt:178`, `:370-374`).
- Implement in: `CollectionPlan.mixedStyle`, horizontal branch: `selfSizingWidth =
  config.itemWidthAuto`, `itemWidth = null` for auto; for fill, the section width minus
  insets. Check that the strip renderer (`eng/render/components/CollectionKind.kt:489`) uses
  `horizontalItemWidth` and the self-sizing path; not checked.
- Proof: fixture `SectionCards` (a chip row between the sections hugs its labels).
- Status: open

### 25. Section backgrounds (cards)

- Spec: `docs/collections.md`, "Section Backgrounds".
- iOS: `Components/Collection/CCollectionModel.swift` (`SectionBackground`, style pointer
  resolution), `Components/Collection/CCollectionView.swift` (`addSectionBackground`),
  `Components/Collection/SlidingCompositionalLayout.swift` (`belowHeader`,
  `SectionBackgroundView`); since 0.7.26.
- Depends on: 23 (layout lookup by group, then definition).
- Expected behaviour:
  - A section layout's `background: { style, padding }` draws one card behind all items of
    the section. `style` is a view style: `material` (fills, corner, outline, shadow, effects)
    and `alpha`. Style pointers resolve as for other styles.
  - Geometry: the card's edges sit at the section's `contentInsets` (left, right, and top
    below the header, bottom above the inter-section spacing). The items sit `padding`
    further in on each side. So `contentInsets` are outside the card and `padding` is inside.
  - The section header stays above the card and is not covered. The header lines up with the
    card's left and right edges, not with the items.
  - The card scrolls with the items and grows and shrinks with them. It takes no touches.
  - A section with no items draws no card.
- Android today (verified by reading code): missing. `CollectionLayout` has no `background`
  (`core/model/ContainerContents.kt:278-310`, decode `:397-425`).
- Implement in: `CollectionLayout` (`background` with a `ViewStyle` and `EdgeInsets`);
  `CollectionPlan.mixedStyle` and `rows` (`:198-286`): add `padding` to the item insets and
  keep the card rectangle per section; in `CollectionKind.Vertical`, draw the card as a
  material (`dslMaterial`) behind the section's rows. In a lazy list the rows of one section
  are separate items, so draw each row's slice of the card (top slice with the top corners,
  middle slices square, bottom slice with the bottom corners; a single row gets all four), or
  draw it behind the list from the measured row positions.
- Proof: fixture `SectionCards` (a grey card with 20 pt corners 16 pt beyond the rows of each
  month).
- Status: open

### 26. A section with no items and no header takes no space

- Spec: `docs/collections.md`, "Empty Sections".
- iOS: `UICollectionViewCompositionalLayout` behaviour; no dedicated code.
- Depends on: nothing.
- Expected behaviour: a section with no items and no header adds no height; its
  `contentInsets` and the inter-section spacing do not count.
- Android today (verified by reading code): supported. `CollectionPlan.rows` skips a section
  that produced no rows before applying its insets
  (`eng/render/collection/CollectionPlan.kt:279`).
- Implement in: nothing, unless the test fails.
- Proof: fixture `SectionCards` ("The empty definition takes no space"). Add a unit test of
  `CollectionPlan.rows` with an empty middle section that has insets.
- Status: open (test missing)

### 27. Animated changes

- Spec: `docs/collections.md`, "Animated Changes".
- iOS: `Components/Collection/CollectionChanges.swift` (new),
  `Components/Collection/SlidingCompositionalLayout.swift`,
  `Components/Collection/CCollectionView.swift` (`animateChanges`, `cacheKey(at:)`,
  `bindSections`), `Components/Collection/CCollectionViewModel.swift` (`identities(of:)`,
  `changesPosition`, cache by key); since 0.7.26.
- Depends on: 22, 23.
- Expected behaviour:
  - `properties.changes: { itemId, position, duration }`. Present means changes of the data
    animate; absent keeps today's behaviour.
  - Item identity: the value at `itemId` (a key path, default `"id"`) as text. An item without
    it is identified by its position (`@index`). A repeated identity is numbered (`id#1`,
    `id#2`) so all identities in a section are unique.
  - Each item keeps its cell (and its cell state) by section identity plus item identity, so
    rows enter (fade in), leave (fade out) and move to their new place. Cells of items that
    left are dropped after the animation.
  - Sections are matched by their identity (entry 23). Sections that are kept must stay in the
    same order; if they do not, or an identity repeats, the list changes without animation.
  - `position` is an expression giving a number, usually the selected tab's index. When a
    change both removes and adds whole sections and `position` changed, the removed sections
    slide out sideways and the added ones slide in: from the trailing edge when `position`
    grew, from the leading edge when it got smaller (mirrored in right-to-left layouts). The
    slide distance is the collection's width, with a fade. Other sections stay in place.
  - `duration` in seconds, default 0.3.
  - No animation for: the first items (the list had no items before), any change while the
    system asks for less motion (Android: animator duration scale 0, or the "remove
    animations" setting), and a change that reorders kept sections.
  - After an animated change, the visible cells get their new item data.
- Android today (verified by reading code): missing. `changes` is not decoded
  (`core/model/ContainerContents.kt:237-254`). Lazy-list keys already use `id` when every item
  has a distinct one (`eng/render/collection/CollectionPlan.kt:404-408`), but
  `Modifier.animateItem()` is applied only when swipe actions are set
  (`eng/render/components/CollectionKind.kt:452`), so nothing animates. The key is always `id`,
  never `changes.itemId`.
- Implement in: `CollectionProperties.changes`; `CollectionPlan.itemKeys` (identities from
  `itemId`, numbering repeats, as iOS `CollectionChanges.identities`); in `CollectionKind`,
  apply `Modifier.animateItem(fadeInSpec, placementSpec, fadeOutSpec)` with `duration` when
  `changes` is set and motion is allowed; for the sideways slide, compare the previous and the
  new section identities and `position`, and give rows of entering and leaving sections an
  enter / exit offset of plus or minus the width. Keep cell caches keyed by identity, not by
  index (`eng/render/collection/CollectionModel.kt:163-205`).
- Proof: fixture `QueryList` (`"changes": { "position": "{{team}}", "duration": 0.3 }`; see
  the note on this fixture below). iOS tests `CollectionChangesTests` (all five).
- Status: open

### 28. Auto-width items with several labels

- Spec: `docs/collections.md`, "Auto-width items"; release note "Auto-width items with several
  labels get the right width".
- iOS: `Components/Collection/CCollectionCell.swift` (`propagateContentHugging`); since 0.7.26.
- Depends on: nothing (entry 24 for sections).
- Expected behaviour: an auto-width item whose template has two labels in the same place (for
  example one per state, one hidden) is as wide as the wider label, and the narrower one
  stretches. iOS lowered horizontal content hugging inside such cells to 998, below the
  trailing constraints at 999, so the wider label decides.
- Android today: not checked. Auto-width items are measured with `selfSizingWidth` through the
  layout solver (`eng/render/collection/CollectionModel.kt:253-275`); whether two overlapping
  labels give the wider width was not read.
- Implement in: only if the test fails: the hugging priorities passed to the solver for
  self-sizing cells.
- Proof: fixture `SectionCards` (the chip row). Add a renderer test with a chip template that
  holds a long and a short label in the same place.
- Status: open

## Part E. Navigation (added after the first 0.7.26 commits)

### 29. App `background` behind every screen

- Spec: `docs/navigation.md`, "App background"; `docs/platforms.md` row "App `background`
  behind every screen (0.7.26)", Android column `planned`.
- iOS: `Navigation/AppBackgroundView.swift` (new), `DSLModels/App.swift` (`Background`),
  `App8/App8Context.swift` (`appBackground`), `App8/App8.swift` (resolved in `startApp` and
  `renderFlow`), `Modules/Root/App8RootViewController.swift`,
  `Navigation/TabBarScreenViewController.swift`, `Navigation/ModalViewController.swift`.
- Depends on: nothing.
- Expected behaviour:
  - `app.json` takes `"background": { "style": { "material": … , "alpha": … } }`. The
    material may be a pointer (`{ "id": "…" }`) to a `type: material` style entity.
  - It is drawn once, behind all screens, and does not move in transitions: a push, a pop,
    a back gesture and a tab switch slide or fade the screens over a still background.
  - A screen without a background of its own is clear and shows it. A screen with its own
    background covers it. The tab container, its navigation containers and empty tab
    placeholders are clear too.
  - A modal draws its own copy behind its screens, so a full-screen modal over a clear
    screen does not show the presenting screen through it.
  - Without the key nothing changes (screens keep the system background).
- Android today (verified by reading code at `60bd7b3`): missing. `App`
  (`core/model/App.kt:6-24`) has no `background`, so the key is dropped by the lenient decoder.
- Implement in: `App` and its decoder; the root composable of the flow host draws the
  resolved material (reuse the material renderer used for view styles) under the
  `NavDisplay`; screens without their own fill draw nothing; custom modals draw a copy under
  their content.
- Proof: fixture `AppBackground` (states `home` and `pushed`). iOS tests
  `AppBackgroundTests` (5 tests).
- Status: open

### 30. Transition springs follow UIKit

- Spec: `docs/transitions.md` and `docs/animations.md` (spring `damping`, `initialVelocity`,
  duration).
- iOS: `Navigation/Transitions/PropertyTransitionAnimator.swift` uses
  `UISpringTimingParameters(dampingRatio:initialVelocity:)` with the transition's duration.
  Measured on iOS 26: duration 0.3 s, damping 1, velocity 0.7 gives a CASpringAnimation with
  mass 1, stiffness 947.3 and damping 61.56 (`UIView.animate(usingSpringWithDamping:)`: 942.6
  and 61.40). With velocity 0 both give the same numbers; examples: 0.5 s / 0.8 gives
  stiffness 323.6, 0.35 s / 0.9 gives 587.1. UIKit chooses the stiffness so the spring is
  within about 0.001 of its end at the duration. iOS was not changed for this; the test
  `TransitionSpringTests.testTransitionSpringIsUIKitsSpring` pins it.
- Depends on: nothing.
- Android today (verified by reading code): different. `toTransitionSpec`
  (`eng/navigation/transitions/ResolvedTransition.kt:296-306`) uses ω = 4 / (ζ·duration), a 2%
  settle: for 0.3 s / damping 1 that is stiffness 178 against UIKit's 943, so the Android
  spring is about twice as slow. `initialVelocity` is not passed on. The built-in presets
  (`ResolvedTransition.kt:183-185`: scale/zoom/popup 0.82 over 0.5 s, cover/sheet 0.9 over
  0.5 s, shared 0.85 over 0.55 s) inherit the same difference.
- Implement in: `toTransitionSpec`: solve for the stiffness that brings the spring within
  0.001 of its end at `duration` for the given damping ratio and initial velocity (mass 1),
  and start the animation with that velocity.
- Proof: the iOS test above; an Android unit test that compares the stiffness for the cases
  listed (within 1%).
- Status: open

### 31. A button-started pop or dismiss plays the authored animation

- Spec: `docs/transitions.md`, "Interactive dismiss / pop", "Feel".
- iOS: `Navigation/Transitions/PropertyTransitionAnimator.swift` (`isFingerDriven`,
  `timingParameters(_:)`). Test `TransitionSpringTests.testButtonPopKeepsTheSpringWithInteractiveOn`.
- Depends on: nothing.
- Expected behaviour:
  - Only a transition that a finger started (the interactive gesture) ends with the
    ease-in-out settle over the rest of the `animation` duration.
  - A pop or dismiss started by a button, a backdrop tap or an action plays the transition's
    own `animation` (spring included), also when `interactive.enabled` is true.
  - Fixed iOS bug: up to 0.7.25 iOS used the ease-in-out for every reverse transition with
    `interactive` enabled.
- Android today (verified by reading code): stack pops play the authored keyframes
  (`StackTransitions.kt`), which matches. Custom modals do not: a non-gesture dismissal always
  runs a `FastOutSlowInEasing` tween of the duration clamped to 0.2-0.45 s
  (`eng/navigation/transitions/CustomModal.kt:96-101`), with or without `interactive`.
- Implement in: `CustomModal.kt`: for a dismissal that no drag started, animate with
  `transition.animation.toTransitionSpec()` (reverse keyframes); keep the ease-in-out only for
  the finish of a drag.
- Proof: no fixture; an engine test that dismisses with a button and checks the spec.
- Status: open

---

## Spec and implementation notes

Things that were unclear, or where the spec and the iOS code differ. Decide them with the
spec owner before or while implementing; until then follow the iOS code.

1. `QueryList` fixture description says "Changing the team slides the rows sideways". Both
   the iOS code (`CollectionChanges.replacesSections`) and the web code (`planChanges`) slide
   only when whole sections are replaced. The fixture's list has no `sectionDefinitions`, so
   its one section keeps its key. Also, changing the team changes the query's params, which
   sets `data` to null and shows `loadingState` first. So the slide the description promises
   is unlikely to happen on either reference. Check the reference captures before matching it.
2. Short pages (entry 21). The sentence sits under "Queries in collections" and iOS applies it
   only to lists fed by a query and not to horizontal lists. A list of `data` with
   `onLoadMore` does not get it on iOS. Android's current `onLoadMore` effect already fires for
   a short `data` list; keep or drop that on purpose.
3. Numbers that follow the screen (entry 7). iOS replaces strings by key name anywhere in a
   document, also outside layout and style objects (for example a key `size` inside a
   variable's `initialValue`), as long as the expression reads only `screen` or values
   computed from it. The spec lists the keys but does not say "anywhere". Match iOS.
4. Blur radius (entry 10). The spec defines the radius as a standard deviation, as in CSS.
   iOS approximates it by running the system blur to `radius / 30` of its full strength, and
   the web adds a saturation boost. The Android port should follow the web formula, which
   was matched to iOS.
5. Animated changes duration (entry 27). iOS changes the speed of the collection view's layer
   to stretch UIKit's 0.3 s batch update. That also changes the speed of every other animation
   inside that collection. This is an iOS side effect, not spec behaviour; Android should
   apply `duration` to the item animations only.
6. Corners (entry 8). The spec names corners `topLeft` and so on without saying what happens
   in right-to-left layouts. iOS and web keep them physical.

## Not covered by a fixture

Entries 1, 3, 4, 5, 7, 12, 17, 22, 28, 30 and 31 have no conformance fixture; they rely on the iOS
unit tests named in each entry and on new Android tests. Entry 6 is covered only for
`screen.width`; `screen.safeArea` has no fixture.

# Transition Rendering Architecture Audit

Date: 2026-12-23  
Branch: `feature/edit-17-category-layout`  
Media3 version in the app: `1.11.2`

## Current implementation findings

- The editor preview's `previewTransition()` animates the current canvas view. It does not decode and blend the outgoing and incoming clip frames together.
- The export path currently places the edited clips and split segments into one sequential `EditedMediaItemSequence`. Items in one sequence do not overlap in time.
- Existing per-item fade/slide/zoom/flash transforms affect frames belonging to one clip. They do not by themselves create a true clip-to-clip overlap.
- Internal scene-change detection has been removed. Auto Motion now generates one motion profile per imported clip. Auto Transition compares only the end frame of one imported clip with the start frame of the next.

## Media3 1.11.2 findings

1. `EditedMediaItemSequence` is sequential. Its items do not overlap.
2. `Composition` can contain multiple sequences that overlap in composition time. `VideoCompositorSettings.getOverlaySettings(inputId, presentationTimeUs)` can vary alpha, scale, position, and rotation over time.
3. `EditedMediaItemSequence.Builder.addGap(durationUs)` can align streams by adding a blank interval. An AndroidX Media3 contributor described a low-level transition layout using two sequences: sequence A contains clip A followed by a gap; sequence B contains a gap followed by clip B. A custom compositor-settings implementation controls each input during the overlap.
4. The workaround is not a high-level transition API. Media3's public Composition guide still lists crossfading video/audio tracks as unsupported. The low-level sequence/gap/compositor route therefore needs a working export prototype and must not be treated as production-ready without tests.
5. Media3's `CompositionPlayer` is experimental. Its current documentation lists single-sequence preview and a single video sequence plus one audio sequence as supported use cases, while multi-asset preview remains in active development. The 1.11.2 source exposes `setVideoGraphFactory`, and `MultipleInputVideoGraph.Factory` supports multiple video inputs, but that alone does not prove reliable transition preview on target devices.
6. Media3's current effect/shader interfaces do not provide a general custom GLSL shader that samples two independent video streams at once. Simple alpha/position/scale/rotation transitions are plausible with compositor settings; complex two-input wipes or shader transitions need a separate compositor implementation or a rendered intermediate segment.

## Recommended implementation sequence

### A. Platform-independent transition schedule

Create a pure Kotlin transition planner before changing the export path. It should calculate:
- each clip's source in/out range and timeline start/end;
- overlap start/end and duration for each adjacent clip pair;
- aligned sequence gaps and per-input visibility/alpha/transform;
- duration clamps for short clips;
- stable timing for image/video mixtures, split clips, playback speed, and 100+ clips.

Add unit tests for no-transition projects, one clip, mixed image/video, short clips, adjacent transitions, split segments, duration clamping, cumulative timeline offsets, and invalid/zero durations.

### B. Transformer export prototype

Use two short test clips first. Build two aligned video sequences with a single transition window and custom `VideoCompositorSettings`. Verify:
- both source frames are visible during the overlap;
- alpha/position/scale curves use composition timestamps, not clip-local timestamps;
- no black gap, duplicate frame, or unintended duration change appears;
- source audio remains continuous and synchronized;
- the output file is playable and its duration matches the planned timeline.

Only expand to more clips after this prototype passes.

### C. Preview prototype

Test the same Composition with `CompositionPlayer` and `MultipleInputVideoGraph.Factory`. Verify playback, pause, seeking, scrubbing, surface lifecycle, audio, and memory use. The app currently uses a single-video preview path, so preview integration requires an explicit architecture change; do not claim preview/export parity until the same transition schedule is rendered and compared in both paths.

### D. Fallback decision

If multi-sequence CompositionPlayer preview is unstable or unsupported on target devices, evaluate either:
- a synchronized dual-decoder EGL preview compositor; or
- rendering only the short transition windows to temporary clips and concatenating them during export.

Benchmark memory, export time, battery/thermal impact, cancellation, and temporary-file cleanup before choosing. Do not add a third-party paid SDK or cloud dependency.

### E. Catalog gate

Do not create or count the requested 400 transitions until the renderer is proven. Each catalog entry must map to a real, parameterized rendering configuration. Variations that only rename the same effect do not count as distinct transitions.

## Current status

- Architecture audit: complete.
- Internal scene-detection removal and clip-level Auto Motion refactor: committed separately on the active branch.
- Transition schedule model: implemented in `TransitionTimelinePlanner.kt`, with unit coverage for timing, clamping, and adjacent windows.
- Isolated video-only Media3 composition prototype: added in `TransitionVideoCompositionFactory.kt`. It builds a main video sequence plus an aligned incoming-video sequence and applies a time-based alpha ramp through `VideoCompositorSettings`.
- The prototype is not connected to `EditorActivity` and is not production export integration. It intentionally strips source audio from its video sequences; source-audio continuity, overlap/mixing, and sync still require a separate design and media-file verification.
- True overlapping transition preview: not implemented. Preview/export parity is not established.
- Prototype unit tests cover compositor alpha timing; CI validation is pending.
- Device verification: not performed.
- APK: not built.

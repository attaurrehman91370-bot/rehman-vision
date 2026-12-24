# Vision Craft Studio Completion Roadmap

Branch: `feature/edit-17-category-layout`
Application ID: `com.personal.aivideostudio`

This is the single source of truth for remaining implementation. A checkbox may be marked complete only after the feature is implemented, preview/export parity is checked where applicable, automated tests pass, and device verification is recorded where device behaviour matters. UI presence alone is not completion.

## 0. Rules and release gates
- [ ] Preserve application ID, signing compatibility, project lineage, and active branch.
- [ ] Keep dependencies, APIs, models, and services free for developer and user; no paid credits or subscriptions.
- [ ] No APK build until all implementation stages and final validation are complete and the user authorizes it.
- [ ] Heavy models stay outside the APK; download only after consent and cache for offline use.
- [ ] Make small changes; run focused tests and Android Lint after each meaningful change.
- [ ] Do not count manual user testing as development work or claim device verification before it occurs.

## 0.1 App-wide memory and hardware efficiency
- [ ] Apply mandatory rules in docs/MEMORY_EFFICIENCY_POLICY.md to every system and every new feature.
- [ ] Audit decoded bitmap/frame allocations, native codec buffers, audio buffers, caches, and concurrent jobs across the app.
- [ ] Add device-aware working-resolution and bounded cache/buffer budgets.
- [ ] Make media processing streaming/incremental; use disk-backed intermediates where appropriate.
- [ ] Add low-memory callbacks, cache eviction, cancellation, deterministic cleanup, and recoverable failure handling.
- [ ] Verify hardware codec capability checks and stable fallback; do not force software codecs without evidence they reduce total device load.
- [ ] Profile peak memory, CPU, heat, and export stability on representative low-memory Android devices.
- [ ] Verify 1,001+ clips and long media projects without an artificial clip-count cap or unbounded in-memory accumulation.

## 1. Baseline and code audit
- [x] Auto Reframe implementation and tracker tests exist.
- [x] Auto Motion has six categories with 150 parameterized profiles each.
- [x] Smart scene/image category classification is integrated using bundled ML Kit image labeling.
- [x] Animation catalog contains 250 presets (84 In, 83 Out, 83 Combo).
- [x] Video import MIME-type classification fix is committed.
- [x] Timeline scrubber live-seek and Auto Motion preview application changes are committed.
- [x] Latest recorded CI run 51241245078: Unit Tests and Android Lint succeeded.
- [ ] Recheck current branch head and latest CI before further implementation.
- [ ] Audit all renderer paths for preview/export parity and identify inactive or placeholder controls.
- [x] Removed internal scene-change detection from this app; `SceneChangeDetector` and its tests are deleted. No narration planner or Whisper files remain in the repository tree.

## 2. Core media and video pipeline
- [ ] Multi-image and multi-video project composition.
- [ ] Preserve imported order, source duration, frame rate, rotation metadata, and audio.
- [ ] Robust handling of mixed codecs, resolutions, orientations, and variable frame rates.
- [ ] Correct trim, split, delete, duplicate, replace, reorder, and freeze-frame behaviour.
- [ ] Correct clip-boundary handling with no unintended gaps or duplicated frames.
- [ ] Preserve original aspect ratio; no stretching or unintended cropping.
- [ ] Support long projects and 1,001+ clips with bounded memory, streaming processing, and temporary-file cleanup.
- [ ] Progress, cancellation, interruption recovery, and useful error messages.
- [ ] Preview and export use the same edit state and time mapping.

## 3. Six-track timeline and editing state
- [ ] Video, PiP Overlay, Voiceover, Music, SFX, and Text tracks.
- [ ] Track visibility and content reflect actual imported/applied media.
- [ ] Timeline playhead, preview seek, clip trim offsets, and playback speed stay synchronized.
- [ ] Scrubbing works while dragging and final seek is committed on release.
- [ ] Clip selection, multi-clip operations, and boundary selection are reliable.
- [ ] Undo/redo covers every supported edit and restores project state.
- [ ] Keyframes have correct time, interpolation, easing, and per-clip ownership.
- [ ] Timeline remains usable with long projects and TalkBack.

## 4. Auto Reframe and Auto Motion
- [x] Person-focused Auto Reframe implementation exists; no generic object tracking is intended.
- [x] No-person fallback is centered framing.
- [x] Per-clip tracking data and preview/export transform paths exist.
- [x] Auto Motion profiles: six categories × 150 parameterized profiles.
- [x] Smart visual-label category selection is integrated.
- [ ] Verify image and video analysis on representative real media and low-memory Android device.
- [ ] Verify tracking stability, missed detections, frame sampling, and cancellation.
- [ ] Verify Auto Reframe preview/export parity.
- [ ] Verify Auto Motion per-scene preview/export parity and no motion discontinuities.
- [ ] Wire Smart per-clip visual classification to actual clip-specific animation and FX selection/application.

## 5. Animations
- [x] Catalog currently contains 250 named presets.
- [ ] Verify each preset maps to meaningful distinct parameters, not name-only variants.
- [ ] Verify In, Out, and Combo timing and interpolation.
- [ ] Apply animations per clip/scene and persist them in project state.
- [ ] Smart mode chooses and applies a suitable animation per scene.
- [ ] Preview/export parity for all supported animation families.
- [ ] Add tests for catalog uniqueness, parameter diversity, timing, and renderer mapping.

## 6. Video Effects library
- [ ] Define clear effect categories and documented parameters.
- [ ] Implement 150 genuinely distinct functional effects per category; do not inflate counts with aliases.
- [ ] Every preset must map to a real renderer configuration with bounded parameters.
- [ ] Preview selection must be non-destructive; separate Apply and Reset actions.
- [ ] Persist effect stack and per-clip/per-scene scope.
- [ ] Smart Auto Motion selects and applies actual FX effects where appropriate.
- [ ] Preview/export parity for each effect family.
- [ ] Tests cover unique IDs, category counts, parameter diversity, renderer mapping, and persistence.

## 7. Transitions and Auto Transition
- [x] Removed internal scene scanning. Auto Motion now selects one motion profile per imported clip; Auto Transition compares adjacent clip boundaries only.
- [x] Audited Media3 1.11.2 transition APIs and documented the export/preview constraints in `docs/TRANSITION_RENDERING_AUDIT.md`.
- [ ] Implement at least 400 genuinely distinct parameterized transitions.
- [ ] Categorize transitions and expose searchable/selectable choices.
- [ ] Implement transition rendering rather than labels that reuse the same renderer.
- [ ] Auto Transition chooses from the full catalog using scene/clip context.
- [ ] Correct duration, overlap, boundary timing, and short-clip constraints.
- [ ] Preview/export parity for all transition families.
- [ ] Tests cover catalog integrity, transition timing, and renderer mapping.

### Auto Transition implementation audit · 2026-12-23
- Implemented in the current feature branch: 400 parameterized profiles (20 families × 20 profiles), five categories, search/picker, boundary-specific manual overrides, bounded auto-analysis with Fade fallback, overlap timeline planning, production Media3 compositor, and Flash family rendering.
- Implemented continuous embedded-audio preview/export for manually split source video. Export coalesces contiguous source ranges; preview uses a single audio-only player. Duplicate imports are now distinguished by clip instance.
- Added shared source-anchored speed-curve calculations for Montage, Hero, and Jump Cut across video export duration, speed-provider timing, transition source mapping, live preview playback/seeking, and continuous split-audio duration.
- Validation: CI run #958 passed Unit Tests and Android Lint on commit 922785b, before the later speed-curve and duplicate-import changes. CI run #989 is pending on head d0c3d10; its jobs and conclusion are not yet available. Do not treat the new changes as validated until CI passes.
- Still incomplete: Android 12/13 use sequential transition preview, so cross-version preview/export parity is not established. Duration-changing audio processors and rendered-media duration/sync checks need further modelling and validation. Device playback checks remain deferred.
- No APK was built and no Android manual/emulator tests were run for this work.

## 8. Audio and synchronization
- [ ] Music, SFX, and voiceover import and per-track controls.
- [ ] Split, trim, move, delete, duplicate, and volume per audio clip.
- [ ] Fade in/out, mute, and supported audio processing.
- [ ] Original video audio, music, SFX, and voiceover mix correctly.
- [ ] Sync remains correct during seek, speed changes, clip transitions, and export.
- [x] Coalesce manually split embedded audio from the same source into a continuous lane and calculate the visual hold needed when overlap-shortened video ends first (unit-tested planner; rendered verification pending).
- [ ] No audio drift, unintended silence, clipping, or repeated segments.
- [ ] Preview/export audio parity and tests.

## 9. Text, overlays, filters, and canvas
- [ ] Text/caption timing, fonts, alignment, outlines, shadows, and Urdu rendering.
- [ ] PiP/overlay positioning, opacity, blend modes, masks, and background removal.
- [ ] 50-filter library integrity, preview-before-apply, and export mapping.
- [ ] Canvas backgrounds and aspect-ratio handling preserve source media.
- [ ] Per-clip and project-level scope are explicit and persisted.
- [ ] Preview/export parity for all supported options.

## 10. Export engine
- [ ] 480p, 720p, 1080p, 2K, and 4K output where device encoders support them.
- [ ] Resolution, bitrate/quality, frame rate, orientation, and aspect ratio are respected.
- [ ] Hardware acceleration is capability-checked with safe fallback.
- [ ] All clips, transforms, Auto Reframe, Auto Motion, animations, effects, transitions, overlays, text, and filters render.
- [ ] Original audio, music, SFX, and voiceover are mixed and synchronized.
- [ ] Progress, cancellation, cleanup, recoverable errors, and output validation.
- [ ] Memory-safe operation on an 8 GB Android phone and graceful handling of lower available memory.
- [ ] Save completed exports to the expected MediaStore location and verify playable output.

## 11. Accessibility, performance, and reliability
- [ ] TalkBack labels, focus order, state announcements, and touch targets for all controls.
- [ ] No inaccessible unlabeled controls or duplicate announcements.
- [ ] Responsive tool opening, timeline rendering, and preview updates.
- [ ] No leaks, duplicate listeners, runaway handlers, or stale background work.
- [ ] Permission revocation, partial media access, missing files, and process recreation are handled.
- [ ] Storage pressure, low-memory conditions, and long-running export are handled.

## 12. Final validation and release gate
- [ ] Full Unit Tests and Android Lint pass on final commit.
- [ ] Regression suite covers import, playback, seeking, trim/split, timeline, Auto Reframe, Auto Motion, animation, effects, transitions, audio, and export.
- [ ] Representative real-media quality review is documented; no unsupported quality percentage claims.
- [ ] Device verification results are recorded separately from CI results.
- [ ] No placeholder controls, fake presets, or unimplemented advertised actions remain.
- [ ] All roadmap items are either verified complete or explicitly documented as blocked with reason.
- [ ] Only after all gates pass and the user authorizes it: build the upgrade-compatible APK.

## Current next implementation priority
1. Prototype a Media3 multi-sequence transition schedule for Transformer export using time-based `VideoCompositorSettings` and aligned gaps.
2. Prototype matching `CompositionPlayer` preview with `MultipleInputVideoGraph.Factory`; verify seeking, audio continuity, and low-memory behaviour before adopting it.
3. Compare preview and export frames, then choose a safe fallback if multi-sequence preview remains unstable.
4. Build the 400-transition catalog only after real transition rendering is proven; do not inflate counts with aliases.

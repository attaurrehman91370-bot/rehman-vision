# Auto Transition Rendering Audit

Date: 2026-12-23
Branch: `feature/edit-17-category-layout`
Media3: `1.11.2`

## Implemented

- `TransitionTimelinePlanner` plans the actual exported segment list, including imported image/video clips and manually split video segments. It clamps each overlap to the requested duration, configured maximum, and half of both adjacent segments.
- `TransitionVideoCompositionFactory` builds the production main video sequence and incoming-head overlay sequence. The same catalog evaluator supplies the incoming layer's alpha, scale, and position curves during export.
- Added `TransitionCatalog`: 20 rendering families × 20 parameter profiles = 400 unique transition definitions. Five categories expose 80 profiles each. IDs and names are stable, the picker supports category filtering and search, and tests compare multi-frame transform signatures to reject name-only aliases.
- Auto analysis samples bounded 512px frames and an 8×8 visual metric grid. It recommends a catalog profile from luminance, color, horizontal/vertical, and center/edge change. Ambiguous or unavailable analysis falls back to Fade. This is a low-resolution visual heuristic, not semantic scene understanding.
- Per-boundary transition names and durations are stored independently. Manual changes affect only the selected boundary, and regeneration preserves entries whose source is manual.
- Preview and export call the same catalog transform evaluator. The dual-decoder overlap preview is currently enabled only on Android 14+; Android 12/13 retain the sequential preview fallback.
- A dedicated white flash overlay is created in preview and export for the Flash family. Export bitmap selection resolves catalog profile names through `TransitionCatalog.find(...).familyId`, so entries such as `Flash · Balanced` receive the white overlay rather than the generic opacity bitmap. The white pulse uses the same centered triangular curve in preview and export.
- Export overlap windows shorten the visual timeline and do not extend audio lanes.
- For a manually split source video with embedded audio, export coalesces contiguous split ranges from the same imported source into one continuous audio-only Media3 sequence. Transition-adjusted starts of later video segments are not applied to the audio source ranges, avoiding duplicated/skipped audio samples in the export lane.
- The coalesced audio lane rebuilds its fade envelope across the complete source range, avoiding a fade-out at an internal split. If continuous embedded audio outlasts the overlap-shortened video, export appends a lossless PNG still of the final visual frame for the calculated audio tail. Independent Music and Voiceover timing is not extended by this visual hold.
- `TransitionSpeedTimeline` now models the existing Montage, Hero, and Jump Cut one-second speed phases against the original source clock. Video segment duration, the Media3 speed provider, transition overlap source mapping, split-preview overlap planning, live preview playback speed, project seeking, and coalesced embedded-audio duration use the same curve math. Manual splits therefore do not restart the speed curve at each segment.
- Split preview audio-player reuse is keyed by both URI and imported clip instance, so importing the same URI twice does not accidentally reuse the prior clip's audio clock. Active trim boundaries are refreshed during playback, and the preview ticker now respects the current clip's trim end.
- Export integrity checks inspect MP4 track presence, duration, requested output dimensions, continuous embedded-audio duration, and representative frame decoding before publishing. This is not a subjective quality score and does not prove sample-perfect audio sync. Export quality remains controlled by the user's selected resolution and encoder bitrate. Final Media3 export may encode audio; lossless final audio pass-through is not claimed.

## Automated coverage

- Catalog tests assert 400 unique IDs, 400 unique names, five categories, category counts, search, and 400 distinct multi-frame transform signatures.
- Auto suggestion tests cover high-luminance/color changes, dominant directional changes, center-weighted changes, ambiguous metrics, and legacy-name normalization.
- Compositor tests cover catalog transform parity, alpha timing, directional movement, zoom scaling, Flash alpha, hidden intervals, and unrelated inputs.
- Timeline tests cover empty/single/multiple clips, overlap bounds, short clips, adjacent windows, mixed durations, 100+ clips, invalid durations, and time-conversion overflow.
- Audio planner and envelope tests cover coalescing, source continuity, speed-adjusted durations, speed-curve phase continuity across splits, and fades only at the true source boundaries.
- Speed timeline tests cover constant-speed compatibility, all three curve families, source-time anchoring, inverse output-to-source mapping, and next-change scheduling. Split-preview planner tests cover curve-aware overlap timing. Split-audio policy tests also cover repeated imports as distinct clip instances.
- Unit Tests and Android Lint both passed on commit `d1ed3a53f39efd969428b36c537d0018a6fb9c38` (workflow run #955). The subsequent Flash bitmap-selection correction in `e79bcc026ccdb483910034805d581fd9e6a97cd2` still requires a fresh CI run.

## Remaining work

- Split-video preview now routes embedded source audio through one continuous audio-only MediaPlayer for the entire imported source. Both the outgoing and incoming split VideoViews are muted, the audio player is not restarted at split boundaries, and it is synchronized to the video clock with bounded drift correction. Pause/resume, source seeking, playback speed, clip fades/volume, mute, source changes, decoder errors, and Activity cleanup are handled. Unit tests cover the routing policy and drift threshold. Actual handset timing and audio-quality verification remain pending.
- Android 12/13 still use sequential preview, so preview/export parity is not established across all supported Android versions.
- Flash white-overlay export parity is implemented; the catalog-family bitmap-selection regression was corrected in commit `e79bcc026ccdb483910034805d581fd9e6a97cd2`. Re-run CI on this commit before treating the correction as validated.
- Device-level playback, rendered transition appearance, audio continuity/sync, low-memory behaviour, and final export need handset verification when the user is ready. Emulator tests remain intentionally skipped.
- The new speed-curve timeline integration still requires CI validation and rendered-media verification. Duration-changing audio processors (including silence removal and denoising/resampling paths) still need explicit output-duration modelling and rendered-media checks; do not assume their output duration equals the source range divided by playback speed.

## Release status

- Catalog and category/search implementation: committed, automated validation pending.
- Production overlap export: implemented, rendered-file/device validation pending.
- Continuous split embedded-audio export: implemented and unit-tested; actual rendered-media sync verification pending.
- Split preview audio continuity: implemented; unit-test coverage now includes source-anchored speed-curve overlap timing and duplicate-import identity. The latest changes require CI validation. Actual handset sync and media-format compatibility checks remain pending.
- Full preview/export parity: not complete across all supported Android versions because Android 12/13 still use sequential preview; Android 14+ use overlapping dual-decoder preview.
- Device validation: deferred by user.
- APK: not built.

## Follow-up validation hardening (2026-12-24)

- `TransitionCatalog.evaluate` now sanitizes NaN and infinite progress values to the initial frame before evaluating any transform. This prevents non-finite values from entering preview/export transformation matrices if an upstream progress calculation becomes invalid.
- Added stress coverage for all 400 catalog profiles at nine progress checkpoints, asserting finite alpha/scale/anchor values and their supported bounds. Added NaN and positive/negative infinity cases for every profile.
- Added a large mixed-duration timeline invariant test over 257 clips. It verifies exact total duration after overlaps, one overlay/window per transitionable boundary, ordered non-overlapping windows, matching overlay timing, and the half-adjacent-clip overlap limit.
- Added bounded duration-drift verification for continuous split embedded audio when no independent Music or Voiceover track is present. The 1,500 ms threshold is a coarse duration check, not sample-level A/V sync measurement.
- Workflow run #1011 was cancelled when a newer push superseded it. Latest head commit `28cd6e002c274663a84cfe806c4fc7a6d2e2f3a2` has validation run #1014 in progress. Do not mark this change validated until both Unit Tests and Android Lint complete successfully.

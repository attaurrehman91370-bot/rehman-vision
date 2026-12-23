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
- A dedicated white flash overlay is created in the transition preview for the Flash family. The export compositor currently renders the Flash profile's alpha curve but does not yet add the matching white flash overlay, so Flash preview/export parity remains open.
- Export overlap windows shorten the visual timeline and do not extend audio lanes.
- For a manually split source video with embedded audio, export coalesces contiguous split ranges from the same imported source into one continuous audio-only Media3 sequence. Transition-adjusted starts of later video segments are not applied to the audio source ranges, avoiding duplicated/skipped audio samples in the export lane.
- The coalesced audio lane rebuilds its fade envelope across the complete source range, avoiding a fade-out at an internal split. If continuous embedded audio outlasts the overlap-shortened video, export appends a lossless PNG still of the final visual frame for the calculated audio tail. Independent Music and Voiceover timing is not extended by this visual hold.
- Export integrity checks inspect MP4 track presence, duration, requested output dimensions, continuous embedded-audio duration, and representative frame decoding before publishing. This is not a subjective quality score and does not prove sample-perfect audio sync. Export quality remains controlled by the user's selected resolution and encoder bitrate. Final Media3 export may encode audio; lossless final audio pass-through is not claimed.

## Automated coverage

- Catalog tests assert 400 unique IDs, 400 unique names, five categories, category counts, search, and 400 distinct multi-frame transform signatures.
- Auto suggestion tests cover high-luminance/color changes, dominant directional changes, center-weighted changes, ambiguous metrics, and legacy-name normalization.
- Compositor tests cover catalog transform parity, alpha timing, directional movement, zoom scaling, Flash alpha, hidden intervals, and unrelated inputs.
- Timeline tests cover empty/single/multiple clips, overlap bounds, short clips, adjacent windows, mixed durations, 100+ clips, invalid durations, and time-conversion overflow.
- Audio planner and envelope tests cover coalescing, source continuity, speed-adjusted durations, and fades only at the true source boundaries.
- Current code is not considered CI-validated until Unit Tests and Android Lint both pass on the latest branch head.

## Remaining work

- Split-video preview now routes embedded source audio through one continuous audio-only MediaPlayer for the entire imported source. Both the outgoing and incoming split VideoViews are muted, the audio player is not restarted at split boundaries, and it is synchronized to the video clock with bounded drift correction. Pause/resume, source seeking, playback speed, clip fades/volume, mute, source changes, decoder errors, and Activity cleanup are handled. Unit tests cover the routing policy and drift threshold. Actual handset timing and audio-quality verification remain pending.
- Android 12/13 still use sequential preview, so preview/export parity is not established across all supported Android versions.
- Flash white-overlay export parity remains open.
- Device-level playback, rendered transition appearance, audio continuity/sync, low-memory behaviour, and final export need handset verification when the user is ready. Emulator tests remain intentionally skipped.
- Variable speed curves and duration-changing audio processors need additional timeline modelling and rendered-media checks.

## Release status

- Catalog and category/search implementation: committed, automated validation pending.
- Production overlap export: implemented, rendered-file/device validation pending.
- Continuous split embedded-audio export: implemented and unit-tested; actual rendered-media sync verification pending.
- Split preview audio continuity: not complete.
- Full preview/export parity: not complete.
- Device validation: deferred by user.
- APK: not built.

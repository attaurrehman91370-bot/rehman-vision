# Auto Transition Rendering Audit

Date: 2026-12-23
Branch: `feature/edit-17-category-layout`
Media3: `1.11.2`

## Current implementation

- `TransitionTimelinePlanner` plans the actual exported segment list, including manual video splits and imported image/video clips. It clamps overlap to the requested duration, configured maximum, and half of both adjacent segment durations. Overlap shortens the combined video timeline; it does not append time.
- `TransitionVideoCompositionFactory` builds the production main video sequence and a second incoming-head sequence. `EditorActivity.exportProject()` passes these sequences to the production `Composition` with time-based `VideoCompositorSettings`.
- Fade uses an incoming-layer alpha ramp over the stable main layer. Slide moves the incoming layer from the right edge to center. Zoom scales the incoming layer from 0.72 to full size. Flash uses the existing timed white bitmap overlay on the clip transition window.
- The transition name and duration are stored per boundary. Manually changing one boundary writes only that boundary's entry; other automatic/manual choices are retained.
- Auto analysis compares adjacent imported clip end/start frames and frames immediately around each saved video split. It uses bounded 512px frame sampling and an 8x8 metric grid; if frame extraction is unavailable it records a Fade fallback and marks analysis unavailable. This is a visual heuristic, not semantic scene recognition.
- Preview uses a dual-decoder overlap path on Android 14+ for imported clip boundaries and manually split video boundaries. It supports video/video, video/image, and image/video combinations. It falls back to the existing sequential preview on older API levels. Preview styles use matching Fade, Slide, Zoom, and Flash curves.
- For a manually split source video with embedded audio, export now coalesces adjacent split ranges from the same imported source into one continuous audio-only Media3 sequence. The sequence reads the original URI once across the combined source range; transition-adjusted starts of later split segments are not applied to audio, preventing the same source samples from being replayed at internal split overlaps. If adjacent split segments use different speed settings/curves, they remain separate processed lanes but the planner places them sequentially on the audio timeline rather than at overlapping video starts. No intermediate extracted audio file or pre-export lossy extraction is created. Separately imported Music and Voiceover tracks are not modified by this grouping path.

## Automated coverage

- Planner tests cover empty/single/multiple clips, overlap bounds, short clips, adjacent transition windows, mixed durations, 100+ clip timelines, invalid durations, and time conversion overflow.
- Compositor tests cover incoming alpha timing, Slide position, Zoom scale, hidden overlay intervals, and unrelated overlay inputs.
- Audio planner and embedded-audio policy tests cover timeline mapping, split-video routing, coalescing contiguous source ranges, and keeping different sources/discontinuous ranges/speed curves separate.
- Latest CI result must be checked against the current branch head before claiming validation.

## Remaining gates and known risks

- Device-level export, media-file playback, audio-sync, and preview lifecycle tests are intentionally deferred until the user is ready to test on the handset. They are not marked complete.
- The export compositor currently supports distinct Fade, Slide, and Zoom compositor curves; Flash uses the timed white bitmap overlay in the per-clip effects path. These paths still require rendered-file visual comparison to confirm no black frames, edge gaps, or double-applied transforms.
- The dual-decoder preview currently uses Android 14+ SurfaceView composition. Older supported Android versions use hard-cut preview; preview/export parity is therefore not established across the full minSdk range.
- Preview split-boundary timing and clip-level boundary timing are implemented separately and need automated state/timeline regression coverage.
- The new single-lane split-audio grouping prevents duplicated samples at internal split overlaps, but rendered-file verification is still required for exact audio/video sync, final duration, the audio tail relative to the shortened video timeline, speed curves, and duration-changing processors. The final export pipeline may encode audio, so do not claim lossless final export.
- The requested 400-entry transition catalog and category/search UI are not implemented. Do not count aliases or name-only variants as transitions.
- Export Flash, Slide, and Zoom still need representative encoded-output validation; preview alone is not evidence of export parity.

## Status

Production overlap export wiring: implemented, CI-gated.
Per-boundary manual settings: implemented, CI-gated.
Auto boundary analysis: implemented with heuristic metrics, CI-gated.
Split embedded-audio source continuity: coalescing implemented and unit-tested; rendered-media sync/duration verification pending.
Dual-layer preview: implemented for supported Android 14+ path, CI-gated.
400 distinct transition catalog: not implemented.
Device validation: deferred by user.
APK: not built.

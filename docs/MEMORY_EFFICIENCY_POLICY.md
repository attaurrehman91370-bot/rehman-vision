# Vision Craft Studio Memory and Hardware Efficiency Policy

Status: mandatory engineering policy for every existing and future app system.
Scope: import, thumbnails, preview, timeline, Auto Reframe, Auto Motion, effects, filters, transitions, audio, export, storage, and background work.

## Goal

Keep peak RAM, CPU, GPU, decoder, encoder, and storage pressure predictable. Prefer bounded-memory software architecture over retaining large media objects or launching many simultaneous jobs. Do not assume software execution is always cheaper than hardware acceleration: forcing software video codecs can increase CPU load, heat, battery use, and processing time. Use capability-checked hardware acceleration when it reduces total device load, with a safe fallback where supported.

## Mandatory rules

1. **Bound every buffer.** Every queue, frame cache, thumbnail cache, decoded-image collection, audio buffer, and pending-job list must have an explicit size or byte budget. Never retain a full project's decoded frames in RAM.
2. **Stream media.** Process video and audio incrementally. Read, transform, encode, and release frames/chunks instead of loading an entire video or export into memory. Use temporary files for intermediate data when needed, with deterministic cleanup.
3. **Limit concurrency.** Run memory-heavy image/video/ML operations sequentially by default. Any parallelism must be explicitly bounded and justified by measured device capacity. Avoid one coroutine/thread per clip for large projects.
4. **Decode at working resolution.** Read image bounds first, then decode near the actual preview/analysis dimensions. Do not decode a full-resolution image when a smaller proxy is sufficient. Preserve the original source and dimensions for final export.
5. **Reuse and release carefully.** Reuse safe scratch buffers where possible. Close streams, release MediaMetadataRetriever, codec, player, ML clients, and other native resources in finally/lifecycle cleanup. Recycle bitmaps only when ownership is clear and no view/renderer still uses them.
6. **Cache with budgets.** Use byte-sized LRU caches, not unbounded maps. Clear or shrink nonessential caches on memory pressure and when projects close. Do not cache decoded full-resolution frames.
7. **Adapt to the device.** Check available memory and device capabilities before selecting preview resolution, analysis sampling, cache budget, and export settings. Prefer a conservative mode on low-memory devices. Avoid brittle fixed assumptions based only on total installed RAM.
8. **Use hardware responsibly.** Query codec/encoder/decoder capabilities and supported sizes. Prefer the most stable low-resource path. Fall back when a hardware path is unsupported or fails. Do not force software decoding/encoding merely to satisfy a software-first slogan; compare CPU, memory, heat, and stability.
9. **Avoid duplicate work.** Debounce seeks and repeated analysis, cancel stale jobs, share immutable results, and never run overlapping analyses for the same clip without a clear need.
10. **Cancellation and recovery.** Every long-running operation must support cancellation, stop producing new buffers promptly, release resources, remove partial temporary output, and leave the project state recoverable.
11. **Graceful pressure handling.** Handle low-memory callbacks and allocation failures at safe operation boundaries. Reduce preview/analysis quality, evict caches, pause nonessential work, or ask the user to retry with lower export settings. Never swallow an error and continue with corrupted output.
12. **No artificial project-size cap.** Do not impose arbitrary clip-count limits. Scale with bounded working memory and disk-backed intermediates. If storage, duration, codec, or platform limits are reached, report the real constraint clearly rather than silently truncating or crashing.
13. **Preview/export parity.** Any proxy or reduced-resolution preview must use the same edit state, time mapping, transforms, and effect parameters as export. Export must read original media and render at the selected output quality.
14. **Accessibility remains responsive.** Background work must not block the main thread or TalkBack announcements. Progress updates should be throttled and meaningful.

## Required checks for each system

- Identify peak allocations, native buffers, cache ownership, and concurrent work.
- State the maximum working resolution and buffer/cache budget, with a device-aware reason.
- Verify streams and native resources are released on success, error, cancellation, and lifecycle changes.
- Test long projects (including 1,001+ clips) without an artificial count cap.
- Test low-memory behaviour, storage pressure, cancellation, and process interruption.
- Measure memory and processing time on representative devices; CI tests alone do not prove device memory safety.
- Verify output duration, frame order, audio sync, and preview/export parity after optimization.
- Record any hardware-specific fallback and its tested devices/codecs.

## Current known observations

- Auto Reframe image analysis currently downsamples large stills to a maximum edge of approximately 1,280 pixels and recycles its analysis bitmap.
- Auto Reframe video analysis samples at most 24 frames and recycles each extracted frame.
- These local safeguards do not prove whole-app memory safety. The editor, import thumbnails, effects, audio processing, transition composition, and export still require a complete allocation/concurrency audit.
- The transition composition prototype currently builds in-memory Media3 sequence descriptions and intentionally removes audio. It is not production-ready and must not be integrated until memory scaling, audio continuity, and preview/export parity are verified.

## Definition of done

A feature is not memory-safe merely because it compiles or passes unit tests. Mark it complete only after its resource budget is explicit, automated tests cover bounded behaviour and cleanup, and device profiling verifies acceptable peak memory and stability on representative low-memory Android hardware.
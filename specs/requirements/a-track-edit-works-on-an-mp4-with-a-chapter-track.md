# A track edit works on an MP4 with a chapter track

Task: DEB-11734

> Owner, 2026-12-30 (DEB-11734): a language edit on one `.m4v`'s only audio track (*none → fo*) failed on
> Apply. *"Most likely because of the filename. Let's figure out how to make files like this work as well."*

## Scope

Backend: the stream-copy remuxes behind the admin's track edits (`TrackCommandBuilder`, `FfmpegRunner`, the
stream removal in `MediaJobQueue`) and the language routes that answer for them (`TrackRoutes`, `MediaRoutes`,
`TriageRoutes`). Admin: the one message line the Tracks card already shows after Apply. MKV files keep today's
commands. Nothing here changes Ravilo or any field an installed client reads.

## What happens today

**The filename is not the cause.** The prod log for that Apply (30 Dec) shows ffmpeg opened the file and read
every stream. It then refused to write the output:

```
Stream #0:2[0x3](eng): Data: bin_data (text / 0x74786574)   handler_name: SubtitleHandler
[ipod @ …] Tag text incompatible with output codec id '98314' ([0][0][0][0])
Could not write header for output file #0 (incorrect codec parameters ?)
```

Stream 2 is the **chapter track** that HandBrake, iTunes and ffmpeg's own MP4 muxer write beside the chapter
list. ffmpeg reads it back as a `bin_data` data stream. Every non-MKV edit runs `ffmpeg -map 0 -c copy`, which
copies that stream as a stream. The `.m4v` muxer (`ipod`) and the `.mov` muxer cannot write a `text` data stream,
so they stop before the first byte. The `.mp4` muxer happens to accept it.

Reproduced on 2026-12-31 in the backend image (ffmpeg 5.1.9). A two-second synthetic `.m4v` with two chapters
and a name containing `ð`, `ú`, `. ` and spaces fails with the same error. The same file
remuxed with `-map 0 -map -0:d` succeeds, carries the new language tag, and keeps both chapters: the muxer writes
a fresh chapter track from the chapter list. The same failure hits `.mov`, the audio/subtitle reorder (which maps
`-map 0:d?` explicitly) and the stream removal (`-map 0 -map -0:N`).

**Nobody could see why.** `FfmpegRunner` reads only ffmpeg's stdout. The error goes to the container log, the
route answers `{"error": "ffmpeg failed"}`, and the admin shows *"Some changes failed — see details"*. The
owner was left to guess, and the guess was wrong.

## Decision

Data streams are dropped from an MP4-family remux rather than kept. The only data streams these files carry in
practice are the chapter track, which the muxer rebuilds from the chapter list, and camera timecode or telemetry
tracks, which neither Jellyfin nor Ravilo reads. Keeping them is what makes the write fail. No viewer can see the
difference, so this was decided in investigation (Bárður, 2026-12-31), not on an owner card.

## Requirements

**FR-1. An MP4-family remux leaves out data streams.** When the file's extension is `mp4`, `m4v` or `mov`
(any case), every stream-copy remux of it maps no data stream:
- the language edit and the default edit add `-map -0:d` after `-map 0`;
- the reorder leaves out `-map 0:d?`;
- the stream removal in `MediaJobQueue` adds `-map -0:d` beside its `-map -0:N`.

Chapters are not mapped by hand. ffmpeg copies the input's chapter list by default, and the result must still
carry it (see *Acceptance*). Every other extension, MKV included, keeps today's command byte for byte. The
admin's command preview shows the new command, because it is built by the same `TrackCommandBuilder` call.

**FR-2. The language tag names its stream by type, so dropping a stream cannot move it.** `-metadata:s:N`
counts *output* streams, so a data stream ahead of the audio would shift `N` onto the wrong stream once FR-1
drops it. The ffmpeg language edit targets the track by its type-relative specifier, which the track already
carries (`Track.specifier`, e.g. `0:a:0` → `-metadata:s:a:0`). Dispositions are already type-relative and are
unchanged. The removal's `-map -0:N` is input-relative and is unchanged.

**FR-3. A name the shell has to quote is still one argument.** The commands are already single-quoted with `'`
escaped (`WorkFiles`, `TrackCommandBuilder`). A test locks that in for a name with non-ASCII letters, an
apostrophe, `. ` and spaces: the input, the work file and the `mv` target each appear exactly once, quoted, in
every MP4-family command FR-1 changes.

**FR-4. A failed remux says why.** The remux commands send ffmpeg's stderr to the captured output (`2>&1`, as
the removal already does). When the run fails, the language route's 500 keeps `error` exactly as today (old
admin bundles read it) and adds `detail`: the last line of ffmpeg's output that is not blank and is not a
`-progress` key=value line, at most 300 characters. The Tracks card's failure message shows *"Some changes
failed — {detail}"* when `detail` is present, and today's text when it is not. The full output still goes to the
log at warn level.

## Acceptance

- `linuxX64Test`: command-shape tests for FR-1 to FR-3 (an `.m4v`, an `.mov`, an `.mp4` and an `.mkv` path),
  extending `WorkFilesTest`'s remux-command test or a new `TrackCommandBuilderTest`. The `.mkv` commands equal
  today's.
- `linuxX64Test`: the FR-4 last-line picker, given a captured ffmpeg failure with interleaved `-progress` lines.
- In the backend image, under a memory cap, the repro above: make a chaptered `.m4v` and `.mov` with
  `testsrc`/`sine` and an ffmetadata chapter file, run the language command the builder now produces, and read
  back with `ffprobe` that the exit is 0, the audio stream has the new language, and the chapter count is
  unchanged.
- On prod after a deploy, the owner's original Apply succeeds. That one is the owner's own retry, not a QA row.

## Non-goals

- Renaming, transliterating or otherwise touching a file's name.
- Running MP4 language edits in place. ffmpeg has no in-place MP4 edit, and a new tool would be a dependency.
- The AVI path (`an-avi-language-edit-offers-a-conversion-to-mkv.md`), which is refused before any write.

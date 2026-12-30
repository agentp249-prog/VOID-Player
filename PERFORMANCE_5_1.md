# VØID PLAYER 5.1 performance measurements

## Method

Android 17 Ink emulator, 720 × 1520, host GPU, four local test files and the existing guest profile. No physical phone was used. Each pass force-stopped the package, measured a process-cold activity launch with am start -W, waited six seconds and warmed Search → Library → Home once. After gfxinfo reset, the script replayed that trip five times with a 650 ms sleep following each tap. The delay spaces test inputs and is outside the application. The script then sampled dumpsys gfxinfo and meminfo. See the accompanying logs and PowerShell harness under evidence/v51. The harness is for this emulator geometry only.

| Build and pass | Cold launch ms | Frames | Janky frames | Frame p50 | Frame p95 | Slow UI thread | Total PSS KB |
|---|---:|---:|---:|---:|---:|---:|---:|
| 5.0 A | 2629 | 444 | 56 (12.61%) | 21ms | 61ms | 32 | 72078 |
| 5.0 B | 2902 | 622 | 177 (28.46%) | 28ms | 109ms | 114 | 79728 |
| 5.1 prototype A | 1702 | 30 | 22 (73.33%) | 85ms | 150ms | 21 | 79139 |
| 5.1 prototype B | 1145 | 30 | 24 (80.00%) | 85ms | 133ms | 24 | 71671 |
| 5.1 final A | 1830 | 30 | 24 (80.00%) | 48ms | 85ms | 23 | 76935 |
| 5.1 final B | 1139 | 30 | 24 (80.00%) | 42ms | 65ms | 23 | 75877 |

## Interpretation

V5 drew many decorative frames after every tap. The prototype removed the transitions and still rebuilt the tab host. That left only 30 measured frames in each prototype pass, many of them slow. The final implementation retains visited stacks, places only the active one and caps hidden navigation lifecycles at CREATED. Each stack keeps its scroll and query state. This trades some resident memory for less work on a repeat visit.

Frame counts differ drastically across builds. Comparing jank percentages alone would be misleading. Frame percentiles describe drawn frames, not tap-to-display latency. Cold launch figures include emulator scheduling and do not measure time until the library has finished loading. PSS is a single sample per run, insufficient to rule out leaks. The host load varied, the emulator network was disabled for offline checks and the emulator profile was reused. Treat these as smoke measurements. No 60 or 120 FPS guarantee follows from them.

## Synthetic catalog

Host JVM, shuffled 10,000-track data set with history. Three warm-ups and nine measured iterations per operation. Values are medians in microseconds. The baseline was saved from the prior V5 Gradle report. These are single-operation costs, excluding Compose, media scanning and disk I/O. Host load and process warm-up were not controlled across builds.

| Operation | V5 | V5.1 |
|---|---:|---:|
| construct | 6518 | 6315 |
| sort | 14242 | 12565 |
| search | 5716 | 4566 |
| group | 4217 | 3869 |
| recent | 7728 | 6885 |

The raw catalog measurements do not establish an across-the-board algorithmic speedup. The search changes avoid rerunning completed queries, cancel stale scans and combine grouped results with the matching song list. The Home recommendation sort evaluates each score once per item. Only the synthetic data exercise used 10,000 entries.

## Rendering and playback changes

* Cached draw brushes, seek strokes and waveform paths. Glass uses a translucent gradient without a live blur pass. The selected indicator changes in the input event.
* Low, Balanced, High and Ultra select particle budgets and minimum background update intervals. A 90-frame observation window lowers quality after sustained slow frames and restores it after sustained recovery. This heuristic uses frame intervals, not GPU counters. Android still controls actual screen resolution. Graphics controls do not resample music.
* The optional PCM peak meter uses sampled input when no processing is needed. The waveform visualizer still receives a signal buffer when enabled. No microphone input. No changes to file formats, effects or output rate.
* The reader uses a fixed enlarged text measurement for inactive rows. Only the paint opacity animates. This trades a second text measurement on visible rows for stable wrapping. Timing and seeking use Media3 and actual cached timestamps.
* Hidden tabs retain their composition, so data invalidations can still trigger work. The audio service intentionally continues during background playback. No sustained battery, thermal, shader compilation, refresh-rate or physical-device profiling was performed.

## Conclusions

The two final passes drew 30 frames each versus 444 and 622 in V5. Removing the decorative frames changed the workload. The median frame time went from 85 ms in each prototype run to 48 and 42 ms with retained stacks. This remains above the original 21 and 28 ms medians, which included hundreds of animated frames. Both final runs missed 24 of 30 deadlines. This does not demonstrate a stable 60 FPS or an instantaneous response. The final PSS samples were within the range of the original two samples.

For comparison, the first candidate JVM run recorded 8651, 17962, 5997, 4824 and 9041 microseconds for construction, sorting, searching, grouping and recent history. The spread between that run and the final measurements is a reason to avoid generalizing from a single JVM run.

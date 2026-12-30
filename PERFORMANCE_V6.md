# Tab switching on the Ink emulator

Android 17 x86_64, 720 × 1520, host GPU. Force-stop and launch via am start -W, wait six seconds, warm Search → Library → Home once, reset gfxinfo and run five more cycles with 650 ms between taps. Read dumpsys gfxinfo and dumpsys meminfo. The repeat followed additional app use with a different paused song. Results include emulator and host load.

| Metric | 5.2 | 6 first | 6 repeat |
|---|---:|---:|---:|
| Cold start, ms | 2741 | 2385 | 1922 |
| Frames flagged slow | 21/28 | 27/30 | 20/30 |
| Median frame, ms | 85 | 97 | 65 |
| 95th percentile, ms | 150 | 150 | 129 |
| Slow UI thread events | 21 | 27 | 20 |
| Slow bitmap uploads | 1 | 1 | 3 |
| Missed vsync | 6 | 12 | 5 |
| Total PSS, KB | 78122 | 79881 | 77974 |

Cold starts were shorter in both V6 runs. Median frame time worsened by 12 ms on the first run and improved by 20 ms on repeat relative to the single baseline. PSS varied by about 2 MB. UI thread delays remain frequent. Tab changes are discrete events with few rendered frames. These samples cannot establish sustained FPS, causation or battery impact. Stable 60 FPS remains unproven. Further profiling should trace composition, layout and draw on physical hardware with the same library and device temperature.

The app retains each visited tab and limits inactive lifecycles, switches directly without decorative tab transitions, uses tinted surfaces, batches queue submissions and performs network I/O and hashing on background workers. The comparison includes all version changes and does not isolate individual optimizations.


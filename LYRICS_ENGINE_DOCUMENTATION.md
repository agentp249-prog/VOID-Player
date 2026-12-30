# Lyrics storage and playback

## Reading a track

Media3 transitions trigger LyricEngine.switch. It clears visible text, cancels the old job and uses a generation number plus track ID to discard late updates. The Compose reader also requires the displayed track ID to match. A per-track mutex serializes resolution across playback and WorkManager. IO runs off the UI thread.

The engine migrates V2 imports on first access. Room schema 2 adds Sheet and task rows without rebuilding the old music tables. Sheet uses a composite key of track URI and version slot, with indexes for fingerprint, provider ID and file path. Each entry records title, artist, album, duration, format, retrieval time, offset, score, edit flag, source, rights label, byte count and SHA-256. The URI is checked against a fingerprint of file size and sampled audio-file regions. A unique matching fingerprint, duration and artist can relink a disappeared URI after a rescan. Ambiguous matches stay separate.

The first valid local version wins. Edits take priority on normal playback, followed by a manual provider selection, imports and the preferred format. Auxiliary translations and romanizations are selectable. The reader checks size and digest and reuses parsed text by digest. If no main version is available, accessible embedded tags and matching .lrc files under granted folder trees precede LRCLIB. Only explicit refresh bypasses a usable local match for a new lookup.

## Persistence

UTF-8 content lives in files/lyrics/synced, files/lyrics/plain and files/lyrics/user_edited. Metadata lives in Room. File names use SHA-256 of content with .lrc or .txt. AtomicFile writes are synced, verified and followed by a Room transaction. Old paths are removed only after their last reference disappears. Cache cleanup does not target these files. No age or size eviction runs on authorized saved texts. Private storage is subject to device free space. A process failure between file and database commits can leave an unreferenced file.

Edited copies have their own slot and require confirmation to replace. The manager can refresh or delete a track and confirms clearing the collection. Clearing disables automatic lookup. It leaves original audio and external sidecars intact, so those sources can be discovered on later playback. Authorized local copies can be exported or backed up with the Android document picker. Restore validates content hashes and audio identity and skips occupied slots. Backup ZIPs contain readable text and metadata. Keep them private. Provider results are excluded from export and backup. Uninstalling or clearing app data may remove the private collection.

## Timing

Verse.kt handles repeated timestamps, enhanced word positions, fractional seconds, global offsets, blank cues and Unicode. A binary search selects the last timestamp at or before the Media3 position plus track offset. Positive offsets advance display. Tapping a timed line converts back to player time. Text without usable timestamps stays scrollable without synthetic timing. The reader follows the media clock across seeks and speed changes. Scroll manually to suspend following and use Return to current line to resume.

WorkManager stores progress in Room, reuses the same resolver, works in bounded sessions and respects connectivity preferences. Pause cancels the scheduled worker while retaining pending rows. Resume schedules remaining work. Clear or delete only after checking the confirmation.

# V3 changes from V2

- Playback progress and lyric highlighting share the Media3 time source. Seek gestures use the current duration and update from controller events.
- On track changes, old lyrics disappear immediately. Generation and track checks protect state against late provider replies. Requests for the same track serialize.
- Duplicate and overlapping LRC timestamps are merged. Malformed times do not displace valid lines. Ambiguous versions are held for manual selection.
- Storage writes use a content hash, atomic file replacement and transactional references. Refresh leaves edits in separate slots. A cleared track no longer immediately reimports its sidecar during the delete operation.
- V2 imports are migrated on access. Room migration 1 → 2 adds lyric and sync data. The package and local certificate are unchanged.
- Home groups Listen, Albums and Playlists separately. Primary navigation stays available on top-level pages. The full player and reader collapse back to the previous screen.

TEST_REPORT.md distinguishes runtime observations from implementation review.

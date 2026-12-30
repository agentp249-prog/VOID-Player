# LRCLIB integration

Reviewed the [API documentation](https://lrclib.net/docs.txt), [developer terms](https://lrclib.net/developers/terms) and [site terms](https://lrclib.net/terms). The service and content rights are distinct. Only use automatic retention for an authorized library. There is no automatic rights registry or per-record expiry signal implemented. Disable retention and remove copies when your permission ends.

OkHttp uses HTTPS and normal certificate validation, URL-encoded GET parameters and no API key. Automatic lookup requires consent. Matching sends track title, artist, album when available and rounded seconds for supported durations. Fallback can derive title or artist from the filename. No audio is sent. The User-Agent contains the app version and a configurable public contact. The evaluation default references the bundled PROJECT.md. It is not a publicly reachable project URL. Supply a public contact under Lyrics settings before distribution.

| Route under https://lrclib.net/api | Behavior and checks |
| --- | --- |
| /get | Exact metadata lookup. A host probe returned record 6545461 with both formats. The app matched that ID automatically on Android. |
| /search | Structured search and q fallback. The title query returned 20 candidates including the test ID on the host. Manual search presents candidates for review. |
| /get/{id} | A host probe confirmed ID 6545461. The app verifies the ID before committing a selected match. |
| /get-cached | The probe returned 404 for the supported example and this route was absent from the reviewed API reference. Omitted from the request chain. |

Title, artist, album and duration carry 45, 32, 8 and 15 points. Weak title or artist evidence, conflicting edition markers, absent duration or differences over five seconds cap confidence below the automatic threshold of 88. Close competing search results with different content require manual choice. Scores are heuristic. The client spaces requests by at least 1.5 seconds, limits attempts, applies cooldowns and cancels obsolete calls. It remembers no-match results for a day and instrumental flags for a week. The counter measures requests dispatched, including failed attempts. Search previews and rejected matches are not added to the collection.

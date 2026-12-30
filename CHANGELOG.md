# 6.0.3 · In development

- Read the privacy policy in Settings. Account deletion explains how to remove Drive files separately.
- Distinguish disabled Drive API, organization restrictions and permission errors when Google identifies the cause.
- Display the installed version in About.

# 6.0.2 · Home navigation

Leaving Home for another tab closes Home subpages such as Settings. Returning to Home now shows the main screen. Library and Search retain their own navigation and scroll state.

# 6.0.1 · Library playback

- Keep ordinary library pages stable when listening events are recorded. History-based collections still update their rankings while the previous rows remain visible.
- Reuse the active Media3 queue for track changes when the song IDs and order match. Preserve the selected index with repeated tracks and rebuild the queue when it differs.
- Separate catalog filtering from history updates to avoid rebuilding the visible track list on every play.

# 6.0.0 · Connected Experience

- Replaced the separate tutorial with 12 contextual steps on live screens. Fresh installs choose Google, email or guest in the configured build. Existing users can replay from Settings.
- Added VØID Cloud, separate authorization, transfer queue, original audio, authenticated streaming, downloads, future additions by opt-in and portable snapshots. Firestore now accepts selected preferences from the client. Live Google testing remains outstanding.
- Updated Home, library filters, search, queue gestures, lyric emphasis, translucent controls, Rewind and Studio. Removed dismissal Undo. Retained the package and local data stores.

## 5.2.0 (10)

* Added a four-step guided welcome, with step progress, Back and Skip, accessible headings, reduced-motion support and a shortcut in Settings.
* Added silent practice controls for liking, switching songs and swiping to dismiss. Practice opening and closing the three-position lyrics drawer and selecting lines without changing playback.
* Retained optional music permissions, folder selection, guest access and live theme choices. Existing installations keep their setup status.

## 5.1.1 (9)

* Added Previous and a Like toggle to the mini-player. The heart shares the existing favorite setting and animation with Now Playing. An accessible checked state and a filled heart indicate a liked track.
* Added a two-row layout for limited width and large text. The playback buttons keep their 48 dp touch targets. Full-screen Previous retains the existing Media3 behavior.

## 5.1.0 (8) • Player refinement

* A committed sideways swipe stops playback and clears the queue immediately. Removed the queue snapshot, undo timer, toast-style action and hide-only setting. The previous hide-only preference is ignored. Closing Now Playing keeps the queue and audio intact.
* Removed the tab reveal overlays, selection tween, animated icon sizes and tab-specific horizon tween. The glass dock uses a translucent gradient, fine border and restrained shadow. Tab selection now has immediate feedback. Navigation within a tab retains its own transitions.
* Preserved separate tab stacks and saved input. Cached completed Home sections, collection rows and search results per screen. Search cancels outdated work and publishes a single matching response. Updated empty states, quick links and list keys. Home continues to show two playlist cards at most.
* Active lyrics use a 1.2× size, extra-bold weight and full contrast. Inactive lines reserve wrapping space. Word emphasis uses genuine cues, including equal-time multiline rows. A tap checks the active media ID. The concealed waveform and visualizer stop drawing under the full reader.
* Added adaptive graphics quality, adjustable particle density and independently controlled motion intensity. Removed the continuously blurred navigation layer. Preserved the album tint, cover transitions, favorite burst, visualizer, glass, waveform and drawer springs.
* Added a low-overhead peak meter for atmosphere-only audio analysis and combined playback state writes. Cached the seek rail stroke and reused the visualizer path. Reduced redundant Home ranking work.
* Account screens and the profile avatar share an auth observer. The local name and picture take priority over the signed-in name and HTTPS profile image. No changes to sign-in providers, Firestore rules, Room schema, application ID or signing identity.

## 5.0.0 (7)

* Added a three-position lyrics drawer, a gesture-dismissable mini-player, undo and hide-only playback.
* Hid app navigation and the Android navigation bar in the expanded player. System gestures can temporarily reveal Android controls.
* Added floating navigation, album tint, motion controls, transitions and an elastic seek thumb.
* Kept the package, database schema, account implementation and existing playback service.

# 4.0.1 · Code 6

- Google sign-in using Android Credential Manager and Firebase Authentication in configured builds.
- Guard against missing OAuth configuration and distinguish canceled sign-in from absent credentials.
- Preserves local playback and guest use.

# 4.0.0 · Code 5

- Home, Search and Your Library with separate stacks, profile drawer and local recommendations.
- Optional waveform with drag preview, haptics, classic rail, pause settling and reduced motion. Player and lyrics use the same Media3 clock.
- Swipe up on artwork for full-screen lyrics. Centered line following, word-level cues where supplied and manual scrolling.
- Optional account build and private on-demand Firestore snapshot. Offline guest mode stays independent.
- Reuses V3 Room schema 2 and the existing ink DataStore. No destructive schema changes.

See the archived V3 reports for prior behavior and evidence.

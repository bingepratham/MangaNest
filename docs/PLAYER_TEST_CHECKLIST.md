# MangaNest anime player – manual test checklist

Run each item once per source (Anizone, KickAssAnime, Anikoto). Tick as you go.

## Playback basics
- [ ] 1. Video starts; the artwork overlay disappears on the first frame
- [ ] 2. Play / pause from the centre button
- [ ] 3. Rewind / forward 10 s from the centre buttons (seek bubble shows)
- [ ] 4. Double-tap left / right seeks; repeated taps accumulate (+20 s)
- [ ] 5. Horizontal swipe seeks; preview shows, seek applies on release
- [ ] 6. Left-edge swipe changes brightness, right-edge swipe changes volume (level bars show)

## Tracks and quality
- [ ] 7. Audio sheet: Japanese first, then English; only the chosen row is ticked
- [ ] 8. Subtitle sheet: Off first, then Japanese, English, others; no language codes
- [ ] 9. Subtitle look is identical on every source (CC sheet → Subtitle appearance)
- [ ] 10. Subtitle settings survive a full app restart
- [ ] 11. Quality sheet: choose Auto → only Auto ticked; choose 720p → only 720p ticked
- [ ] 12. Speed sheet: 0.5x … 2x apply immediately; Settings → Default speed persists

## Episodes and sources
- [ ] 13. Previous episode (disabled on first episode)
- [ ] 14. Next episode (disabled on last episode)
- [ ] 15. Episodes panel: current episode highlighted and scrolled into view; watched marks shown; tapping loads it
- [ ] 16. Source sheet and Server sheet are separate; switching keeps the episode and position
- [ ] 17. A failing server shows "Failed" and can be retried

## Skipping and tracking
- [ ] 18. Manual Skip Intro / Outro / Recap pill: bottom-left above the seek bar, only while the interval is active
- [ ] 19. Auto-skip (Settings) skips intro/outro automatically
- [ ] 20. Auto-next (Settings) starts the next episode when one ends
- [ ] 21. AniList progress updates at 85 % watched

## Recovery and system features
- [ ] 22. Playback position recovered after leaving and returning to the app
- [ ] 23. Picture-in-Picture enters and exits cleanly
- [ ] 24. Lock: Unlock appears where Lock was; unlocking restores controls
- [ ] 25. Error panel: turn on airplane mode mid-stream → message + Retry / Switch server / Back all work

## Layout
- [ ] Settings → Screen orientation: Landscape, Auto-rotate and Portrait all keep controls usable
- [ ] Display cutout / gesture-navigation phone: nothing clipped by notch or system bars

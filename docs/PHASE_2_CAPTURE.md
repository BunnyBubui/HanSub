# Phase 2 — Screen Capture (v0.5)
Stacked on Phase 1 commit 778bba8 (CI passed; device regression outstanding). No merge to main.
- Native MediaProjection consent + mediaProjection foreground service, notification stop and projection revocation.
- ImageReader latest-frame acquisition, ROI pixel-stride-aware cropping and reusable buffers, adaptive 250–900 ms processing interval, periodic refresh.
- Named profiles, up to four ROIs per orientation, normalized schematic touch editor and lock. Profiles are selected manually, not automatically detected per app. No live screenshot editor.
- Max capture dimension 1600 pixels for preview; actual OCR accuracy and resource cost must be benchmarked before selecting final resolution.
- Android 14+ content resize callback, earlier Android configuration changes. No reuse of consent token or second virtual display on a session.
- No OCR, no new network calls, no screenshot persistence. Protected content may be blank and must not be bypassed. System screen sharing consent is required each session.
- Device acceptance: test denial, revoke, stop, repeated start/stop, rotate portrait/landscape, single-app sharing Android 14+, ROI selection and four regions, memory and battery for 2 hours; verify old microphone/model/overlay modes unchanged.
- Unit tests: region scaling, invalid region, stride handling and sampling. CI must compile and build APK. No physical-device test or memory-leak guarantee yet.
- Launcher icon added: dark/gold H subtitle mark, adaptive (26+) and monochrome (33+). Original launcher artwork was absent in Phase 1 resources.

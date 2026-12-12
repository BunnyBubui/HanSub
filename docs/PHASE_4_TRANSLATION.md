# Phase 4 — v0.7 advanced translation (draft)

Stacked on Phase 3. Preserve existing microphone, OCR, ROI, overlay, model manager, local/pivot and Gemini modes. No phase 5 changes.

- In-memory LRU (128 local, 96 contextual); cloud key includes mode, endpoint, source, prior lines and glossary. No transcript persistence.
- Explicit GPT/Claude selectors; API credentials and model IDs only on the HTTPS backend.
- Local-first captions and late-response rejection retained. Failed/invalid cloud output leaves ML Kit intact. No silent cross-provider sending.
- OCR stable text now passes through the chosen translator with separate context per ROI. Thai result is in capture status only; an OCR overlay is intentionally deferred until capture feedback/exclusion can be validated.
- Backend request rate cap (1–50/minute/replica), 200 output tokens, 3.5-second upstream deadline. This is not a hard currency budget or distributed quota.
- Output validation requires Thai letters; it is not a semantic accuracy metric.
- Existing Gemini defaults are retained; override model names with environment variables if needed.

## Backend configuration
HANSUB_CLIENT_TOKEN plus one configured provider:
- GEMINI_API_KEY; optional HANSUB_GEMINI_FAST_MODEL, HANSUB_GEMINI_QUALITY_MODEL.
- OPENAI_API_KEY and HANSUB_OPENAI_MODEL (compatible Chat Completions model).
- ANTHROPIC_API_KEY and HANSUB_ANTHROPIC_MODEL (compatible Messages model).
- HANSUB_REQUESTS_PER_MINUTE defaults to 50.
Cloud users must explicitly select a provider and trust the configured backend; source and context are sent off device.

## Acceptance gates
- Android unit tests and assembleDebug; backend mocked tests, no live API spend.
- Physical device: test mic Fast/Pivot/cloud, repeated lines, changed context, failure/timeout, ROI switching/rotation, stop/restart, permissions, model pack management, existing launcher and overlay.
- Verify chosen model with real credentials and human-rated Chinese-to-Thai drama corpus; compare latency and quality to v0.6.
- Pending: Hy-MT2 / additional offline neural model from separate PR #2, semantic validation and actual monetary budget, production quota, live-provider testing and OCR overlay. PR #2 is not part of Phase 3 baseline. No claim that it has been integrated.

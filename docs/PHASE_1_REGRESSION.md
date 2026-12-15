# Phase 1 — Core architecture and regression (v0.4)

Baseline: main commit c30c98a78abb1bca16020d259e87b90ea68596ee (v0.3.0). No package ID, minimum SDK, model keys, language packs, backend request schema, or original translation/speech mode removed. New features remain disabled.

## Gate
- CI: run existing + new JUnit tests, Python syntax and debug APK build. Do not merge/advance to Phase 2 unless green.
- Device (not yet run): install over v0.3 with same signing key; verify downloaded zh/th/en models, settings, glossary, Fast/Pivot/Cloud Lite/Cloud Quality, cloud failure fallback, offline speech where supported, permission flow, draggable overlay, rotation, notification stop and Model Manager benchmark.
- Token: upgrade with existing token; verify encrypted fields and legacy removal after successful migration, cloud auth, clear token, and no transcript logging. If migration fails, legacy token retained for compatibility; no new plaintext write. If ciphertext cannot be decrypted, re-enter token.
- Baseline: on the same device and corpus, record P50/P95 for final translation per engine, Chinese CER, human Thai adequacy, duplicate rate, memory and battery over 2h. No numerical improvement claimed until measured.
- Check stale callback / duplicate utterances / rapid start-stop / network failure, bounded cloud pending queue, no old response overwriting new caption.
- Rollback: keep v0.3 source and release; revert PR if needed. An Android downgrade or changed debug signing certificate may require uninstall; this can delete local data. v0.3 cannot read encrypted tokens, so re-enter if rolling back.
- Phase 2 requires device results in addition to CI; no capture permissions added in this phase.

## Scope
Separate local translation and overlay from service; keep system SpeechRecognizer in service until capture adapters are implemented. Core contracts are scaffolding, not new OCR/STT/TTS implementations. Cloud queue retains only one pending request; dropped stale requests do not replace current local caption. UI shows previous caption until next translation ready. Local callbacks from old segments cannot overwrite latest caption. Existing latency tracker measures translation response time, not capture-to-voice time.

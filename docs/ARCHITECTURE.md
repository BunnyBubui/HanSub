# HanSub สถาปัตยกรรม (0.9.0)

เอกสารนี้อธิบายโครงสร้างจริงในโค้ด ณ branch `feat/hansub-live-screen-translation` ภาษาที่ใช้คือ Java 17 แบบ native Android ไม่ได้ย้ายไป framework อื่น
minSdk 26, targetSdk และ compileSdk 35, ABI `arm64-v8a` และ `armeabi-v7a` (llama.cpp เฉพาะ `arm64-v8a`)

## 1. ภาพรวมโหมด

| โหมด | จุดเริ่ม | เส้นทางข้อมูล |
|---|---|---|
| ทั้งหน้าจอ / เลื่อนอ่าน / เฉพาะพื้นที่ (ใหม่) | `LiveActivity` → `capture/LiveScreenService` | MediaProjection → ImageReader → FrameDiffer → PageOcr → RegionTracker → TranslationRouter → InlineOverlay |
| ซับวิดีโอ (เดิม) | `capture/CaptureActivity` → `capture/CaptureService` | MediaProjection → FrameSampler (ROI) → ScreenOcr + TextConsensus → SubtitleMerger → LocalTranslationEngine (+ คลาวด์ถ้าเปิด) → SubtitleOverlay |
| ภาพ / ภาพหน้าจอ (เดิม + มุมมองแปลทับ) | `ImageTranslateActivity`, `capture/SnapshotService` | Bitmap → ML Kit OCR → LocalTranslationEngine → รายการ + TranslationPainter วาดทับภาพ |
| ข้อความ (ใหม่) | `TextTranslateActivity` (เปิดเอง, แชร์, เมนูเลือกข้อความ) | TextNormalizer → LanguageRouter → TranslationRouter |
| เสียง (เดิม) | `MainActivity` → `LiveTranslateService` | ไมค์หรือ AudioPlaybackCapture → sherpa-onnx (SenseVoice/Zipformer, VAD, CAM++) หรือ SpeechRecognizer → ML Kit / Hy-MT2 / คลาวด์ → ซับลอย |

ทุกโหมดใช้ glossary เดียวกัน (`translation/Glossaries`) และบันทึกประวัติผ่าน `data/History` เฉพาะเมื่อผู้ใช้เปิด

## 2. Data flow ของการแปลหน้าจอ

```mermaid
flowchart TD
    U[ผู้ใช้กดเริ่มใน LiveActivity] --> C[Android ถามสิทธิ์แชร์หน้าจอ ทุกเซสชัน]
    C --> S[LiveScreenService: SessionMachine]
    S --> F[ImageReader RGBA ขนาดด้านยาวไม่เกิน 2000 px]
    F --> D[FrameDiffer: ตารางความสว่าง + mask กล่องของ HanSub เอง]
    D -->|ไม่เปลี่ยน| I[ลดความถี่ ไม่ OCR]
    D -->|เปลี่ยน| H[ซ่อนคำแปลในบริเวณที่เปลี่ยน + invalidate generation]
    H --> G[SettleGate: รอจอนิ่ง และรอให้กล่องที่ซ่อนหายจากภาพ]
    G --> O[PageOcr: ML Kit v2 ทั้งจอหรือเฉพาะกรอบ]
    O --> X[ตัดข้อความใต้กล่องของ HanSub เอง และข้อความที่ไม่ใช่ภาษาต้นทาง]
    X --> T[RegionTracker: IoU + ความคล้ายของข้อความ → id คงที่]
    T --> R[TranslationRouter: normalize, glossary, cache LRU+TTL, single flight, retry, fallback]
    R --> V{generation และ version ยังตรง?}
    V -->|ตรง| W[InlineOverlay วางคำแปลที่ตำแหน่งเดิม]
    V -->|ไม่ตรง| Z[ทิ้งผล]
    S --> M[SessionMetrics: ตัวเลขเท่านั้น]
```

ลำดับงานต่อเฟรม (worker thread `HanSubLiveScreen`):

1. ข้ามถ้าไม่อยู่ใน Running/ProtectedContent หรือยังไม่ถึงรอบสุ่มเฟรม (`LiveMode.activeInterval` หรือ `idleInterval`, คูณเพิ่มเมื่อเครื่องร้อนหรือประหยัดแบต)
2. สร้างตารางความสว่าง (ประมาณ 18×40 ช่อง) จาก plane ตาม `rowStride` และ `pixelStride` จริง ปิด `Image` ใน `finally` ทุกครั้ง
3. mask: กล่องคำแปลที่แสดงอยู่, แถบควบคุม, ขอบจอเมื่อเปิดเส้นเรืองแสง และนอกกรอบในโหมดเฉพาะพื้นที่
4. ถ้าเฟรมเกือบดำทั้งเฟรม 3 ครั้งติด เข้าสถานะ ProtectedContent และซ่อนทุกอย่าง (ไม่พยายามข้าม FLAG_SECURE)
5. ถ้าเปลี่ยน: เปลี่ยนมากหรือเลื่อน = อ่านทั้งจอ, เปลี่ยนบางส่วน = อ่านเฉพาะบริเวณ (dirty boxes)
6. เมื่อ SettleGate พร้อม และ OCR ว่าง และคำขอแปลค้างไม่เกิน 6 รายการ จึงคัดลอกภาพเป็น Bitmap ส่ง OCR
7. ผล OCR กลับบน main thread ถ้า generation เปลี่ยนแล้ว (เพราะจอเปลี่ยนระหว่างอ่าน) ผลถูกทิ้งและบริเวณนั้นถูกอ่านใหม่

## 3. Session state machine

```mermaid
stateDiagram-v2
    [*] --> Idle
    Idle --> PermissionRequired
    Idle --> ModelRequired
    Idle --> Starting
    PermissionRequired --> Starting
    ModelRequired --> Starting
    Starting --> Running
    Starting --> Error
    Running --> Paused
    Paused --> Running
    Running --> ProtectedContent
    ProtectedContent --> Running
    Running --> PermissionRevoked
    Paused --> PermissionRevoked
    Running --> Stopping
    Paused --> Stopping
    Error --> Stopping
    PermissionRevoked --> Stopping
    Stopping --> Idle
```

ตารางการเปลี่ยนสถานะอยู่ใน `session/SessionMachine` การเปลี่ยนที่ไม่อยู่ในตารางถูกปฏิเสธ callback ที่มาช้าจึงพาสถานะกลับไปผิดไม่ได้
`generation` เพิ่มเมื่อเข้าออก Running และเมื่อมีการซ่อนคำแปลเพราะจอเปลี่ยน งานที่เริ่มก่อนหน้าจะถูกทิ้งเมื่อเสร็จ

## 4. Interfaces หลัก

| Interface / class | หน้าที่ |
|---|---|
| `TranslationRouter.Provider` | `id()` (รุ่นของ engine อยู่ใน cache key), `translate(text, src, tgt, cb)` |
| `MlKitProvider` | ML Kit ทุกคู่ภาษาที่รองรับ แบบตรงหรือผ่านอังกฤษ โหลดชุดภาษาผ่าน ML Kit (Wi-Fi only ได้) |
| `PageOcr` | ML Kit Text Recognition v2: จีน (bundled, อ่านละตินด้วย), ญี่ปุ่นและเกาหลี (Play services) ทีละงาน |
| `RegionTracker.Seen / Region / Update` | ผล OCR, ข้อความที่ติดตาม (id, box, text, version), ผลการจับคู่ |
| `FrameDiffer.Change` | dirty cells, สัดส่วนที่เปลี่ยน, เลื่อนหรือไม่, สัดส่วนสีดำ |
| `CoordinateMapper` | พิกัดเฟรม ↔ พิกัดหน้าต่าง overlay (คิดขนาดที่ย่อและตำแหน่งหน้าต่าง) |
| `InlineOverlay` | หน้าต่าง `TYPE_APPLICATION_OVERLAY` แบบไม่รับสัมผัส alpha ไม่เกิน maximum obscuring opacity |
| `FloatingControls.Actions` | พัก/ต่อ, อ่านใหม่, สลับมุมมอง, หยุด, โหมด, ภาษา, สลับภาษา |

ข้อมูลไม่มีค่า confidence ปลอม: ML Kit Text Recognition ไม่ให้ค่า confidence ระดับบล็อก จึงใช้ความเสถียรหลายเฟรม (TextConsensus ในโหมดซับ) และความคล้ายของข้อความ (tracker) แยกกัน

## 5. Lifecycle

- เริ่ม: `startForeground(type mediaProjection)` ก่อน `getMediaProjection` แล้ว `registerCallback` ก่อน `createVirtualDisplay` (ข้อกำหนด Android 14)
- token ใช้ครั้งเดียว ไม่เก็บ ไม่ใช้ซ้ำ VirtualDisplay สร้างครั้งเดียวต่อ token เมื่อหมุนจอใช้ `resize` + `setSurface` กับ ImageReader ใหม่
- `onStop` ของ projection (ผู้ใช้หยุดจากระบบ, ล็อกจอในบางเครื่อง) → PermissionRevoked → หยุด service ไม่เริ่มเอง
- ปิดจอ → พักอัตโนมัติ ปลดล็อก → แปลต่อ (เฉพาะกรณีที่พักเพราะปิดจอ)
- หยุดได้จากแถบลอย (ปุ่ม X) แจ้งเตือน (ปุ่มหยุด) และหน้า LiveActivity
- `onDestroy` ปล่อย receiver, overlay, OCR, translator, VirtualDisplay, ImageReader, projection, HandlerThread และล้าง tracker
- ไม่มีการเริ่มเองหลัง reboot (ไม่มี BOOT_COMPLETED) และ service เป็น `exported=false`

## 6. ข้อจำกัดของ Android และที่ทำแทน

| ข้อจำกัด | สิ่งที่ทำ |
|---|---|
| Overlay ถูกจับภาพไปด้วย (self-capture) | mask กล่องของตัวเองออกจากการตรวจการเปลี่ยน, ตัดผล OCR ที่อยู่ใต้กล่องตัวเอง, ซ่อนกล่องก่อนอ่านบริเวณที่เปลี่ยน, ML Kit ไม่อ่านไทยจึงไม่วนแปลคำแปลตัวเอง ไม่ได้อ้างว่าซ่อน overlay จากการจับภาพได้ |
| Android 12+ บล็อกการแตะผ่านหน้าต่างที่ทึบเกิน 0.8 | หน้าต่างคำแปลเป็น FLAG_NOT_TOUCHABLE และตั้ง window alpha ≤ `getMaximumObscuringOpacityForTouch()` |
| FLAG_SECURE / DRM ได้ภาพดำ | ตรวจเฟรมดำต่อเนื่องแล้วแจ้งว่าห้ามจับภาพ ไม่พยายามข้าม |
| ไม่มีสิทธิ์แสดงทับ | ปุ่มเริ่มจะพาไปหน้าอนุญาต และเสนอแปลภาพหน้าจอครั้งเดียวในแอปแทน |
| ML Kit อ่านไทยบนภาพไม่ได้ | ไม่ให้เลือกไทยเป็นภาษาต้นทางของหน้าจอ (หน้าแปลข้อความเลือกได้) |
| ความเปลี่ยนแปลงที่อยู่ใต้กล่องคำแปลทั้งหมดมองไม่เห็น | ข้อความมักยาวกว่ากล่อง จึงเห็นการเปลี่ยนรอบข้าง และมีปุ่มอ่านใหม่ |
| หน้าจอที่มีวิดีโอเล่นข้างข้อความไม่นิ่ง | SettleGate มีเพดาน 1.5 วินาที แล้วอ่านแม้ยังไม่นิ่ง |

AccessibilityService ไม่ได้ใช้ เพราะ MediaProjection + overlay พอสำหรับงานนี้และขอบเขตแคบกว่า

## 7. แพ็กเกจ

```text
capture/      LiveScreenService, CaptureService, SnapshotService, CaptureActivity, RoiPlacer, CoordinateMapper, FrameSampler
ocr/          PageOcr, ScreenOcr, TextConsensus
tracking/     Box, FrameDiffer, RegionTracker, SettleGate, SubtitleMerger, TextSimilarity
translation/  TranslationRouter, MlKitProvider, LocalTranslationEngine, Glossary, Glossaries, LanguageRouter, TextNormalizer, TtlLruCache, TranslationCache
session/      SessionMachine, SessionState, LiveMode
overlay/      InlineOverlay, FloatingControls, TranslationPainter, SubtitleOverlay, SubtitleFit
data/         HistoryStore, History
diagnostics/  Metrics, SessionMetrics, BenchCorpus, QualityBenchmark
(ราก)          หน้าจอทั้งหมด, LiveTranslateService, LocalModels, TranslatorModel, UpdateChecker, Glass, Ui, Motion
```

คลาสใน `session`, `tracking`, `translation` (ยกเว้น MlKitProvider, Glossaries, LocalTranslationEngine), `data/HistoryStore`, `diagnostics/Metrics` เป็น Java ล้วน จึงทดสอบด้วย JUnit โดยไม่ต้องมี Android

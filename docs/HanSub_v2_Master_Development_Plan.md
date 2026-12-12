# HanSub v2.0 — Universal Live Translation & UX Redesign

> Product specification / technical roadmap / UX–UI brief / developer handoff
> วันที่จัดทำ: 12 ธันวาคม 2026 (เวลาไทย) | สถานะ: PROPOSAL — รออนุมัติ
> Repository: https://github.com/BunnyBubui/HanSub
> ขอบเขตเอกสารนี้: วางแผนเท่านั้น ไม่แก้ source, ไม่สร้าง branch/PR, ไม่ build APK, ไม่ merge และไม่ deploy

## 0. คำสั่งสำหรับ GPT Work / Coding Agent

อ่านเอกสารทั้งหมดก่อนดำเนินการ เอกสารเป็นข้อกำหนดเสนอ ไม่ใช่รายงานว่างานเสร็จแล้ว เมื่อได้รับอนุมัติ ให้เริ่มจาก Phase R0 เท่านั้น ตรวจสอบ repo และสถานะจริงทุกครั้งก่อนเริ่ม ห้ามถือว่าการมี Draft PR หรือผล unit test คือฟีเจอร์ใช้งานได้จริง ห้ามลบฟีเจอร์เดิม เปลี่ยน package ID หรือเปลี่ยน signing key โดยไม่มีเหตุผลและการอนุมัติ หากพบความขัดแย้งระหว่างเอกสารกับ source ให้รายงานก่อนแก้ ไม่ฝืนทำตามชื่อไฟล์สมมติ แยก PR ขนาดเล็กตาม dependency มีผลทดสอบและ rollback plan; ห้าม merge/release หรือไปเฟสถัดไปจนผ่าน gate และผู้ใช้อนุมัติ เฟส R ใช้แยกจาก Phase 1–10 ในแผนเก่า ไม่ได้หมายความว่าแผนเก่าเสร็จทั้งหมด

## 1. Product vision และขอบเขต

HanSub เป็นผู้ช่วยแปลภาษาจีน→ไทยแบบ local-first สำหรับ Android ที่แสดงซับทับแอปอื่นได้โดยไม่ต้อง root ให้ใช้งาน YouTube, Shorts, ซีรีส์จีน, วิดีโอในเครื่อง, รูปภาพ และข้อความหน้าจอที่ระบบอนุญาต เริ่มต้นด้วยการทำงานที่เชื่อถือได้ ไม่ใช่เพิ่มโมเดลจำนวนมากแต่ใช้งานไม่ได้

- กลุ่มหลัก: ผู้ชมซีรีส์จีน/คลิปจีนที่ต้องการซับไทยทันที ผู้เรียนภาษาที่ต้องการซับสองภาษา ผู้ใช้ที่อ่านภาษาจีนในภาพหรือเมนูไม่ได้
- เส้นทางหลัก: เปิด HanSub → เลือก YouTube / แปลหน้าจอ / แปลภาพ / ไมค์ → อนุญาตเฉพาะสิทธิ์ที่จำเป็น → เลือกพื้นที่หรือแหล่งเสียง → ดูซับ → หยุดได้ทันที
- ค่าเริ่มต้น: จีนกลาง→ไทย, โหมดเร็วบนเครื่อง, ไม่เก็บประวัติถาวร, ไม่ส่งภาพ/เสียง/ข้อความออกนอกเครื่องโดยปริยาย
- รองรับ Android 8+ สำหรับฟังก์ชันพื้นฐานเดิม; internal playback audio ต้อง Android 10+; ทดสอบหลักบน OPPO Reno 15 / ColorOS และอุปกรณ์ AOSP เพิ่มเติม
- ไม่รับประกันทุกแอป ทุกวิดีโอ ทุกภาษาหรือทุกโมเดล ไม่หลบ DRM, FLAG_SECURE, capture policy หรือการจำกัดสิทธิ์ระบบ ไม่ขอ root ไม่ใช้ accessibility เพื่อดึงข้อมูลโดยไม่จำเป็น

## 2. ตรวจสอบฐานงานจริง (read-only audit)

ตรวจจาก GitHub ณ รอบจัดทำเอกสาร โดย README และรายละเอียด Draft PR เป็นหลักฐานการพัฒนา ไม่ใช่หลักฐานการใช้งานจริง:

| แหล่ง | สถานะที่ตรวจพบ | งานที่ยังต้องยืนยัน |
|---|---|---|
| main v0.3 / commit c30c98a78abb1bca16020d259e87b90ea68596ee | Native Android Java 17; minSdk 26, compile/target SDK 35; applicationId `th.hansub.live`; ไมค์, ML Kit, Pivot, Gemini backend, floating overlay, Model Manager | ทดสอบ build ใหม่, รุ่น APK ที่ผู้ใช้ติดตั้ง, signing, รุ่นโมเดลและ provider จริง |
| PR #2 | Draft แยกจาก stack; Graphite UI, landscape, จำกัดความกว้างซับ, Hy-MT2 1.8B Q4_K_M ~1.1 GB ตาม PR, llama.cpp arm64 | รวมกับ stack อย่างเลือกส่วน, ตรวจ license/model hash/ABI/RAM และ benchmark จริง |
| PR #3 v0.4 | Draft; สถาปัตยกรรม, revision gate, bounded cloud queue, encrypted token migration | เอกสาร Phase 2 ระบุ CI ของ Phase 1 ผ่านในช่วงนั้น; ต้องตรวจ CI ล่าสุดและ device regression |
| PR #4 v0.5 | Draft; MediaProjection, ROI profiles สูงสุด 4 จุดต่อ orientation, stride-aware crop, adaptive sampling 250–900 ms, adaptive icon | ไม่ได้เพิ่ม OCR หรือ audio ในเฟสนี้; ROI editor เป็น schematic ไม่ใช่ live screenshot; ต้องทดสอบจริง |
| PR #5 v0.6 | Draft; ML Kit OCR จีน, temporal consensus, Han script filter, edit distance | PaddleOCR/ONNX, preprocessing, language ID, CI และ device acceptance ยังต้องตรวจ |
| PR #6 v0.7 | Draft; local/contextual LRU cache, GPT/Claude opt-in, per-ROI translation, cloud timeout/rate cap | Thai OCR แสดงใน capture status ไม่ใช่ overlay; ยังต้องทดสอบ OCR feedback, Hy-MT2, providers, semantic quality |
| Phase 5–10 เดิม | เคยมีคำสั่งเริ่มในประวัติแชท | ไม่พบ PR ที่ยืนยันงานเหล่านี้ในผลค้นรอบนี้; ห้ามสรุปว่าไม่มี branch หรือเสร็จแล้ว |

Main manifest ที่อ่านได้: `MainActivity`, `ModelManagerActivity`, `LiveTranslateService`; permission ไมค์, overlay, foreground service microphone, notification, internet; ยังไม่มี mediaProjection service ใน main และไม่มี icon attribute ใน manifest ที่อ่านได้. `app/build.gradle` ระบุ ML Kit translate 17.0.3 และ JUnit. เริ่มตรวจไฟล์เหล่านี้และ resources ก่อนวิเคราะห์ runtime. Code search ไม่คืนผล; ยังไม่ได้ตรวจทุก source file, CI logs, APK, หรืออุปกรณ์จริง. คู่มือ CAMERA_GUIDE.md ของ LumaCamera ที่ README อ้างถึงดึงไม่ได้ (404); ใช้ README และประวัติความต้องการแทน ไม่อ้างว่าอ่านคู่มือนั้นแล้ว.

### 2.1 Recovery plan ก่อนเพิ่มฟีเจอร์

1. อ่าน `git log`, `git branch -a`, `gh pr list --state all`, `gh pr view 2..6` (ทีละ PR), `gh pr checks`, release assets และ workflow; บันทึก SHA/ฐาน/สถานะล่าสุดและตรวจว่ามีงาน Phase 5–10 อื่นหรือไม่
2. ตรวจ stack #3→#4→#5→#6, ห้าม merge PR stack ซ้ำทั้งชุด; ใช้ integration branch จาก SHA ที่ตกลงกัน, เลือกเปลี่ยนแปลง #2 เฉพาะที่เข้ากันได้, ตรวจ conflicts ใน manifest, UI, model manager, translation core และ versionCode
3. บันทึก baseline ของ main และ integration แยกกัน: build, lint, unit test, installed APK, สัญญาณเสียง, OCR, overlay, memory, P50/P95, battery; ระบุ NOT RUN หากไม่มีเครื่อง
4. ทำ feature inventory จาก source จริง: Existing / Draft / Broken on device / Planned / Blocked by OS; อัปเดต `docs/FEATURE_MATRIX.md`
5. ไม่เปิด feature flag ที่ยังไม่ผ่าน device gate; หาก #2 neural model ไม่พร้อม ให้คง ML Kit fallback; migration ต้องรักษาโมเดล/ค่าเดิมและข้อมูลผู้ใช้

## 3. Feature matrix และลำดับความสำคัญ

P0 = ต้องใช้งานได้จริงก่อน RC; P1 = เสริมประสบการณ์หรือคุณภาพ; P2 = ทดลองหลัง core ผ่าน

| ID | Feature | ระดับ | สถานะ / ข้อกำหนด |
|---|---|---|---|
| F01 | Microphone live translation | P0 | รักษาของเดิม, แยก recognition engine, permission error ชัดเจน |
| F02 | YouTube CC / burned-in caption OCR | P0 | อ่านเฉพาะพื้นที่ที่ผู้ใช้เลือก; จีน/อังกฤษตาม language support |
| F03 | Internal audio STT | P0 | เพิ่ม PCM capture แบบ consent, รองรับหูฟังเมื่อ policy อนุญาต |
| F04 | Screenshot translate | P0 | กดจับหนึ่งภาพ → crop → OCR → แปลจริง ไม่ใช่เพียง preview |
| F05 | Import image / Share image | P0 | Photo Picker / SAF, จีนแบบ simplified/traditional, อังกฤษ, copy |
| F06 | Smart Hybrid OCR + STT | P1 | ซับเดียวต่อเหตุการณ์, ไม่รวมคำจากคนละประโยค |
| F07 | OCR continuous + overlay | P0 | แก้ stale result, self-capture feedback, rotation |
| F08 | Fast / Pivot / Cloud modes | P0 | regression ทุกโหมด, explicit provider, fallback |
| F09 | Model Manager / offline neural | P1 | download, verify, cancel, retry, delete, test; Hy-MT2 optional |
| F10 | Floating controls / profiles | P0 | start/pause/stop, drag, lock, resize, landscape |
| F11 | Transcript and glossary | P1 | session memory by default; explicit history opt-in; SRT/VTT/TXT |
| F12 | Light/Dark/System redesign | P1 | UI system, motion, accessibility, launcher icon fix |
| F13 | Signed in-app update | P1 | ตรวจ APK และเปิด installer; ไม่ silent install |
| F14 | Dubbing Thai TTS | P2 | optional, ไม่รบกวนต้นเสียง/ไม่ถอดเสียงของตัวเอง |
| F15 | Diagnostics | P0 | reason codes, actual route, model state, timing, export แบบไม่ส่งเนื้อหา |
| F16 | Quick Settings tile / share link | P1 | shortcut เปิด flow ขอสิทธิ์; ไม่เริ่ม capture เงียบ ๆ |
| F17 | Authorized subtitle file import/API | P2 | SRT/VTT จากผู้ใช้หรือ caption ที่มีสิทธิ์แก้ไขเท่านั้น |

## 4. YouTube: technical design

### 4.1 Mode A — Visible captions (recommended default)

1. เลือกโปรไฟล์ YouTube → แอปอธิบายว่าต้องเปิด CC ของ YouTube หรือมีซับฝังภาพ → system screen share consent → เลือกแชร์เฉพาะ YouTube ถ้า OS รองรับ
2. เปิดคลิปและ CC เลือก ROI ด้วย preview ภาพจริงที่ผู้ใช้อนุญาต (หรือแก้ ROI ผ่าน editor เดิมเป็น fallback); normalized rectangle แยก portrait/landscape; มี preset สำหรับ Shorts, fullscreen, standard; ไม่สันนิษฐานว่าพิกัดเท่ากันทุกเครื่อง
3. MediaProjection → ImageReader.acquireLatestImage → crop + rotate/stride conversion → downscale/contrast ที่เลือกจาก benchmark → OCR Chinese/Latin → reading-order/line grouping → temporal stabilization → caption event → translate → overlay
4. Smart mode: ถ้า CC มีซับจีนให้เลือก OCR; หากผู้ใช้เลือก CC ภาษาอังกฤษให้ใช้ OCR Latin และ en→th pack; auto language detection เป็น optional และต้องแสดงภาษาที่ตรวจพบให้แก้ได้. สำหรับซับไทยอยู่แล้ว แสดงข้อความว่าไม่ต้องแปลหรือให้ผู้ใช้เปลี่ยนภาษา
5. ไม่วาดซับ HanSub ทับ ROI ที่อ่าน; ใช้ single-app capture เมื่อได้ผลจริง, ระบุ mask ของ overlay และ reject text ที่ตรงกับผลลัพธ์ของตัวเอง; ไม่รับประกันว่า Android จะ exclude overlay ทุกอุปกรณ์. ถ้า feedback ยังเกิด ให้ย้าย ROI/overlay หรือหยุด OCR พร้อมคำแนะนำ ห้ามซ่อนการบันทึกหรือข้ามสิทธิ์
6. เมื่อ seek/pause/เปลี่ยนคลิป/โฆษณา/หมุนเครื่อง ให้ reset context เมื่อรู้เหตุการณ์หรือผู้ใช้กด reset; ไม่สมมติว่าอ่าน playback metadata ของ YouTube ได้ทุกครั้ง. ซับเก่าหมดอายุหรือ clear ตาม session state; ไม่แปลข้อความโฆษณา/เมนูโดยไม่จำเป็น

### 4.2 Mode B — Internal Audio

- Android API 29+: ใช้ `AudioPlaybackCaptureConfiguration` ร่วมกับ MediaProjection และ AudioRecord PCM. เริ่มจาก adapter ของ Sonapt เป็น reference ไม่ copy detector/haptics มา; ตรวจ license และ API compatibility ก่อนนำ source มาใช้
- ใช้ consent จากผู้ใช้, `RECORD_AUDIO`, foreground service type/permission `mediaProjection` ตาม target SDK และชนิด `microphone` เฉพาะ flow ที่ใช้ไมค์ตามข้อกำหนด Android; แยก lifecycles ให้ชัดและ start foreground ในช่วงที่ระบบอนุญาต
- filter usage MEDIA/GAME ตาม policy; restrict source เมื่อมีวิธีที่ถูกต้องและตรวจได้ ไม่อ้างว่าสามารถเลือก UID จาก YouTube ได้เสมอ; แจ้งว่าการจับเสียงอาจรวมเสียงจากแอปอื่นที่ได้รับอนุญาต
- ตรวจ AudioRecord state, PCM RMS/nonzero, discontinuities, route เปลี่ยน/หูฟัง/volume, permission revoked; RMS เป็นสัญญาณเบื้องต้น ไม่ใช่หลักฐานว่าถูก block; แสดง `ไม่มีสัญญาณเสียง` แยกจาก `ไม่พบเสียงพูด`; ห้าม silently เปิดไมค์
- downmix/resample 16 kHz mono PCM (ตาม model contract), ring buffer จำกัดความยาว, VAD, endpointing, timestamps monotonic, streaming STT adapter. แยก capture thread และ inference worker; drop stale work ตาม policy ที่วัดได้ ไม่บล็อก UI
- Android SpeechRecognizer เดิมใช้กับไมค์; API 33 EXTRA_AUDIO_SOURCE เป็น candidate เฉพาะ recognizer ที่รองรับจริง ห้ามสมมติว่ารับ PCM ได้ทุกเครื่อง. ใช้ streaming local STT เป็นเส้นทางหลักสำหรับ playback; ทดสอบ sherpa-onnx streaming Mandarin หรือ whisper.cpp tiny/base multilingual quantized เป็น candidate (ไม่ล็อกเวอร์ชันจนตรวจ release/license/benchmark)
- หาก source policy ไม่อนุญาตหรือเสียงเงียบ: แจ้งเหตุผลเท่าที่ตรวจได้ → เสนอ OCR หากภาพอ่านได้ → เสนอไมค์โดยขออนุญาตใหม่ (หูฟังอาจทำให้ไมค์ไม่ได้ยิน) → import ไฟล์ที่ผู้ใช้มีสิทธิ์. ไม่มีการ bypass
- การใช้ YouTube Share link: รับ ACTION_SEND text, ตรวจ https/host/video ID, เปิด URL ด้วย intent ระบบ และให้ผู้ใช้เริ่ม session ตาม flow; ไม่ download video/audio หรือเรียก private API. Official captions.download ต้อง OAuth และสิทธิ์แก้ไข caption; ไม่ใช่เส้นทางหลักสำหรับวิดีโอสาธารณะทั่วไป. สำหรับไฟล์ SRT/VTT ที่ผู้ใช้มีสิทธิ์ ให้ import และแปลพร้อม timestamp เดิม

### 4.3 Mode C — Smart Hybrid

- OCR และ STT ทำงานคู่กันเฉพาะเมื่อเครื่องรองรับ/ผู้ใช้เปิด; ค่าเริ่มต้น prioritize OCR เมื่อเห็นซับที่เสถียร; fallback STT เมื่อ OCR ไม่พบซับต่อเนื่อง โดยใช้ hysteresis ที่จูนจากข้อมูลจริง (ค่าเริ่มทดลอง 2–3 วินาที)
- normalize Chinese punctuation/spacing; เก็บ source timestamp, ROI, confidence แบบมีที่มา; จัดกลุ่ม overlap เวลาและความคล้ายข้อความ; ไม่เปรียบ confidence ดิบจากโมเดลคนละตัวเป็นคะแนนเดียวโดยไม่ calibrate
- กรณี hardcoded caption ไม่ตรงเสียง: คงผลจากแหล่งที่ผู้ใช้เลือก; อาจให้ดูอีกแหล่งใน transcript lab แต่ไม่เย็บประโยคมั่ว
- ใช้ event ID และ revision ป้องกัน cloud response เก่าทับซับใหม่; source badge `OCR`, `เสียงในเครื่อง`, `ไมค์`, `ผสม`; เมื่อไม่มีข้อมูลแสดง waiting ไม่สร้างซับจำลอง

### 4.4 Acceptance YouTube

ทดสอบบน YouTube native app: CC จีนแบบ manual/auto, ซับฝัง, CC อังกฤษ, ไม่มี CC, Shorts, portrait/landscape/fullscreen, PiP, seek, pause/resume, เปลี่ยนคลิป, audio-only, หูฟัง Bluetooth/ลำโพง, screen sharing revoked, denied capture, background ColorOS, 30/60/120 นาที. ใช้คลิปทดสอบที่ได้รับอนุญาตและกำหนด transcript reference. แยกผลตาม route; ถ้า YouTube internal audio ถูกปิดกั้นให้รายงาน `BLOCKED` พร้อม OCR fallback ไม่ถือว่าทดสอบ audio ผ่านเพราะ OCR ผ่าน

## 5. Screen & Image Translation repair

### 5.1 Flow จับภาพครั้งเดียว

Home → แปลหน้าจอ → ขอ MediaProjection consent → เลือกแอป/หน้าจอ → floating Capture → freeze frame ที่ได้รับอนุญาต → crop/move/zoom → อ่านข้อความ → แปล → ดู original/result → copy หรือบันทึกผลโดยเจตนา → clear buffer และหยุด session เมื่อเสร็จ. ต้องทำได้จากภาพจริง ไม่ใช่เพียงสถานะจับภาพสำเร็จ

### 5.2 Flow นำเข้าภาพ

Photo Picker / SAF / ACTION_SEND image → preview → crop + rotate (EXIF) → recognize → show result. ไม่ขอ storage broad permission; ตรวจ MIME/size, decode sampled bitmap และป้องกัน OOM; เลือกโมเดลจีนหรือ Latin, แสดงขอบเขตข้อความแบบเลือกได้; แปลทีละ block หรือทั้งภาพ; คืนผลเป็นรายการอ่านง่าย, copy original/Thai. Overlay ที่วางคำแปลตรงกล่องในรูปเป็น enhancement ไม่บังคับให้แสดงทับภาพหากพื้นที่ไม่พอ. ไฟล์ชั่วคราวอยู่ cache และล้างตาม session; save/share ต้อง user action

### 5.3 Continuous OCR

ต่อยอด PR #4–#6: max 4 ROIs, adaptive sampling, crop-aware stride, stable text per ROI, Chinese OCR ML Kit bundled baseline. ทดลอง grayscale, CLAHE, threshold, scale, sharpen แบบ A/B เฉพาะกรณีได้ผล; ห้าม preprocess ทุกเฟรมหนักเกิน. Frame hash + cheap change detection + periodic refresh; temporal consensus เช่น 2/3 เฟรมเป็นค่าเริ่มทดลอง ไม่ล็อก threshold สูงจนซับหาย; fuzzy similarity ต้องรักษาประโยคสั้น ชื่อ และคำที่เปลี่ยนตัวอักษรเดียว. แยก history/segment ต่อ ROI; scene switch reset. Text filter ต้องไม่ตัด punctuation/ตัวเลข/ชื่อ Latin ที่มีความหมาย. ปุ่มแปลทั้งหมดและแปลเฉพาะ ROI; รองรับ text แนวนอนก่อน, แนวตั้งเป็น experimental หากยังไม่ผ่าน

### 5.4 Error diagnosis

| อาการ | ตรวจสอบ / วิธีแก้ที่เสนอ |
|---|---|
| จับภาพดำ | ตรวจ consent, frame state, OS protection, app capture restriction; แจ้งว่าจับไม่ได้ ไม่ bypass |
| เลือก ROI ไม่ตรง | ตรวจ pixel stride, row padding, transform, rotation, insets, app-window bounds, screenshot orientation |
| เจอข้อความแต่ไม่แปล | model readiness, source language, offline pack, job cancellation, network/timeout, per-ROI routing |
| แปลแล้วไม่แสดง | overlay permission, WindowManager attach, main-thread state, stale session ID, foreground service state |
| ซับแปลวน | mask overlay, ROI exclusion, stable input cache, reject self-text |
| รูปใหญ่แอปค้าง | decode sample, bounded memory, cancellation, worker thread, release Bitmap/Image |
| OCR ไม่มีข้อความ | crop/zoom, contrast, language chooser, manual retry, explain unsupported scripts |

## 6. Architecture (proposed, not implemented)

```mermaid
flowchart TD
    U[Home / Floating controls / Share] --> S[Session controller + capability registry]
    S --> P[Permission + foreground service]
    P --> V[Screen / Image capture]
    P --> A[Playback PCM / Microphone]
    V --> O[ROI + OCR + stabilization]
    A --> T[VAD + Streaming STT]
    O --> F[Caption arbitration]
    T --> F
    F --> L[Local translation / glossary]
    L --> R[Revision gate + caption store]
    F --> C[Optional contextual translator]
    C --> R
    R --> X[Overlay / Transcript / Image result]
    R --> D[Optional TTS]
    S --> M[Model registry + diagnostics]
```

### 6.1 Modules and contracts

Keep native Java/Kotlin stack; don't migrate whole app to Compose or React Native just for visuals. Prefer reusable native view components compatible with existing UI, or evaluate targeted Compose interop only after baseline and user approval. Proposed packages under actual `app/src/main/java/th/hansub/live/` (verify real paths before coding):

```text
core/session/       SessionController, SessionState, CapabilityRegistry
core/caption/       CaptionEvent, CaptionArbiter, RevisionGate
capture/screen/     ProjectionCoordinator, ScreenFrameSource, RoiMapper
capture/audio/      PlaybackAudioSource, MicAudioSource, PcmRingBuffer
ocr/                OcrEngine, MlKitOcrAdapter, TemporalStabilizer
speech/             SpeechEngine, StreamingSttAdapter, SystemMicAdapter
translate/          LocalTranslator, ContextTranslator, Glossary, TranslationCache
models/             ModelRegistry, ModelDownloader, ModelVerifier
ui/design/          Palette, TypeScale, Motion, Components
ui/home/ ui/live/   Home, LiveSession, OverlayController
ui/image/ ui/history/ ui/settings/ ui/models/
update/             ReleaseChecker, ApkVerifier, InstallerLauncher
privacy/            Consent, RetentionPolicy, SanitizedDiagnostics
```

Reuse equivalents already in PRs. Proposed event schema (in memory by default):

```text
CaptionEvent(sessionId, segmentId, revision, source, roiId?, language,
             text, confidence?, startElapsedMs, endElapsedMs, isFinal)
TranslationResult(sessionId, segmentId, revision, thaiText, engine,
                  isDraft, elapsedMs, errorCode?)
```

State machine: `IDLE → CHECKING → AWAITING_PERMISSION → PREPARING_MODEL → RUNNING ↔ PAUSED → STOPPING → IDLE`; any state may go `ERROR` with safe cleanup and retry route. Never show running before real data route initialized. Model states: NOT_INSTALLED / DOWNLOADING / VERIFYING / READY / INCOMPATIBLE / ERROR. `BLOCKED` is capability outcome, not a silent error. Separate session and UI lifecycle; foreground notification Stop always available; callbacks gated by sessionId + generation; cancellation closes ImageReader, Images, VirtualDisplay, AudioRecord, projection, engines/queues and removes overlay in finally; never reuse Android 14+ projection token for new capture. On process death, restore settings only, require new consent for new session. App-visible redacted diagnostics only; no raw audio, image, transcript or keys in logs.

## 7. Translation quality and model strategy

| Layer | Default / candidate | Requirement |
|---|---|---|
| OCR | ML Kit Text Recognition v2 Chinese + Latin | bundled baseline; PaddleOCR/ONNX compare only after licensing, size, device latency verified |
| STT | Existing microphone recognizer; local streaming Mandarin candidate sherpa-onnx; whisper.cpp multilingual candidate | evaluate CER, partial delay, endpoint, memory, battery; no fabricated availability |
| Fast | ML Kit zh→th | offline language packs; original behavior preserved |
| Pivot | ML Kit zh→en→th | optional; compare human ratings, no automatic accuracy claim |
| Neural local | Hy-MT2 candidate from PR #2 | opt-in arm64, checksum/license/version/size/ABI/RAM gate; unload while idle |
| Cloud | existing Gemini and opt-in GPT/Claude backend adapters from PR #6 | only explicitly selected provider; TLS, server credentials, bounded deadline, clear cost/privacy |
| TTS | Android TextToSpeech Thai voice | verify voice availability/offline flag; optional later |

- local first: show fast draft, refine same segment if still current. For finalized segments older than current, update only history if appropriate, never overwrite live caption. Visual distinction subtle `กำลังปรับคำแปล`; no flashing. Use glossary for names, honorifics, sect terms, wuxia vocabulary; per-profile custom terminology. Evaluate context last 3–6 utterances with bounded chars and reset on session/scene/ROI change. Do not invent meaning when context missing. Cloud input text is untrusted data, not instructions; require translation-only output, schema/length validation, no tool actions. Thai letters check alone is not semantic quality.
- Download manager: Wi-Fi preference, free disk check, expected size/version/license/URL/hash from trusted manifest, cancel/resume if server supports ranges, download .partial, verify SHA-256, atomic move, load self-test, remove failed file; clearly separate language pack, STT, OCR, local LLM and remote provider. Never label API as downloadable model. Do not ship large assets without measuring APK footprint.
- Model comparison page: sample Chinese line, original, output per ready engine, translation-only P50/P95, end-to-end latency separately, memory; score only human-labeled corpus, show actual provider errors and fallback. For slow devices auto economy mode must be transparent and user-overridable.

## 8. UX/UI design references (read Git and memory)

| Reference | Verified from Git README / PR | Prior design preferences and adaptation |
|---|---|---|
| Lumora / LumaCamera | camera workflow, original/result separation, on-device background queue, comparison | Graphite dark theme, smooth native transitions, controlled glass, edge emphasis (memory). HanSub: restrained frosted floating caption, compare original vs translation, smooth sheet transition |
| Tasora | ColorOS-inspired interface, local SQLite, updater checks size/hash/package, no account | clean task hierarchy, compact native components (memory). HanSub: settings grouping, local history opt-in, readable status and updater |
| Sonapt | consent-based internal audio, source selection, live input ring, palette, floating bottom tabs with sliding selection, theme reveal, reduced motion, adaptive/monochrome icon, signed update flow | focus on actual session feedback, not fake waveform; separate input capture/inference; no unneeded haptic effects |
| HanSub PR #2 | Graphite theme, two-column landscape and capped subtitle width | retain adaptive layout ideas; rebuild a unified token layer rather than copy entire Activity |

Design direction proposed: **HanSub Graphite / Jade** — Graphite from Lumora, ColorOS clarity from Tasora, fluid interaction from Sonapt, own jade identity inspired by Chinese-language content. No heavy neon, gradients, overly rounded cards or constant animations. No claim that visual references have been rendered or reviewed on a device.

### 8.1 Design tokens

| Token | Dark | Light | Use |
|---|---|---|---|
| Background | #111318 | #F6F7F8 | app canvas |
| Surface | #1B1F25 | #FFFFFF | cards / sheets |
| SurfaceRaised | #252A31 | #E9EDF0 | controls |
| TextPrimary | #F3F5F7 | #17232A | main text |
| TextSecondary | #AAB3BE | #52616B | supporting text |
| Outline | #343D47 | #D9E0E4 | border |
| Accent | #76D6B3 | #126A53 | primary actions / selected |
| AccentOn | #092D23 | #FFFFFF | text on accent |
| Error | #FF9B94 | #B42318 | blocked / error |
| Warning | #F4CC85 | #845200 | permission/model issue |
| Overlay | #101318 at 82% | same default | video caption background |

Typography: system sans + Thai fallback (Noto Sans Thai where available), CJK system fallback; use sp not px. Title 24sp, section 18sp, body 15–16sp, caption 12–13sp; Thai overlay default 21sp (user 14–36), Chinese optional 15sp; line height 1.35–1.5. 4/8dp grid, page padding 16–20dp, cards 14–18dp radius, buttons 12–16dp, touch targets ≥48dp. Validate contrast WCAG AA (4.5:1 ordinary text, 3:1 large text/controls where applicable), 200% font scale, TalkBack, dynamic text, no color-only cues. Native edge-to-edge and system insets, no cutout overlap. Theme token source centralized, all components support isDark/system. No hardcoded colors in pages.

### 8.2 Motion rules

Press 100–140ms scale .98→1; tab selection slide 220–260ms; screen enter 180–240ms subtle 8dp + fade; sheet 260–320ms; theme switch optional 250ms reveal from tapped option. Easing standard decelerate (0.2,0,0,1), interruptible; never block input. Reduced motion follows system setting and in-app toggle. During capture avoid continuous glow, offscreen animations and heavy blur; use actual level ring only when real data; no splash delay; render static state when idle. Target 60fps where supported, measure jank on phone. Haptic feedback optional and not during microphone capture if it contaminates audio.

### 8.3 Navigation and screens (mobile-first)

Four destinations proposed: **แปล / ประวัติ / โมเดล / ตั้งค่า**. Floating native bottom bar with single moving active capsule from Sonapt. No second row of tabs cluttering home. Landscape/tablet: rail or 2-column, max content width about 960dp, overlay capped to 85% available width and configurable max width; no stretch to entire screen. Session controls persist when navigating.

| Screen | Layout / content | Essential states and interactions |
|---|---|---|
| Onboarding | logo, local privacy, choose source language, download pack | skip/revisit, no permission wall; ask at use |
| Home | title HanSub, ready chip, live status card, main CTA, 2×2 modes: YouTube / Screen / Image / Mic; recent profiles | ready/not ready/running/error; click a mode → setup |
| Session setup | mode, OCR/audio/hybrid segment, Chinese→Thai, engine, overlay preset, app sharing guide | capabilities shown per OS; unavailable mode disabled with explanation; test signal before start |
| Live session | actual audio level or OCR frame indicator, source badge, current subtitle preview, draft/refined status, latency, pause/stop | waiting, listening, capturing, translating, blocked, paused; no fake indicators |
| ROI editor | freeze captured frame, normalized crop handles, aspect/rotate, up to four zones | pinch/drag, reset, preview OCR; portrait/landscape profile, select region |
| Capture result / image | original image and translated blocks, toggle original/translated/split | import, crop, rotate, retry, copy, share by action; model unavailable, no text, protected |
| Floating subtitle | Thai text dominant, optional original, small source label; control pill hidden by default except handle | drag/resize/lock, pause/stop, capture once; tap opens controls; no hidden unstoppable capture |
| History | optional persistent toggle, searchable session list, timeline, source/time badges | replay text not audio; copy/export/delete/all clear; default session memory only |
| Model Manager | language packs/STT/local neural/cloud categories, storage, download size, engine status | progress, cancel/retry, verify, ready, incompatible, remove, test sample |
| Overlay customization | live sample, Thai/Chinese switch, font/color/opacity, alignment, width, position and safe-area | drag preview, reset, presets; do not start capture merely to preview |
| Settings | translation, appearance, privacy, device/permissions, updates, about | light/dark/system, reduced motion, diagnostics, clear data, version and update |
| Diagnostics | capability grid, permissions, source, audio level, recent sanitized error codes, benchmark | copy redacted report, no transcripts by default, start test explicitly |
| Glossary/profile | names, terms, per-series profiles, ROI/engine preferences | edit/import/export glossary, delete, reset context |

### 8.4 Text wireframes

```text
HOME                           LIVE
┌─────────────────────┐        ┌─────────────────────┐
│ HanSub       ● พร้อม │        │ ← YouTube   ● OCR   │
│ จีน → ไทย           │        │    กำลังอ่านซับ      │
│ ┌─────────────────┐ │        │  [สัญญาณจริง / ROI]  │
│ │ เริ่มแปลสด    ▶ │ │        │ ┌─────────────────┐ │
│ │ พร้อมใช้งาน     │ │        │ │ ในที่สุดเราก็พบกัน │ │
│ └─────────────────┘ │        │ │ 我们终于见面了   │ │
│ YouTube │ แปลหน้าจอ │        │ └─────────────────┘ │
│ แปลภาพ  │ ไมโครโฟน  │        │ OCR · Local · เวลา  │
│ โปรไฟล์ล่าสุด       │        │ [พัก] [หยุด]        │
│ แปล ประวัติ โมเดล ตั้งค่า│      │ ปรับกล่องซับ         │
└─────────────────────┘        └─────────────────────┘
IMAGE                          MODEL MANAGER
┌─────────────────────┐        ┌─────────────────────┐
│ ← แปลภาพ      นำเข้า │        │ โมเดล      พื้นที่ว่าง│
│ [ภาพ / crop preview]│        │ ภาษา zh → th   พร้อม│
│ [ต้นฉบับ | คำแปล]   │        │ OCR Chinese    พร้อม│
│ ข้อความแปลทีละบล็อก │        │ STT local   ดาวน์โหลด│
│ [คัดลอก] [แปลใหม่]   │        │ Neural    ตรวจเครื่อง│
│ แชร์ / บันทึก        │        │ Cloud      ไม่ได้ตั้งค่า│
└─────────────────────┘        └─────────────────────┘
```

### 8.5 UI approval deliverables (future phase)

Figma native editable or equivalent design file only after design work approved: component variants (default/pressed/disabled/loading/error), Light/Dark, 360×800 and 412×915 portrait, landscape 915×412, tablet 768dp+, overlays and empty/error states. Prototype flows: YouTube start, screen capture and crop, model install, pause/stop, update. Check Thai line wrap, captions over real video backgrounds, accessibility and tap targets. No UI implementation before approval of design if user requests design checkpoint.

## 9. Brand and launcher icon brief (plan only)

**Identity: HanSub / Han + Subtitle.** Distinct, readable at 24–48dp, flat vector, no gradient, no AI-sparkle ornament, no tiny glyphs, avoid copying Lumora/Tasora/Sonapt or common Google Translate mark. Candidate A chosen provisionally: H-caption — two vertical H stems with crossbar functioning as subtitle line; open caption bracket/silhouette implied by geometry. Solid jade background #126A53 or graphite #111318; white #FFFFFF glyph. Candidate B: two unequal subtitle lines within a minimally rounded speech-frame with one corner gap. Candidate C: simple Han-inspired strokes + two caption bars, avoid complex Chinese characters at small size. Compare all three at 24/48/72dp and against app drawer neighbors. Final selection by user, not fixed here.

Proposed A geometry: vector artboard 108×108; background solid; center safe-zone circle 66 diameter; H mark approximately 42×40 centered, stroke 7–8 units, corner round radius 3–4, negative space generous, avoid external drop shadow or embossed effects. Crossbar can be two separate short subtitle strokes only if H legibility remains. One monochrome foreground path, no text. Produce foreground/background layers separately; preview circular/squircle/rounded-square masks and themed mode. Notification icon white alpha silhouette, distinct from full launcher icon. Keep brand name `HanSub`, no `test` in launcher label. Test existing launcher icon bug from PR #4; manifest `android:icon` / `android:roundIcon`, resource resolution, adaptive `mipmap-anydpi-v26`, monochrome support on API 33+ (`v33` resource if needed), legacy mipmap densities. Clean-install and signed update checks across ColorOS and AOSP; launcher cache issue distinguish from missing resource. The final asset package in design phase should include master SVG, Android VectorDrawable XML, adaptive resources, monochrome layer, notification icon, PNG legacy exports, brand rules. No actual SVG/PNG generated in this planning-only document.

## 10. Privacy, storage, updater and accessibility

- Data minimization: no audio or screenshots persisted by default; in-memory ring/caches bounded. Explicit history opt-in with retention choice (session-only / 7 / 30 days / until deleted), app private storage, delete/export. Glossary local; cloud token encryption via Android Keystore migration. Never backup token/raw dialogue; honor allowBackup=false. No logs containing video content or secrets. Clear notice before cloud mode and separate consent for selected backend; local fallback without changing provider automatically.
- Permissions: ask only on demand; show human explanation, denial fallback and system settings route. MediaProjection requires fresh consent per session; callback onStop; foreground service notification with Stop and source. Do not request accessibility, screen scraping privileges, broad files or overlay for unrelated features. Handle Android 13 notification permission, Android 14 projection one-token/one-display constraints and newer target restrictions. Do not disable OS security/battery protections; provide optional ColorOS background guidance if user wants it.
- Updates: borrow Tasora/Sonapt pattern: stable release channel and separate debug/test channel; fetch release metadata with limited frequency, HTTPS, download to temp, verify SHA-256 against trusted release manifest, package ID, signature certificate and increasing versionCode; Android installer confirmation. Same official signing key across updates; never commit keystore or secrets. Debug signature mismatch may prevent install-over; warn backup and don't automatically uninstall. No replacing a published release asset silently. If Google Play distribution chosen, use allowed Play update flow and review policy separately.
- Accessibility: TalkBack labels/state, focus order, min touch target, scalable fonts, contrast, reduced motion, text copy, portrait/landscape, notification stop. Audio permission and capture status explained in Thai, not just icons/colors.

## 11. Performance and quality targets (proposed acceptance, not measurements)

Define a reproducible corpus: rights-cleared 100+ caption events with simplified/traditional Chinese, names, short dialogue, noisy/background music, moving scenes, CC, subtitle-free, English track, OCR hard cases and 20+ images. Separate tuning and holdout by source. Record device/OS/model/thermal/engine/network, 3 runs per route minimum. Baseline main and recovered stack. Compare using actual timestamps and human reviewers.

| Metric | Suggested initial target / gate |
|---|---|
| Existing features | 100% mandatory regression cases pass; no release blocker |
| OCR CER | ≤10% clean captions on labeled test set; difficult set reported separately |
| STT CER | ≤15% clean Mandarin benchmark, mixed film separate; if missed report and tune |
| Thai quality | mean ≥4/5 adequacy by 2 Thai/Chinese reviewers on holdout; compare baseline and no semantic regression |
| OCR-to-local Thai | P50 ≤0.8 s, P95 ≤1.8 s from visible stable caption to render on target device |
| STT-to-Thai | P50 ≤2.0 s, P95 ≤4.0 s from end of spoken segment to render; also report speech start→first partial |
| Cloud refine | no stale overwrite; timeout/fallback bounded; report P50/P95 and cost; no mandatory fast claim |
| Duplicates | ≤2% duplicate caption events on corpus; no self-capture feedback loop |
| Capture reliability | 20 repeated start/stop/rotate cycles; zero stuck capture/overlay, zero crash/ANR; consent revoke stops |
| UI | no main-thread I/O/inference; ≥95% frame budget at tested 60Hz preferred; measure via frame metrics |
| RAM/thermal/battery | 2h soak each P0 route; stable memory after warmup, record peak PSS and battery/thermal; provisional overhead goal ≤8 percentage points/hour over matched playback baseline; re-evaluate with user if hardware limits |
| Update | signed install-over preserves settings, models, user history; rejects tampered APK/wrong certificate/version |

Do not claim goals met without raw test results. CI unit test ≠ phone validation. Use Android instrumentation, logcat redacted, dumpsys meminfo, Perfetto/frame metrics where possible, fixed brightness/network and comparable video playback for battery. Test airplane mode and cloud timeout. Benchmark clock monotonic, distinguish capture-to-caption vs translation response-only. Release blocker: crashes, ANR, leaks, unexpected capture, wrong data disclosure, inability to stop, missing icon, regression in old modes, unsupported feature represented as ready.

## 12. Roadmap and version policy

Proposed numbering continues after verified highest existing version. Labels R0–R10 are work packages, not confirmation that old Phase 5–10 are complete. Example release candidate versions v0.8 onward only if free; confirm Git tags/versionCode first. Each phase must have PR, docs, unit + relevant device tests, status PASS/FAIL/BLOCKED/NOT RUN, feature matrix delta and user approval. Parallel work only on non-conflicting isolated tasks after R0; integrate serially.

| Phase | Priority / suggested version | Work / deliverables | Gate |
|---|---|---|---|
| R0 — Recovery audit | P0 / no version | audit branches/PRs/CI/APKs; baseline; reproduce broken features; integration strategy | approved feature matrix and baseline evidence |
| R1 — Core consolidation | P0 / v0.8 example | reconcile #3–#6 and selected #2; settings migration, state machine, launcher baseline, existing feature flags | regression green + physical device stop/migration |
| R2 — Capture repair | P0 / v0.9 | MediaProjection lifecycle, ROI real preview, rotation/stride, photo import, screenshot flow | repeated capture tests, no protected bypass, actual translated result |
| R3 — OCR and YouTube CC | P0 / v0.10 | ML Kit OCR stabilization, YouTube profiles, real OCR overlay, self-feedback exclusion | clean/short/seek/rotation corpus and end-to-end OCR verified |
| R4 — Internal audio + STT | P0 / v0.11 | Sonapt-like capture adapter, signal diagnostics, streaming Mandarin STT, fallback UX | native YouTube audio verified where permitted; mic unchanged; unsupported routes marked |
| R5 — Hybrid translation | P1 / v0.12 | arbitration, revision/cache, glossary, offline/cloud comparison, optional local neural | no duplicate/stale, corpus/latency measured, opt-in cloud verified |
| R6 — Design system & icon | P1 / design milestone | reference audit, Figma screens/tokens/components, 3 icon concepts, interaction prototype | user design approval; no code until design signoff |
| R7 — Native UI implementation | P1 / v0.13 | themes, navigation, session UI, overlay customizer, model manager, history & image result | screenshot review, accessibility, layout & old functionality tests |
| R8 — Model manager and utilities | P1 / v0.14 | downloads, integrity, profiles, transcript export, quick tile, signed updater | corrupted model/APK, migration, cancellation, offline regression |
| R9 — Optional enhancements | P2 / v0.15 or defer | TTS, authorized SRT/VTT import, extra OCR/STT candidates, tablet polish | separate feature flag; doesn't delay or break P0 |
| R10 — RC and release | P0 / v2.0.0-rc → stable after approval | full QA, 2h soak, security review, reproducible signed APK, release notes and guide | all P0 gates; user acceptance; disclose limitations; release only with approval |

R6 design planning can begin after R0 approval in parallel with core work, but R7 must wait for R6 signoff. R9 is not required for v2.0 if unstable. Version names examples only; preserve monotonic Android versionCode. Suggested branches `plan/r0-audit`, `feat/r2-capture`, etc. (not created). No forced push. For stacked changes use explicit base and verify merge ancestry. Maintain `docs/CHANGELOG.md`, `docs/FEATURE_MATRIX.md`, `docs/QA_MATRIX.md`, `docs/ARCHITECTURE.md`, `docs/USER_GUIDE_TH.md`, `docs/brand/`, `docs/releases/` (proposed locations; reuse existing docs if present).

## 13. QA checklist and release evidence

| Test ID | Test | Expected | Initial status |
|---|---|---|---|
| Q01 | Upgrade v0.3 / installed user build with same key | settings, packs, glossary intact; encrypted token migration | NOT RUN |
| Q02 | Mic Fast/Pivot/Cloud Lite/Quality | actual text/translation; offline fallback | NOT RUN |
| Q03 | Denied/revoked screen capture, rapid start-stop | cleanup, actionable message, no lingering notification | NOT RUN |
| Q04 | screenshot + imported Chinese image, rotated large image | crop aligned, Thai result/copy, no OOM | NOT RUN |
| Q05 | YouTube CC & burned-in Chinese | stable Thai overlay; no duplicate/self-loop | NOT RUN |
| Q06 | YouTube internal audio & headphones | recognized PCM and STT if policy allows; otherwise explain | NOT RUN |
| Q07 | protected content / blocked playback | no bypass, fallback only when allowed | NOT RUN |
| Q08 | hybrid seek / pause / scene switch | no stale old text, no double captions | NOT RUN |
| Q09 | landscape, Shorts, PiP, background, ColorOS | correct geometry/state or explicitly unsupported | NOT RUN |
| Q10 | model download cancel/resume/corrupt/low disk | no false ready, no partial load | NOT RUN |
| Q11 | cloud timeout, offline, invalid response, switch provider | local draft remains, no unintended sending | NOT RUN |
| Q12 | all themes, 200% text, TalkBack, reduced motion | readable layout, accessible controls | NOT RUN |
| Q13 | icon install/update, adaptive masks, monochrome | app icon and notification icon visible | NOT RUN |
| Q14 | history opt-in/off, delete/export | no persistent transcript by default, timestamps correct | NOT RUN |
| Q15 | APK update valid/tampered/wrong cert/wrong ID | correct install confirmation or rejection | NOT RUN |
| Q16 | two-hour session, memory, CPU, battery | documented results vs baseline, no leak/ANR | NOT RUN |
| Q17 | TTS with capture (optional) | no feedback loop; safe disable/stop | NOT RUN |

CI commands (adjust for wrapper/source actually available):

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
./gradlew :app:connectedDebugAndroidTest  # device / emulator required
# if wrapper absent use repository-documented Gradle version (main README: 8.11.1)
# backend: run repository-defined mocked tests, syntax/type checks; no live spend by default
```

Evidence template per phase: commit SHA, PR link, workflow run URL, APK SHA-256, applicationId/versionCode/signing channel, device model/OS/ColorOS, test IDs + actual outcome, screenshots/screen recordings of non-private test data, benchmark raw CSV, outstanding risks, rollback instructions. CI artifact available is not proof installable/working; emulator is not a substitute for physical playback capture. Manual tests must be performed by a tester who has the phone, not claimed by the agent.

## 14. Thai user manual to produce with implementation

Future final guide should include screenshots and instructions for:

1. Install official APK, distinguish test vs signed stable; update without uninstall only when package/signature match.
2. Download Chinese/Thai language packs and verify Ready; optional STT pack and offline test; cloud mode opt-in explained.
3. Open YouTube from HanSub or share link, enable CC, select Screen OCR, accept system sharing, choose ROI and start; move overlay away from source captions; stop in floating control or notification.
4. No CC: choose internal audio mode, approve playback capture, verify actual level and STT; if unavailable use OCR or microphone by choice. Explain Android 8/9 limitation.
5. Capture one screenshot, crop, select language, translate, copy or save intentionally. Import image via picker or share menu without full storage permission.
6. Set subtitle size/color/opacity/Chinese line, landscape preset and profile; switch theme/reduced motion.
7. Review history (if enabled), export SRT/VTT or delete. Explain that live timestamps are session-relative unless aligned with actual media metadata; don't promise exact video sync.
8. Troubleshoot blank frame, no audio, no text, missing model, overlay denied, offline/cloud failure, icon missing, app background stopped, update signature mismatch. Include diagnostics export with no content by default.
9. Explain source labels, measured latency, optional neural quality versus fast local and limitations; Thai TTS only if released.

## 15. Risks and decisions needing approval

- Actual installed build/version, APK signing key, Android firmware and device measurements unknown. Reno 15/ColorOS is the proposed primary target from prior user context, not a verified device test.
- Main is older than draft stack as seen in GitHub; there may be additional work not indexed. Need complete branch/PR audit before integration. Do not assume existing Phase 5–10 done.
- Android capture policies, protected content and OEM background limits are real constraints; no universal app support claim. YouTube captions API cannot fetch arbitrary captions without authorization.
- Thai/CJK accuracy depends on content, model and device; thresholds and KPI targets are starting proposals, not observed numbers. Additional OCR/STT and neural models must pass licensing, distribution and benchmark review.
- Graphite/Jade palette, provisional icon A, four tabs, version examples, privacy retention options, P0/P1 ordering and KPI values are design/planning decisions made without explicit user selection. All may be revised at approval.
- Separate stable and debug signing is proposed; cannot guarantee update over existing test installs. TTS/advanced model candidates may be deferred.
- No actual code, model download, UI assets, Figma file, build, release or physical tests were produced in this planning task.

## 16. Sources and reference links

GitHub (read-only):
- https://github.com/BunnyBubui/HanSub/blob/main/README.md
- https://github.com/BunnyBubui/HanSub/blob/main/app/src/main/AndroidManifest.xml
- https://github.com/BunnyBubui/HanSub/blob/main/app/build.gradle
- https://github.com/BunnyBubui/HanSub/commit/c30c98a78abb1bca16020d259e87b90ea68596ee
- https://github.com/BunnyBubui/HanSub/pull/2 — UI + Hy-MT2 draft
- https://github.com/BunnyBubui/HanSub/pull/3 — docs/PHASE_1_REGRESSION.md read via PR head
- https://github.com/BunnyBubui/HanSub/pull/4 — docs/PHASE_2_CAPTURE.md read via PR head
- https://github.com/BunnyBubui/HanSub/pull/5 — OCR draft description
- https://github.com/BunnyBubui/HanSub/pull/6 — docs/PHASE_4_TRANSLATION.md read via PR head
- https://github.com/BunnyBubui/LumaCamera/blob/main/README.md
- https://github.com/BunnyBubui/Tasora/blob/main/README.md
- https://github.com/BunnyBubui/Sonapt/blob/main/README.md
- Prior conversations: Lumora Graphite/glass/motion, Tasora ColorOS and lock safety, Sonapt capture and UX refresh, HanSub prior Phase 1–10 and missing icon. These are user preferences/history, not implementation proof.

Official platform references (consulted for feasibility):
- Android audio/video capture: https://developer.android.com/media/platform/av-capture
- Android playback configuration: https://developer.android.com/reference/android/media/AudioPlaybackCaptureConfiguration
- Android MediaProjection: https://developer.android.com/media/grow/media-projection
- RecognizerIntent (audio source optional capability): https://developer.android.com/reference/android/speech/RecognizerIntent
- YouTube captions download permissions: https://developers.google.com/youtube/data/reference/rest/v3/captions/download
- ML Kit OCR: https://developers.google.com/ml-kit/vision/text-recognition/v2/android
- ML Kit supported scripts: https://developers.google.com/ml-kit/vision/text-recognition/v2/languages

Candidate technology links for later verification, not assertions of compatibility: https://github.com/k2-fsa/sherpa-onnx ; https://github.com/ggml-org/whisper.cpp ; https://github.com/ggml-org/llama.cpp ; https://github.com/PaddlePaddle/PaddleOCR .

## 17. Handoff prompt (ใช้หลังผู้ใช้อนุมัติเท่านั้น)

> ใช้ HanSub_v2_Master_Development_Plan.md เป็น Product Specification. เริ่ม Phase R0 — Recovery Audit แบบ read-only เท่านั้น ตรวจ GitHub main และ Draft PR #2–#6 รวม branch/งาน Phase 5–10 ที่มีอยู่จริง ตรวจ CI, APK, versionCode, regression และ root causes ของ YouTube / capture / OCR overlay. ห้ามแก้ source, merge หรือ release จนกว่าฉันอนุมัติผล R0. สรุป feature matrix, dependency graph, risks, proposed integration branch, test evidence และสิ่งที่ต้องทดสอบบน OPPO Reno 15. แสดง NOT RUN สำหรับสิ่งที่ยังไม่ได้ทดสอบจริง. คงฟีเจอร์เดิมทั้งหมดและให้การออกแบบ UI/ไอคอนผ่าน checkpoint ก่อนนำไปใช้.

**End of proposal — no implementation authorized.**

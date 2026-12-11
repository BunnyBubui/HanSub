# HanSub — R0 Recovery Audit

> วันที่ตรวจ: 12 ธันวาคม 2026 (เวลาไทย) · ใช้แผน: HanSub_v2_Master_Development_Plan.md
> ขอบเขต: ตรวจแบบอ่านอย่างเดียว ยังไม่ได้แก้ source, push, สร้าง branch, merge หรือ release
> ทดลอง merge ในเครื่อง session แล้วยกเลิก (`git merge --abort`) ไม่มีอะไรถูกส่งขึ้น GitHub

## 1. สรุปสั้น

1. **มีงานพัฒนาแยกเป็น 2 สายที่ไม่เคยรวมกัน** ทั้งสองแตกจาก `main` ที่ commit `c30c98a`:
   - **Stack #3→#4→#5→#6** (v0.4–v0.7, versionCode 7) มีสถาปัตยกรรม, จับภาพหน้าจอ, OCR จีน, revision gate, cache และ cloud providers
   - **PR #2 `ui/lumora-glass`** (versionCode 1000+เลขรัน CI ล่าสุด 1049) มี UI Lumora, เสียงในเครื่อง (playback capture), STT บนเครื่อง (sherpa-onnx), Hy-MT2 (llama.cpp) และตัวตรวจอัปเดต
2. **PR #2 ใหญ่กว่าที่แผนเข้าใจมาก** มีงานที่แผนวางไว้ใน R4 (เสียงในเครื่อง + STT) และ R8 (ตัวตรวจอัปเดต) อยู่แล้วในรูป Draft จึงควรนำโค้ดจาก #2 มาใช้ต่อ แทนการเขียนใหม่โดยอิง Sonapt
3. **ติดตั้งทับกันไม่ได้:** APK ทั้งสองสาย, versionCode และกุญแจเซ็นไม่ตรงกัน (รายละเอียดในหัวข้อ 4)
4. **พบสาเหตุของปัญหาที่ผู้ใช้เจอ 3 ข้อ** ได้แก่ ไอคอนหาย, แปลหน้าจอแล้วไม่ขึ้นบนจอ และไม่มีโฟลว์แปลภาพ (หัวข้อ 5)
5. ทุก branch **build และ unit test ผ่านบน CI** แต่ไม่มี lint, ไม่มี instrumentation test และ **ยังไม่เคยทดสอบบนเครื่องจริง**

## 2. Branch, PR และ CI

| PR | Branch → base | Commit ล่วงหน้า main | Head | CI (build + unit test) |
|---|---|---|---|---|
| — | `main` | 0 | `c30c98a` | ผ่าน + publish `v0.3.0-preview` |
| #1 Draft | `test/hybrid-context-acceptance` → main | 2 (ฐาน `af9f0d8`) | `2dfb790` | ผ่าน |
| #2 Draft | `ui/lumora-glass` → main | 11 | `f688dfd` | ผ่าน + publish `preview-ui` |
| #3 Draft | `feature/v0.4-core-architecture` → main | 1 | `778bba8` | ผ่าน |
| #4 Draft | `feature/v0.5-screen-capture` → v0.4 | 3 | `b0611f9` | ผ่าน |
| #5 Draft | `feature/v0.6-intelligent-ocr` → v0.5 | 8 | `4b74c41` | ผ่าน |
| #6 Draft | `feature/v0.7-advanced-translation` → v0.6 | 22 | `f94beb2` | ผ่าน |
| — | `qa/phase-6-integration` | 0 (ชี้ที่ main) | `c30c98a` | — |

- ไม่พบ PR หรือ branch ของ Phase 5–10 เดิม (`qa/phase-6-integration` ไม่มีงานเพิ่มจาก main)
- PR #1 และ branch `qa/phase-6-integration` ไม่มีอยู่ในแผน
- ขั้นตอน CI ประกอบด้วย ติดตั้ง SDK → compile backend → backend test → `testDebugUnitTest` → `assembleDebug` → (เฉพาะ main) publish
- **ไม่มี** lint, ไม่มี `connectedAndroidTest`
- Build ใน session นี้: **NOT RUN** เพราะไม่มี Android SDK และเครือข่ายของ session บล็อก `dl.google.com`, `maven.google.com`, `services.gradle.org`

## 3. Conflict ระหว่าง #2 กับ stack (ทดลอง merge #2 เข้า v0.7)

| ไฟล์ | จุดที่ชน |
|---|---|
| `LiveTranslateService.java` | 11 |
| `ModelManagerActivity.java` | 5 |
| `MainActivity.java` | 2 |
| `AndroidManifest.xml` | 1 |
| `app/build.gradle` | 1 |
| `res/drawable/ic_launcher_foreground.xml` (add/add) | 1 |
| `res/mipmap-anydpi-v26/ic_launcher.xml` (add/add) | 1 |

รวม 7 ไฟล์ 22 จุด ส่วนที่หนักสุดคือ `LiveTranslateService` เพราะ stack แยก overlay/translation ออกไปเป็น class ใหม่ (−194 บรรทัด) ขณะที่ #2 เพิ่มเข้าไปในไฟล์เดิม +655 บรรทัด ทั้งสองฝั่งยังมีความต่างเชิงโครงสร้างดังนี้:

- Manifest: stack แยก `capture.CaptureService` (mediaProjection) ส่วน #2 ใช้ `LiveTranslateService` ตัวเดียวแบบ `microphone|mediaProjection`
- Gradle: #2 เพิ่ม NDK/CMake (llama.cpp, arm64), `sherpa-onnx-2.0.2.aar` (CI ดาวน์โหลด), Kotlin stdlib และกุญแจเซ็นร่วม ส่วน stack เพิ่ม `text-recognition-chinese:16.0.1`
- ไอคอน: ทั้งสองฝั่งแก้ไอคอนแยกกัน แต่ใช้ resource ต่างกัน

## 4. APK, versionCode และกุญแจเซ็น (ตรวจจาก APK ที่ดาวน์โหลดจาก release)

| Release | versionCode / name | SHA-256 ของ APK | Cert SHA-256 (ตัวต้น) | android:icon |
|---|---|---|---|---|
| `v0.3.0-preview` (main) | 3 / 0.3.0 | `9135d6e9…547f` | `fd7a7eba…` | **ไม่มี** |
| `preview-ui` (#2 `f688dfd`) | 1049 / 0.5.0 | `5de86ba2…abd7` | `a38e19c9…` | มี |
| Stack v0.7 (ไม่เคย publish) | 7 / 0.7.0 | — | default debug key ของ CI runner | มี |

ผลที่ตามมา:

- ถ้าเครื่องติดตั้ง `preview-ui` อยู่ APK ของ stack จะติดตั้งทับไม่ได้ เพราะ versionCode ต่ำกว่า (7 < 1049) และ cert ไม่ตรงกัน
- `v0.3.0-preview` กับ `preview-ui` ติดตั้งทับกันไม่ได้ เพราะ cert ต่างกัน
- **ความเสี่ยงด้านความปลอดภัย:** `app/hansub-debug.keystore` ถูก commit ไว้ในสาย #2 พร้อมรหัส `android` ผมยืนยันแล้วว่าตรงกับ cert ของ `preview-ui` จึงใครก็เซ็น APK ที่ติดตั้งทับ preview ได้ ใช้กับ preview ได้ แต่ **ห้ามใช้กับ stable** (แผนข้อ 10)
- CI ของ #2 แทนที่ไฟล์ APK ใน release เดิมด้วย `--clobber` ขัดกับแผนข้อ 10 ที่ห้ามแทนที่ asset เงียบๆ

## 5. สาเหตุของปัญหา (จาก source)

| อาการ | สาเหตุที่พบ | สถานะ |
|---|---|---|
| ไอคอนแอปหาย | Manifest ของ `main` ไม่มี `android:icon` (ยืนยันจาก APK v0.3) | แก้แล้วทั้งใน #4 และ #2 แต่คนละแบบ → ต้องเลือก |
| แปลหน้าจอแล้วไม่ขึ้นบนจอ | `CaptureService` ส่งผล OCR + คำแปลไปที่ string `status` ที่แสดงใน `CaptureActivity` เท่านั้น และ**ไม่ได้เรียก `SubtitleOverlay`** | ยังไม่ได้แก้ (R3) |
| ใช้ไมค์กับจับหน้าจอพร้อมกันไม่ได้ | `CaptureService` ปฏิเสธเมื่อโหมดไมค์ทำงานอยู่ ("กรุณาหยุดโหมดไมโครโฟนก่อน") | ออกแบบไว้แบบนั้น จะแก้ใน Hybrid (R5) |
| แปลภาพ / จับภาพครั้งเดียว / แชร์ภาพเข้าแอป | ไม่มีโค้ดใน branch ใดเลย (ไม่มี Photo Picker, `ACTION_SEND`, `OPEN_DOCUMENT`) | ต้องเขียนใหม่ (R2) |
| ดาวน์โหลดโมเดล (SenseVoice, Zipformer, Hy-MT2 ~1.1 GB) | ไม่มีการตรวจ SHA-256 ใน #2 | ต้องเพิ่ม (R8) |
| อัปเดตแอป | `UpdateChecker` ใน #2 แค่อ่านเลข versionCode จากโน้ตของ release แล้วให้ผู้ใช้ดาวน์โหลดเอง ไม่ได้ตรวจ APK | ต้องเพิ่มการตรวจ (R8) |

ข้อดีที่พบ: `CaptureService` ทำงาน OCR บน `HandlerThread` แยก มี epoch ป้องกันผลเก่า และปิด `ImageReader`/projection ตอนหยุดอย่างถูกต้อง

## 6. Feature matrix (จาก source จริง)

สถานะ: **Existing** = มีใน main · **Draft** = มีใน PR · **Missing** = ยังไม่มี · ทุกข้อยังไม่ได้ทดสอบบนเครื่องจริง

| ID | Feature | สถานะ | อยู่ที่ไหน |
|---|---|---|---|
| F01 | แปลสดจากไมโครโฟน | Existing | main; #2 เพิ่ม STT บนเครื่อง, draft ระหว่างพูด, แยกผู้พูด |
| F02 | อ่านซับ YouTube ด้วย OCR | Draft (ไม่ขึ้นบน overlay) | #4 จับภาพ + ROI, #5 OCR จีน, #6 แปลต่อ ROI |
| F03 | ถอดเสียงจากเสียงในเครื่อง | Draft | #2 `MicFeeder.startPlayback` + SenseVoice/Zipformer + Silero VAD |
| F04 | จับภาพหน้าจอครั้งเดียวแล้วแปล | Missing | — |
| F05 | นำเข้า/แชร์ภาพ | Missing | — |
| F06 | Smart Hybrid OCR + STT | Missing | สองสายยังไม่ได้รวมกัน |
| F07 | OCR ต่อเนื่อง + overlay | Draft บางส่วน | มี OCR, ยังไม่มี overlay, ยังไม่มีการกันอ่านซับของตัวเอง |
| F08 | Fast / Pivot / Cloud | Existing + Draft | main มี ML Kit/Pivot/Gemini; #6 เพิ่ม GPT/Claude แบบ opt-in |
| F09 | Model Manager / neural offline | Existing + Draft | #2 มี Hy-MT2 + ASR models (ยังไม่ตรวจ hash) |
| F10 | ปุ่มลอย / โปรไฟล์ | Draft | #4 มีโปรไฟล์ ROI; #2 กล่องซับปรับขนาดได้ |
| F11 | Transcript / glossary | Existing บางส่วน | glossary มีใน main; ยังไม่มี export SRT/VTT |
| F12 | ธีม / ไอคอน | Draft | #2 Lumora Graphite; ไอคอนใน #4 และ #2 |
| F13 | อัปเดตในแอป | Draft บางส่วน | #2 ตรวจเลขเวอร์ชันได้ แต่ยังไม่ตรวจ APK |
| F14 | พากย์ไทย TTS | Missing | — |
| F15 | Diagnostics | Draft บางส่วน | stats ใต้ซับใน #2, metrics ใน #6 |
| F16 | Quick Settings / share link | Missing | — |
| F17 | นำเข้า SRT/VTT | Missing | — |

## 7. แนวทางรวมงานที่เสนอสำหรับ R1 (รออนุมัติ)

1. สร้าง `integration/r1` จาก `feature/v0.7-advanced-translation` (`f94beb2`) เพราะสายนี้มีโครงสร้างโมดูล, revision gate และ CaptureService ที่ตรงกับสถาปัตยกรรมในแผน
2. นำส่วนของ #2 มาทีละ PR เล็ก แต่ละชิ้นอยู่หลัง feature flag ตามลำดับนี้:
   1. versionCode/signing
   2. ไอคอน (เลือกแบบเดียว)
   3. `MicFeeder` playback capture
   4. `LocalAsr` + `LocalModels` (sherpa-onnx)
   5. Hy-MT2/llama.cpp
   6. UI Lumora ซึ่งควรรอ R6 ตามแผน หรือให้คุณยกเว้น
3. ตั้งเลข versionCode ให้สูงกว่า 1049 เสมอ เพื่อให้ติดตั้งทับ `preview-ui` ได้
4. Preview ใช้กุญแจร่วมเดิมไปก่อน ส่วน stable สร้างกุญแจใหม่เก็บใน GitHub Secrets และไม่ commit
5. เพิ่ม lint ใน CI ก่อนเริ่มแก้โค้ด
6. ปิด PR #3–#6 และ #2 เมื่อ integration ผ่าน gate โดยไม่ merge ทั้ง stack ซ้ำ

## 8. ต้องทดสอบบน OPPO Reno 15 (ทั้งหมด NOT RUN)

- เวอร์ชัน/แหล่ง APK ที่ติดตั้งอยู่ตอนนี้: `adb shell dumpsys package th.hansub.live | grep -E "versionCode|signatures"` หรือดูจาก "ข้อมูลแอป"
- `preview-ui` 1049 ใช้งานได้จริงไหม:
  - ไมค์
  - เสียงในเครื่องกับ YouTube ทั้งลำโพงและหูฟัง
  - SenseVoice
  - Hy-MT2 (RAM/ความร้อน)
  - ไอคอน
- APK ของ v0.7 (ดาวน์โหลดได้จาก artifact ของ CI แต่ต้องถอน preview ก่อน เพราะ cert ต่างกัน ควรสำรองข้อมูลก่อน): จับภาพ → ROI → OCR → คำแปลขึ้นในหน้า Capture หรือไม่
- Q01–Q03, Q05–Q06, Q09, Q13 จากแผนข้อ 13

## 9. หลักฐาน

- Commit: main `c30c98a`, v0.7 `f94beb2`, #2 `f688dfd`
- CI run ล่าสุดของ v0.7: build success (2026-12-09 01:53 UTC); #2: success (2026-11-22 13:06 UTC)
- APK SHA-256 เต็ม:
  - `v0.3.0-preview`: `9135d6e97b0ec8e32e519dff72a00c31bc481ce654718f017658db7862ca547f`
  - `preview-ui`: `5de86ba246a127d4b4907499a473f2b68f1d79efe3942d5d84ba122dffababd7`
- Cert SHA-256 เต็ม:
  - v0.3: `fd7a7ebae81c334589a3561a26e8663704abcf79cb74bffcc3a9bd39fc263ef1`
  - preview-ui / `hansub-debug.keystore`: `a38e19c9d0448610d52e55c9cc45cae3f0ec8575cbd86920d46398b801479b6c`
- สิ่งที่ยังไม่ได้ทำ:
  - Build ในเครื่อง
  - Lint
  - Instrumentation test
  - ทดสอบบนอุปกรณ์จริง
  - ตรวจ license ของ llama.cpp / Hy-MT2 / sherpa-onnx / SenseVoice

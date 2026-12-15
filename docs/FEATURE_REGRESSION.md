# HanSub ตาราง Feature Regression (0.8.0-r1 → 0.9.0-r1)

Baseline: branch `integration/r1` commit `4f57c7c` (versionName 0.8.0-r1, versionCode 1082 จาก CI run 48967353114: build, unit test 84 รายการ, lint, assemble ผ่าน)
Candidate: branch `feat/hansub-live-screen-translation` (versionName 0.9.0-r1, versionCode = 1000 + เลขรัน CI)

สถานะ: **PASS** = ผ่านการทดสอบที่ระบุ, **NOT TESTED** = ยังไม่ได้ทดสอบบนเครื่องจริง (ไม่มีอุปกรณ์หรือ emulator ใน environment นี้), **BLOCKED** = ทำไม่ได้เพราะข้อจำกัดที่ระบุ
"CI" หมายถึงคอมไพล์ผ่าน + unit test ผ่านบน GitHub Actions เท่านั้น ไม่ใช่การทดสอบการใช้งาน

## ฟีเจอร์เดิม (ต้องไม่หาย)

| ฟีเจอร์ | ไฟล์หลัก | สิ่งที่เปลี่ยน | หลักฐาน | สถานะ |
|---|---|---|---|---|
| แปลเสียงจากไมโครโฟน | `LiveTranslateService`, `MicFeeder` | จับ SecurityException ชัดเจน, บันทึกประวัติถ้าเปิด, ซับปรับขนาดได้ | CI, `MicFeederTest` | NOT TESTED (เครื่อง) |
| แปลเสียงในเครื่อง (AudioPlaybackCapture) | `LiveTranslateService`, `MicFeeder` | ไม่เปลี่ยน logic | CI | NOT TESTED |
| ถอดเสียงในเครื่อง SenseVoice / Zipformer, VAD, แยกผู้พูด | `LocalAsr`, `LocalModels`, `SpeakerSplit` | ไม่เปลี่ยน | CI, `SpeakerSplitTest`, `StreamCommitTest` | NOT TESTED |
| ตัวรู้จำเสียงของ Android | `LiveTranslateService` | ไม่เปลี่ยน | CI | NOT TESTED |
| แปล ML Kit โหมดเร็ว / ผ่านอังกฤษ | `LocalTranslationEngine` | ไม่เปลี่ยน (โหมดใหม่ใช้ `MlKitProvider` แยก) | CI, `TranslationCacheTest` | NOT TESTED |
| Hy-MT2 ในเครื่อง | `LocalTranslator`, `TranslatorModel`, `LlmNative` | ไม่เปลี่ยน | CI (native build) | NOT TESTED |
| โหมดคลาวด์ 4 แบบ | `RemoteContextTranslator`, `CloudActivity` | ชื่อตัวละครบันทึกเป็น glossary กลาง (ยังเขียน key เดิม `character_names`) | CI, `TranslatePromptTest`, backend test | NOT TESTED |
| ซับบนจอ (OCR เฉพาะกรอบ) และวางกรอบบนแอป | `CaptureService`, `CaptureActivity`, `RoiPlacer` | รวมซับที่ค่อยๆ ขึ้นเป็นบรรทัดเดียว, ใช้ glossary, ประวัติ | CI, `TextConsensusTest`, `RoiPlacerTest`, `SubtitleMerger` test | NOT TESTED |
| แชร์ลิงก์ YouTube เพื่อแปลซับ | `ShareLinkActivity`, `YouTubeLink` | ข้อความที่ไม่ใช่ลิงก์ไปหน้าแปลข้อความแทนการแจ้งว่าไม่ใช่ลิงก์ | CI, `YouTubeLinkTest` | NOT TESTED |
| แปลภาพ, จับหน้าจอครั้งเดียว, ครอบบางส่วน | `ImageTranslateActivity`, `SnapshotService` | เพิ่มมุมมองแปลทับภาพ, แชร์คำแปล, ประวัติ | CI, `ImageTranslateTest` | NOT TESTED |
| ส่งออกซับ SRT/VTT/TXT | `Exporter`, `Transcript` | ไม่เปลี่ยน | CI, `TranscriptTest` | NOT TESTED |
| จัดการโมเดล (ชุดภาษา, ถอดเสียง, Hy-MT2) พร้อม SHA-256 | `ModelManagerActivity`, `ModelHash` | เพิ่มชุดญี่ปุ่น/เกาหลี, ข้อมูล OCR, สัญญาอนุญาต, พื้นที่ว่าง, Wi-Fi only, ห้ามลบระหว่างเซสชัน | CI, `ModelHashTest` | NOT TESTED |
| ตรวจสอบระบบและปุ่มแก้ไข | `DiagnosticsActivity` | ไม่เปลี่ยน | CI, `DiagnosticsTest` | NOT TESTED |
| ตรวจอัปเดตรุ่นทดสอบ (API + ฟีด) | `UpdateChecker` | ไม่เปลี่ยน รุ่น `preview-feat-*` ไม่ถูกเสนอเป็นอัปเดต | CI, `UpdateCheckerTest` | NOT TESTED |
| ธีมสว่าง/มืด/ตามระบบ, แอนิเมชัน | `Glass`, `Motion`, `Ui` | accent เปลี่ยนเป็น teal | CI, `GlassTest` (คอนทราสต์ทั้งสองธีม) | NOT TESTED |
| ไอคอนแอป | `res/mipmap-anydpi-v26`, `res/drawable` | ออกแบบใหม่ (สองกรอบข้อความ), มี monochrome แยก, ย่อเข้า safe zone | render ตรวจด้วยตา (ไม่ใช่บนเครื่อง), CI aapt | NOT TESTED (launcher จริง) |
| applicationId, การเซ็น | `app/build.gradle` | ไม่เปลี่ยน: `th.hansub.live` + preview key (CI ตรวจ signer) | CI step "Verify APK can install over preview-ui" | PASS (ลายเซ็น) / NOT TESTED (ติดตั้งทับบนเครื่อง) |
| ข้อมูลผู้ใช้เดิม (prefs, โมเดล) | - | ไม่เปลี่ยน key เดิม เพิ่ม key ใหม่ (`glossary_v1` คัดลอกจาก `character_names` ครั้งแรก) | code review | NOT TESTED |

## ปัญหาที่เคยมี

| ปัญหา | สถานะในรุ่นนี้ | สถานะ |
|---|---|---|
| ไอคอนหาย | adaptive icon ครบ (foreground, background, monochrome), มีทั้ง ic_launcher และ ic_launcher_round, minSdk 26 จึงไม่ต้องมี PNG legacy | NOT TESTED บน launcher ของ ColorOS |
| จับภาพแล้วแปลไม่ขึ้น | โหมดใหม่วางคำแปลบนจอโดยตรง; เมื่อไม่มีสิทธิ์แสดงทับ ปุ่มเริ่มจะพาไปขอสิทธิ์ และมีทางเลือกแปลภาพครั้งเดียว | NOT TESTED |
| แปลซับ YouTube | ใช้ OCR ซับที่มองเห็นบนจอ (โหมดซับวิดีโอ หรือเลือกพื้นที่) ไม่ดึง caption track | NOT TESTED |
| ปัดหน้าไม่ได้ (รุ่น 1080) | แก้ใน 1080 แล้ว ไม่ถูกแตะในรุ่นนี้ | NOT TESTED |
| ตรวจอัปเดตไม่ได้ (รุ่น 1082) | ฟีด fallback ใน 1082 ยังอยู่ | NOT TESTED |

## ฟีเจอร์ใหม่

| ฟีเจอร์ | ไฟล์หลัก | หลักฐาน | สถานะ |
|---|---|---|---|
| แปลทั้งหน้าจอ, เลื่อนอ่าน, เฉพาะพื้นที่ วางคำแปลตรงตำแหน่ง | `LiveScreenService`, `PageOcr`, `InlineOverlay` | CI; logic: `TrackingTest`, `SessionMachineTest` | NOT TESTED (เครื่อง) |
| ตรวจการเปลี่ยนของจอแบบเบา + mask กล่องของตัวเอง + เดาการเลื่อน | `FrameDiffer` | `TrackingTest` (strides, mask, scroll, black) | PASS (unit) |
| ติดตามตำแหน่งข้อความ id คงที่ | `RegionTracker` | `TrackingTest` | PASS (unit) |
| ไม่แสดงคำแปลเก่าผิดตำแหน่ง (generation, version, unverified) | `SessionMachine`, `LiveScreenService` | `SessionMachineTest` (stale generation), code review | PASS (unit) / NOT TESTED (เครื่อง) |
| Router: cache LRU+TTL, single flight, retry 1 ครั้ง, fallback, timeout, ตรวจผลว่าง/ไม่แปล | `TranslationRouter` | `TranslationCoreTest` | PASS (unit) |
| Glossary กลาง หน้าแก้ไข นำเข้า/ส่งออก | `Glossary`, `GlossaryActivity` | `TranslationCoreTest` | PASS (unit) / NOT TESTED (UI) |
| ประวัติแบบ opt-in ค้นหา ลบ อายุเก็บ | `HistoryStore`, `HistoryActivity` | `HistoryStoreTest` | PASS (unit) / NOT TESTED (UI) |
| แปลข้อความ (พิมพ์, วาง, แชร์, เมนูเลือกข้อความ) | `TextTranslateActivity` | CI | NOT TESTED |
| แถบลอย: พัก/ต่อ, อ่านใหม่, มุมมอง 3 แบบ, โหมด, ภาษา, สลับ, ย่อ, หยุด, ลากและจำตำแหน่ง | `FloatingControls` | CI | NOT TESTED |
| เส้นขอบจอระหว่างแปล ปิดได้ ลดการเคลื่อนไหวตามระบบ | `InlineOverlay` | CI | NOT TESTED |
| ตรวจภาพถูกป้องกัน (FLAG_SECURE) | `FrameDiffer.black`, `LiveScreenService` | `TrackingTest.blackFrameIsReported` | PASS (unit) / NOT TESTED (เครื่อง) |
| Onboarding ทีละขั้น ข้ามได้ | `OnboardingActivity` | CI | NOT TESTED |
| ตั้งค่า overlay และซับ (ทึบ, ขนาด, บรรทัด, สองภาษา) ซับยาวไม่ถูกตัด | `SettingsActivity`, `SubtitleFit` | CI | NOT TESTED |
| ชุดวัดคุณภาพในเครื่อง | `QualityBenchmark`, `zh_th_v1.tsv` | `MetricsTest` (ชุดข้อมูล 100 คู่, CER, chrF, recall) | PASS (unit) / NOT TESTED (รันบนเครื่อง) |

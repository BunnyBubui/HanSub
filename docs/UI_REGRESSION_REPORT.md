# UI Regression Report (0.10.0-r1)

Branch `feat/overlay-studio-signature-motion` · PR #10 · ฐานเทียบ 0.9.0-r1 (`40e8cbf`)

## สรุปตรงๆ

- ไม่มีอุปกรณ์ Android หรือ emulator ใน environment นี้ จึง **ไม่มีภาพก่อน/หลังจากเครื่องจริง** และรายการที่ต้องดูบนจอเป็น **NOT TESTED**
- ที่รันได้จริง: unit test บน JVM (CI และในเครื่อง), lint, build APK, ตรวจ APK ด้วย androguard
- ตามเกณฑ์ของสเปก งานนี้ **ยังไม่ถือว่าเสร็จสมบูรณ์** จนกว่ารายการ GEO/EDIT/MOTION/PERF บนเครื่องจริงจะผ่าน

## ผลแต่ละรายการ

| ID | ผล | หลักฐาน / สิ่งที่ยังขาด |
|---|---|---|
| GEO-01 | PASS (JVM) · NOT TESTED (เครื่อง) | `GeometryTest.everyPlacementStaysInside`, `calloutChoosesASideThatFits`: ทุกกล่องรวมระยะขอบอยู่ใน safe area; ข้อความยาวมีแตะเพื่อขยาย (โค้ด `SubtitleCard`) ยังไม่ได้ดูบนจอ |
| GEO-02 | PASS (JVM, จำลอง) · NOT TESTED (เครื่อง) | `GeometryTest`: 320/360/393/411 dp × density 2.0/2.625/2.75/3.0/3.5 × แนวตั้ง/แนวนอน/รอยบาก/แบ่งจอ; `safeBoundsNeverCountBarsTwice`; `RoiPlacerTest.landscapeBoxStaysOutOfBarsAndCutout` |
| GEO-03 | PASS (JVM) · NOT TESTED (เครื่อง) | `captureIsTheInverseOfPlace` (แปลงไปกลับและคืนตำแหน่งหลังหมุน); การหมุน 10 รอบระหว่าง session/edit ต้องทำบนเครื่อง |
| GEO-04 | PASS (JVM) | `TrackingTest` ทดสอบ `CoordinateMapper` (crop/scale/rotation) จากงานก่อนหน้า ไม่เปลี่ยนในงานนี้ |
| EDIT-01 | NOT TESTED | ลาก/ย่อขยาย/หยิก/ตัวเลข บนเครื่อง; logic clamp ผ่าน `clampFollowsTheContract`, `RoiPlacerTest.cornersResizeButNeverInvert` |
| EDIT-02 | NOT TESTED | Save/Cancel/Reset/Lock/Snap/Undo; `snapPullsToEdgesAndCentre` ผ่าน |
| EDIT-03 | PASS (JVM) · NOT TESTED (เครื่อง) | `profileRoundTripsAndSurvivesDamage`, `geometryCodecRejectsDamage`, `legacySettingsCarryOver`; ติดตั้งทับ 0.9.0 แล้วค่าตั้งเดิมยังอยู่ ต้องตรวจบนเครื่อง |
| STYLE-01 | NOT TESTED | ตัวอย่างใน Studio และ overlay ใช้ตัววาดเดียวกัน; `styleValidatesEveryRead`, `presetsReallyDiffer` ผ่าน |
| STYLE-02 | NOT TESTED | ไทย/จีน/อังกฤษ/emoji, font scale 1.0/1.3/2.0 |
| MOTION-01 | PASS (JVM) · NOT TESTED (เครื่อง) | `bubblesHitKeyframesOnPagesAndMoveContinuously`, `swipeSettlesAndDotsMorph`; ปัดเร็ว/กดระหว่าง animate/หมุนจอ ต้องดูบนเครื่อง |
| MOTION-02 | NOT TESTED | แถบลอย ขยาย/ลาก/ดูด, ซับใหม่, คำแปลเลื่อนตาม |
| MOTION-03 | PASS (JVM) · NOT TESTED (เครื่อง) | `levelsScaleTime` (Off = 0 ms, ไม่ใช่ ambient, ระบบปิด animation = Off), `springSettlesWithoutLongWobble` |
| PERF-01 | NOT TESTED | ตัวเลข JVM ใน `BENCHMARK.md` §5.1 เท่านั้น |
| PERF-02 | NOT TESTED | 30 นาที, เริ่ม/หยุด 20 รอบ |
| REG-01 | PASS (build/unit) · NOT TESTED (เครื่อง) | ทุกโหมดเดิมยัง compile และใช้ engine เดิม; ซับจากจอและจากเสียงเปลี่ยนตัววาดเป็น `SubtitleWindow` ต้องตรวจบนเครื่อง |
| SEC-01 | PASS (โค้ด) · NOT TESTED (เครื่อง) | ไม่ log ภาพ/เสียง/ข้อความ; หน้าต่าง probe แตะไม่ได้และ alpha 0; แตะทะลุใช้ความทึบตามเพดานของระบบ; FLAG_SECURE ไม่หลบ |
| APK-01 | ดูส่วน APK ใน PR/ข้อความส่งมอบ | ตรวจ package, version, signer, permission ด้วย androguard; ติดตั้งทับบนเครื่อง NOT TESTED |

## รายการตรวจบน OPPO Reno 15 (ทำตามลำดับ)

1. ติดตั้งทับ 0.9.0-r1 → เปิดแอป ไม่ขึ้นหน้าแนะนำซ้ำ, ตั้งค่า → การเคลื่อนไหว → ดูบทแนะนำอีกครั้ง: ปัดไปกลับเร็วๆ 10 ครั้ง, กดถัดไป/ย้อนระหว่างฟองกำลังเคลื่อน, หมุนจอ ไม่ค้าง หน้าไม่ข้าม
2. ตั้งค่าระบบ → ปิดภาพเคลื่อนไหว → เปิดหน้าแนะนำ: ฟองนิ่ง ปุ่มทำงานทันที
3. แปลบนหน้าจอ → เฉพาะพื้นที่ → หมุนเป็นแนวนอน (gesture nav และ 3 ปุ่ม): ลากกรอบไปทุกขอบและมุม กรอบ ที่จับ และแถบคำแนะนำ **ไม่เข้าไปใต้แถบนำทางหรือรอยบาก** (บั๊กเดิม)
4. ซับวิดีโอ แนวนอน: กดค้างที่ซับ → ลากไปทุกขอบ ย่อขยายทุกมุม หยิก ย้อน ยกเลิก (กลับที่เดิมรวมขนาดตัวอักษร) เสร็จ → หมุนจอ 10 รอบ ซับกลับมาที่ตำแหน่งของแต่ละแนว
5. ปรับแต่งการแสดงผล: ลองทุกพรีเซ็ต, ทุก slider ระหว่างที่การแปลยังทำงาน (สลับแอปไปดู) ค่าใหม่มีผลทันที
6. ล็อก/แตะทะลุ: แตะผ่านซับไปยังวิดีโอได้ (ColorOS อาจต่างจาก AOSP)
7. แปลบนจอ แบบกล่องข้างต้นฉบับและแผงรวม กับข้อความชิดขอบซ้าย/ขวา
8. ฆ่าแอปจาก recent แล้วเปิดใหม่: โปรไฟล์ยังอยู่
9. `adb shell dumpsys gfxinfo th.hansub.live reset` → ปัดหน้าแนะนำ 20 ครั้ง → `dumpsys gfxinfo` จด Janky frames, p50/p95

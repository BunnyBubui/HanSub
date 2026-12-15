# HanSub Test Report (0.9.0-r1)

วันที่: 14 ธันวาคม 2026 (เวลาไทย) · branch `feat/hansub-live-screen-translation` · PR #9 (base `integration/r1`)

## 1. Environment

| รายการ | ค่า |
|---|---|
| เครื่องพัฒนา | Linux x86-64 ใน cloud session, 2 cores, OpenJDK 21 |
| Android SDK ในเครื่องพัฒนา | **ไม่มี** (โดเมน dl.google.com และ maven.google.com ถูกบล็อก) จึง build Android ในเครื่องไม่ได้ |
| CI | GitHub Actions `ubuntu-latest`, JDK 17, SDK 35, build-tools 35.0.0, NDK 27.2.12479018, CMake 3.22.1, Gradle 8.11.1 |
| อุปกรณ์ Android / emulator | **ไม่มี** ไม่มีการติดตั้งหรือรันแอปจริงในงานนี้ |
| ผู้ประเมินคำแปล | ไม่มี |

## 2. คำสั่งและผล

| ขั้น | คำสั่ง | ที่รัน | ผล |
|---|---|---|---|
| Unit test ชั้น core (Java ล้วน) | `javac` + `org.junit.runner.JUnitCore` ทุก class ใน session, tracking, translation, data, diagnostics | เครื่องพัฒนา | **PASS** 39/39 |
| Backend syntax + unit test | `python -m compileall -q backend`, `python -m unittest -v test_translation` | CI | **PASS** |
| Android unit test ทั้งหมด | `gradle :app:testDebugUnitTest` | CI | **PASS** (120 เมธอด `@Test` ในซอร์ส; baseline มี 84) |
| Lint | `gradle :app:lintDebug` | CI | **PASS** Error 0, Warning 59 (baseline: Error 5, Warning 59) |
| Build | `gradle :app:assembleDebug` (รวม llama.cpp native arm64) | CI | **PASS** |
| ตรวจ APK | `aapt2 dump badging`, `apksigner verify --print-certs`, SHA-256 | CI | **PASS** signer = preview key `a38e19c9…`, versionCode > 1049 |
| ตรวจ APK ซ้ำนอก CI | androguard (package, version, SDK, activities, services, permissions, ABI, signer) | เครื่องพัฒนา | ดูข้อ 4 |
| `./gradlew tasks` | ไม่มี Gradle wrapper ใน repository, CI ใช้ `gradle` ที่ติดตั้งโดย `gradle/actions/setup-gradle` | - | ไม่เกี่ยว |
| connectedAndroidTest | ไม่มี instrumentation test และไม่มีอุปกรณ์ | - | **NOT TESTED** |

CI runs (ทั้งหมดอยู่ใน PR #9):

| Run | Commit | Event | ผล |
|---|---|---|---|
| 49161446837 | b718e78 | pull_request | success (ครั้งแรกที่รวมโค้ดทั้งหมด) |
| 49162079863 / 49162086028 | 75aa89f | push / pull_request | success, publish `preview-feat-1085` |
| 49164548512 / 49164552894 | 95c1851 | push / pull_request | success, lint Error 0 |
| (ล่าสุดใน PR) | commit สุดท้ายของ branch | push / pull_request | ดูหน้า PR |

APK ที่ CI สร้างเผยแพร่เป็น GitHub pre-release `preview-feat-<versionCode>` (Actions artifacts ดาวน์โหลดจาก session นี้ไม่ได้ เพราะ blob storage ถูกบล็อก)

## 3. Unit test ใหม่ที่ครอบ spec

| หัวข้อใน spec | Test |
|---|---|
| text normalization | `TranslationCoreTest.normalizerKeepsPunctuationAndJoinsCjkLines` |
| language routing | `TranslationCoreTest.routerDetectsScripts`, `stickyLanguageDoesNotFlipOnShortText` |
| glossary | `TranslationCoreTest.glossaryParsesAppliesAndSigns`, `glossaryChangesInputAndCacheKey` |
| cache invalidation, single flight | `TranslationCoreTest.ttlCacheExpiresAndEvicts`, `routerCachesAndJoinsDuplicates`, `glossaryChangesInputAndCacheKey` |
| provider timeout, retry, fallback, result validation | `routerRetriesOnceThenFallsBack`, `routerTimesOutAndIgnoresLateAnswer`, `routerRejectsUntranslatedAndDoesNotCacheIt`, `routerSkipsSameLanguageAndEmpty` |
| bbox mapping | `TrackingTest.boxGeometry`, `mapperRoundTrip` |
| tracker, scroll | `TrackingTest.trackerKeepsIdsAndFollowsScroll`, `trackerDropsWhatIsGoneAndKeepsWhatIsHidden`, `trackerMarksChangedText`, `readingOrderIsTopDownLeftRight` |
| change detection, strides, self-capture exclusion mask | `TrackingTest.differFindsChangedAreaAndRespectsStrides`, `maskHidesOwnOverlay`, `differRecognisesScroll` |
| protected content signal | `TrackingTest.blackFrameIsReported` |
| stale generation rejection, mode/state transitions | `SessionMachineTest` (6 tests) |
| duplicate subtitles | `TrackingTest.subtitleMergerJoinsGrowingCaptions`, `TextConsensusTest` |
| settle timing | `TrackingTest.settleGateWaitsForStillnessAndHiddenOverlay` |
| history, migration-safe file format | `HistoryStoreTest` (เพิ่ม/ค้น/ลบ/ล้าง/อายุ/จำนวนสูงสุด/escape) |
| metrics, corpus integrity | `MetricsTest` (CER, chrF, percentile, recall, ชุดข้อมูล 100 คู่ไม่ซ้ำ) |

Integration แบบ mock frame → OCR → translation → render บน Android: **NOT TESTED** (ต้องใช้ Robolectric หรือ instrumentation ซึ่งไม่มีใน repository และเพิ่ม dependency ไม่ได้จาก session นี้) ส่วนที่เป็น logic ทดสอบผ่าน class ที่แยกออกมาข้างบน

## 4. ตรวจ APK

ผลจากการตรวจ APK ที่ส่งมอบ (ดูชื่อไฟล์และ SHA-256 ในข้อความส่งมอบและหน้า PR): package `th.hansub.live`, versionName `0.9.0-r1`, minSdk 26, targetSdk 35, signer `a38e19c9…` (preview key เดิม จึงติดตั้งทับ 1080/1082 ได้)

## 5. NOT TESTED (ต้องทดสอบบนเครื่องจริง)

ทุกรายการต่อไปนี้ **ยังไม่ได้ทดสอบ** ห้ามถือว่าผ่าน

| หมวด | รายการ |
|---|---|
| สิทธิ์ | แชร์หน้าจอ อนุญาต / ปฏิเสธ / หยุดจากระบบ, แสดงทับ อนุญาต / ปฏิเสธ, การแจ้งเตือน |
| เซสชัน | เริ่ม/หยุด 20 รอบ, หยุดจากแจ้งเตือน, พัก/ต่อ, ล็อกจอแล้วปลดล็อก, สลับแอป, split-screen, หมุนจอ 10 รอบ, คีย์บอร์ด, หน่วยความจำต่ำ, process ถูกฆ่า |
| แปลบนจอ | ทั้งหน้าจอบนเว็บจีน, เลื่อนอ่านในแชต/ฟีด (ไม่มีคำแปลค้างผิดที่), เฉพาะพื้นที่, การแตะผ่านคำแปล, แถบลอยลากและจำตำแหน่ง, มุมมองสองภาษาและต้นฉบับ, เส้นขอบเมื่อปิดภาพเคลื่อนไหว |
| เนื้อหา | ซับ YouTube ที่เปิดไว้, วิดีโอจีนซับฝัง, การ์ตูน, ภาพหน้าจอ, ข้อความไทยยาว (การตัดบรรทัด), แอปที่ห้ามจับภาพ |
| ออฟไลน์ | โหมดเครื่องบินหลังโหลดชุดภาษา |
| ธีมและ UI | สว่าง/มืด, ไอคอนบน launcher หลังติดตั้งและอัปเดต, ไอคอน themed |
| ประสิทธิภาพ | p50/p95 ตามข้อ 13 ของ spec, PSS/CPU/ความร้อน/แบต 30 นาที, memory leak |
| คุณภาพ | ชุดวัดในแอป (chrF, CER), การประเมินโดยคน |

## 6. คู่มือทดสอบบน OPPO Reno 15 / ColorOS

เตรียม: ติดตั้ง APK ทับรุ่นเดิม, ตั้งแบตเตอรี่ HanSub เป็นไม่จำกัด (ตั้งค่า → แบตเตอรี่ → HanSub), โหลดชุดภาษาจีนและไทย

1. **ไอคอน**: หน้าจอหลักและลิ้นชักแอปแสดงไอคอนสองกรอบข้อความ ไม่เป็นไอคอน Android เริ่มต้น เปิดไอคอนธีม (ถ้า ColorOS รองรับ) แล้วดูว่ายังเห็นสองกรอบ
2. **ติดตั้งทับ**: ตั้งค่า → เกี่ยวกับ แสดง 0.9.0-r1 และเลขรุ่น ชุดภาษา, โมเดลถอดเสียง, ชื่อตัวละครเดิมยังอยู่ (ไปหน้าคำศัพท์)
3. **เริ่มแปลหน้าจอ**: หน้าแรก → เลื่อนอ่าน → เริ่ม → ระบบถามแชร์หน้าจอ (ต้องเป็นแบบทั้งจอ) → อนุญาต → แอปพับไปเบื้องหลัง เปิดเว็บข่าวจีน
   - คาดหวัง: ภายใน 1–2 วินาทีหลังหยุดเลื่อน มีกล่องคำแปลไทยทับย่อหน้าภาษาจีน แตะลิงก์ใต้กล่องได้
4. **เลื่อน**: เลื่อนหน้าเร็วๆ คาดหวัง: กล่องเก่าหายทันที ไม่มีกล่องค้างผิดตำแหน่ง หยุดแล้วขึ้นใหม่
5. **แถบลอย**: กดพัก (คำแปลหาย, เส้นขอบเป็นเส้นประ), กดแปลต่อ, กดรูปตา 3 ครั้ง (สองภาษา → ต้นฉบับ → คำแปล), แตะโลโก้ เปลี่ยนเป็นทั้งหน้าจอ, ลากแถบไปที่อื่น หมุนจอแล้วหมุนกลับ ดูว่าตำแหน่งถูกจำแยกกัน
6. **เฉพาะพื้นที่**: แตะโลโก้ → เฉพาะพื้นที่ → ลากกรอบ → บันทึก คาดหวัง: แปลเฉพาะในกรอบ
7. **YouTube**: เปิดวิดีโอที่มีซับจีน เปิดซับ ใช้โหมดซับวิดีโอ (หน้าแปลบนหน้าจอ → ซับวิดีโอ) หรือเฉพาะพื้นที่ครอบซับ
8. **ห้ามจับภาพ**: เปิดแอปธนาคารระหว่างแปล คาดหวัง: แถบลอยขึ้น "แอปนี้ห้ามจับภาพ" กลับมาแอปอื่นแล้วแปลต่อเอง
9. **ล็อกจอ**: ล็อกแล้วปลดล็อก คาดหวัง: แปลต่อ หรือถ้า ColorOS หยุดการแชร์ แจ้งเตือนหายและสถานะเป็น "สิทธิ์แชร์หน้าจอสิ้นสุดแล้ว" ไม่ crash
10. **หยุด**: กดหยุดจากแจ้งเตือน, จากปุ่ม X, จากหน้าแปลบนหน้าจอ ทุกครั้งไอคอนแชร์หน้าจอของระบบต้องหาย
11. **ออฟไลน์**: เปิดโหมดเครื่องบิน แล้วทำข้อ 3 และหน้าแปลข้อความ
12. **วัดผล**: ตั้งค่า → ทดสอบและสถิติความเร็ว → ชุดทดสอบจีนไทย 100 ประโยค คัดลอกผลส่งกลับมา พร้อม "แปลหน้าจอครั้งล่าสุด" หลังใช้ข้อ 3–4 ราว 5 นาที

ส่งผลกลับเป็นข้อความหรือภาพหน้าจอ ระบุข้อที่ไม่ตรงกับที่คาดหวัง

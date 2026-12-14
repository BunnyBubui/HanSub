# HanSub Benchmark (0.10.0)

## สรุปตรงๆ

- **ยังไม่มีตัวเลข OCR, คุณภาพคำแปล หรือความหน่วงจากมือถือจริง** ใน environment ที่พัฒนาไม่มีอุปกรณ์ Android หรือ emulator จึงรันโมเดล ML Kit ไม่ได้
- สิ่งที่ส่งมอบคือ **เครื่องมือวัดที่รันบนเครื่องได้** (ชุดข้อมูล 100 คู่ + ตัววัดในแอป) และ **ตัวเลข JVM ของชั้น core** ที่วัดได้จริง
- เป้าหมายใน spec (CER ≤ 10% บนภาพสะอาด, p95 cache ≤ 200 ms, p50 ≤ 800 ms / p95 ≤ 1.5 s ฯลฯ) เป็น engineering target ยังไม่ได้รับรอง

## 1. ชุดข้อมูล

| ชุด | ที่อยู่ | ขนาด | ที่มา |
|---|---|---|---|
| zh_th_v1 | `app/src/main/assets/bench/zh_th_v1.tsv` | 100 คู่: ซับ 30, สนทนา 20, สำนวน 10, UI 15, ชื่อเฉพาะ 10, ตัวเลข 15 | เขียนขึ้นใหม่สำหรับโปรเจกต์นี้ ไม่มีข้อความของบุคคลที่สาม |
| OCR synthetic | วาดบนเครื่องจากประโยคจีนของ zh_th_v1 | 300 ภาพ: clean (ดำบนขาว 34 px), subtitle (ขาวขอบดำบนพื้นสุ่ม seed 42, 30 px), small (เทาบนเทาอ่อน 20 px) | ภาพสังเคราะห์ ไม่ได้แทนภาพหน้าจอจริงทั้งหมด |

ชุดนี้ใช้เปรียบเทียบรุ่นต่อรุ่นบนเครื่องเดียวกัน ไม่ได้แบ่ง development/tuning/test เพราะยังไม่มีการปรับจูนด้วยข้อมูลชุดนี้ ถ้าจะปรับจูน ควรเพิ่มชุด tuning แยกก่อน
ภาพหน้าจอจริงที่มีสิทธิ์ใช้ (ซับวิดีโอ, การ์ตูน, เว็บ) ยังไม่มีใน repository

## 2. นิยามตัววัด

| ตัววัด | นิยาม | โค้ด |
|---|---|---|
| CER | edit distance ระดับตัวอักษร (code point, ไม่นับช่องว่าง) / ความยาวอ้างอิง | `Metrics.cer` |
| Character recall | LCS / ความยาวอ้างอิง | `Metrics.charRecall` |
| chrF | corpus chrF แบบ sacreBLEU: character n-gram 1–6, β = 2, ไม่นับช่องว่าง | `Metrics.chrF` |
| p50 / p95 | nearest-rank percentile | `Metrics.percentile` |
| เฟรมถึงคำแปล | เวลาจากเฟรมที่ OCR เจอข้อความใหม่ ถึงคำแปลถูกวาด (หลัง warm-up) | `SessionMetrics.endToEnd` |

chrF ใช้ได้กับภาษาไทยเพราะไม่ต้องตัดคำ แต่ไม่ใช่คะแนนความถูกต้องของความหมาย การประเมินโดยคน (ความถูกต้อง ความเป็นธรรมชาติ ความครบ ความสม่ำเสมอของคำศัพท์ 1–5) ยังไม่ได้ทำเพราะไม่มีผู้ประเมิน
COMET ไม่ได้ใช้: ต้องรันโมเดลขนาดใหญ่นอกเครื่อง และไม่มีผลยืนยันความน่าเชื่อถือสำหรับจีน→ไทยใน environment นี้

## 3. วิธีรันบนเครื่อง

1. ติดตั้ง APK, โหลดชุดภาษาจีน ไทย (และอังกฤษสำหรับแบบผ่านอังกฤษ) ในแท็บโมเดล
2. ตั้งค่า → ทดสอบและสถิติความเร็ว → "ชุดทดสอบจีนไทย 100 ประโยค" (หยุดการแปลอื่นก่อน)
3. รอ 2–4 นาที กดค้างที่ผลเพื่อคัดลอก รายงานมีรุ่นเครื่อง, Android, สถานะเครือข่าย และตัวเลขเท่านั้น
4. เปิดโหมดเครื่องบิน แล้วรันซ้ำ เพื่อยืนยันการทำงานออฟไลน์
5. สถิติการแปลหน้าจอจริง: ใช้งานโหมดแปลหน้าจอ แล้วดู "แปลหน้าจอครั้งล่าสุด" ในหน้าเดียวกัน (p50/p95 ของ OCR, การแปล, เฟรมถึงคำแปล, cache hit, ผลที่ทิ้งเพราะล้าสมัย)

baseline เทียบกับ candidate: แถว "ML Kit direct" คือ engine เดียวกับโหมดเร็วของรุ่น 0.8.0 (baseline) แถว "via English" คือโหมดผ่านอังกฤษ และ "Cached translation" คือเส้นทาง cache ของ router ใหม่

## 4. ผลบนมือถือ

| รายการ | Baseline 0.8.0 | Candidate 0.9.0 | อุปกรณ์ |
|---|---|---|---|
| OCR clean CER / recall | NOT TESTED | NOT TESTED | OPPO Reno 15 (รอผู้ใช้รัน) |
| OCR subtitle CER / recall | NOT TESTED | NOT TESTED | |
| OCR small CER / recall | NOT TESTED | NOT TESTED | |
| แปล direct chrF, p50/p95 | NOT TESTED | NOT TESTED | |
| แปลผ่านอังกฤษ chrF, p50/p95 | NOT TESTED | NOT TESTED | |
| cache p95 (เป้า ≤ 200 ms) | ไม่มี router | NOT TESTED | |
| เฟรมถึงคำแปล p50/p95 (เป้า ≤ 800 ms / ≤ 1.5 s) | ไม่มีโหมดนี้ | NOT TESTED | |
| PSS, CPU, ความร้อน, แบต 30 นาที | NOT TESTED | NOT TESTED | |

## 5. ผล JVM ของชั้น core (วัดจริง)

รันวันที่ 14 ธันวาคม 2026 บนเครื่องพัฒนา (Linux x86-64, 2 cores, OpenJDK 21.0.13) **ไม่ใช่ตัวเลขของมือถือ** ใช้ดูว่า logic ฝั่ง Java เบาพอเทียบกับงบเวลาของเฟรม

| งาน | p50 | p95 | n |
|---|---|---|---|
| FrameDiffer: grid + mask + compare เฟรม 864×1920 (มี row padding) | 34 µs | 115 µs | 2000 |
| RegionTracker: reconcile 30 บล็อกพร้อมการเลื่อน | 211 µs | 472 µs | 2000 |
| TranslationRouter: เส้นทาง cache (provider ปลอมที่ตอบทันที) | 1 µs | 5 µs | 20000 |

วิธีรันซ้ำ:

```sh
CP=junit-4.13.2.jar:hamcrest-core-1.3.jar
M=app/src/main/java/th/hansub/live
javac -d /tmp/b -cp $CP $M/session/*.java $M/tracking/*.java $M/translation/{TextNormalizer,LanguageRouter,Glossary,TtlLruCache,TranslationRouter}.java $M/diagnostics/{Metrics,SessionMetrics}.java tools/CoreMicroBench.java
java -cp /tmp/b CoreMicroBench
```

บนมือถือ ARM ช้ากว่านี้หลายเท่า แต่ยังห่างจากงบ 250 ms ต่อเฟรมของโหมดเลื่อนอ่านมาก งานหนักจริงคือ OCR (ML Kit) และการคัดลอกภาพเป็น Bitmap ซึ่งต้องวัดบนเครื่อง

## 5.1 Geometry และ motion (0.10.0, วัดจริงบน JVM)

รันวันที่ 14 ธันวาคม 2026 เครื่องเดียวกับข้อ 5 (Linux x86-64, 2 cores, OpenJDK 21.0.13) warm-up 200 รอบ แต่ละรอบวัด 1000 ครั้ง วัด 500 รอบ รัน 3 ครั้ง **ไม่ใช่ตัวเลขของมือถือ**

| งาน (ต่อ 1 ครั้ง) | p50 | p95 | หมายเหตุ |
|---|---|---|---|
| `OverlayLayoutResolver.callout` เลือกตำแหน่งกล่องเมื่อมี 20 กล่องอื่น | 0.44–0.77 µs | 0.77–1.21 µs | ทำครั้งเดียวต่อคำแปลที่เปลี่ยน ไม่ใช่ทุกเฟรม |
| `BubbleChoreography.at` ทั้ง 4 ฟอง (1 เฟรมของหน้าแนะนำ) | 0.29–0.37 µs | 0.40 µs | งบเฟรม 16.67 ms (60 Hz) / 8.33 ms (120 Hz) |
| `OverlayLayoutResolver.place` | วัดไม่ได้ (< 1 ns) | | JIT ยกการคำนวณที่ input คงที่ออกจากลูป ตัวเลขนี้ไม่น่าเชื่อถือ สรุปได้เพียงว่าเป็นเลขคณิตไม่กี่บรรทัด |

ตัวเลข frame timing, jank, CPU/PSS/ความร้อน ของ onboarding และการลากบนเครื่องจริง: **NOT TESTED** (ไม่มีอุปกรณ์) วิธีวัดบน Reno 15: เปิด Developer options → Profile HWUI rendering → On screen as bars แล้วปัดหน้าแนะนำไปกลับ 20 ครั้ง หรือ `adb shell dumpsys gfxinfo th.hansub.live` ก่อน/หลัง ดู Janky frames และ 50th/95th percentile

รันซ้ำ: คอมไพล์ `geometry/*.java`, `motion/*.java`, `tracking/Box.java` กับ `tools/GeoMicroBench.java` แล้ว `java GeoMicroBench`

ความหน่วงแปลไม่เปลี่ยนจาก 0.9.0 โดยการออกแบบ: งานนี้ไม่แตะ OCR, router หรือ cache เปลี่ยนเฉพาะการวางกล่องและการวาด

## 6. ค่าเริ่มต้นสำหรับปรับจูน (ไม่ใช่การรับรองประสิทธิภาพ)

| โหมด | สุ่มเฟรมตอนเปลี่ยน | ตอนนิ่ง | รอจอนิ่งก่อนอ่าน | เพดานรอ |
|---|---|---|---|---|
| ทั้งหน้าจอ | 650 ms (~1.5 fps) | 1300 ms | 900 ms | 1500 ms |
| เลื่อนอ่าน | 250 ms (4 fps) | 700 ms | 380 ms | 1500 ms |
| เฉพาะพื้นที่ | 300 ms | 700 ms | 450 ms | 1500 ms |

เครื่องร้อนระดับ MODERATE คูณ 2, SEVERE คูณ 3, โหมดประหยัดแบตคูณ 1.5 ภาพจับที่ด้านยาวไม่เกิน 2000 px โหมดเฉพาะพื้นที่ขยายกรอบเล็กได้ถึง 2 เท่าก่อน OCR

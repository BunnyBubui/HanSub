# HanSub Release Notes

## 0.13.0-r1: live alert, longer captions, box that fits its text

- Notification and live alert: new wording (title, one line of numbers, detail when expanded), time running, and a short chip text for the status bar on Android 16 phones that promote ongoing notifications (needs the normal permission POST_PROMOTED_NOTIFICATIONS, no prompt). Shows queue, late lines, skipped lines and progress while finishing. Never contains subtitle text. Tapping it opens the history page. Design: canvas "HanSub UI redesign", board "การแจ้งเตือนและ live alert".
- A caption that grows while it is being translated is no longer thrown away: the running translation finishes and appears as the faded line above, and the longer text is translated next as its own line. The shorter version disappears from history once the longer one is translated.
- Long lines are translated sentence by sentence, so a caption that keeps growing only sends its new sentence to the translator.
- The black box hugs its text: as wide as the longest line needs, never wider than the saved width. Editing the box still uses the saved width. Boxes with a fixed height keep their size.
- Not tested on a device. Whether the live alert chip shows on ColorOS 16 is unknown.

## 0.12.1-r1: fixes from device screenshots

- Screen subtitles: the floating clock button is gone unless the history panel mode is chosen; the previous translated line now shows by default above the current one, in a faded colour and medium size (Studio, History tab, can switch it back to latest only).
- Box placement over a video: the full-screen layer no longer blocks touches, so you can open the video app (or any app) while the box and its hint bar are up. Only the box and the hint bar take touches.
- Models tab: language packs use an icon button (download arrow or bin) with the "พร้อมใช้" state under it.
- App icon recoloured to the jade palette: ink green ground, light jade outline bubble, jade filled bubble.
- Not tested on a device.

## 0.12.0-r1: Ink and Jade skin

- New default look: warm paper and ink grounds with a softer jade accent (light and dark).
- The classic 0.11 colours stay available: Settings, Appearance, "รูปแบบหน้าตา" (ใหม่ หยก / เดิม).
- Backup of the classic UI: branch `backup/ui-classic` (commit 3086506) and local tag `backup/ui-classic-0.11.0`.
- Layout, features and animation timing are unchanged; this release changes colour tokens only. Design canvas: "HanSub UI redesign".
- Not tested on a device.

## 0.11.0-r1 (รุ่นทดสอบ, branch `fix/screen-subtitle-history-light-ui`)

applicationId `th.hansub.live` และ preview key เดิม ติดตั้งทับ 0.10.0-r1 ได้ ค่าตั้งและตำแหน่งซับเดิมอยู่ครบ (เพิ่มเฉพาะค่าตั้งใหม่)
**ยังไม่ผ่านการทดสอบบนเครื่องจริง**

### แก้ไข

- **ซับจากจอแปลไม่ทันแล้วหาย**: เดิมคำแปลที่เสร็จหลังมีซับใหม่ถูกทิ้ง ตอนนี้ทุกบรรทัดที่ OCR ยืนยันถูกเก็บและแปลตามคิว คำแปลที่มาช้าขึ้นในประวัติ ไม่ทับซับปัจจุบัน และเข้าไฟล์ส่งออกด้วย
- ระหว่างโหลดโมเดล บรรทัดที่อ่านได้รอในคิวทุกบรรทัด (เดิมเก็บได้บรรทัดเดียว)
- ซับบนจอไม่แสดงคำแปลของบรรทัดเก่าเหมือนเป็นคำแปลของบรรทัดใหม่อีกต่อไป
- **โหมดสว่าง: ตัวเลือกที่เลือกอยู่เป็นช่องขาวไม่มีตัวหนังสือ** (ภาษาต้นทาง, แนวตั้ง/แนวนอน และทุกที่ที่ใช้ตัวเลือกแบบเดียวกัน) แก้ที่ component กลาง
- ตัวเลือกที่ยาวเกินจอเลื่อนด้านข้างได้แทนการบีบ, แท็บของหน้าปรับแต่งเลื่อนได้และมีขอบจางบอกว่ามีต่อ, เพิ่มระยะเหนือปุ่มล่าง
- คู่ข้อความตัวอย่างจีน–ไทยในหน้าปรับแต่งตรงกันแล้ว
- ข้อความรองสีอ่อนในโหมดสว่างเข้มขึ้น (contrast 5.0:1)

### ใหม่

- **ประวัติซับ**: ปุ่มนาฬิกาข้างซับลอย, แผงประวัติบนจอ, หน้าประวัติในแอป, สถานะจริงของแต่ละบรรทัด, คัดลอก, แปลใหม่, ล้างพร้อมยืนยัน
- รูปแบบแสดง: เฉพาะซับล่าสุด (เหมือนเดิม) / ล่าสุด + ซับก่อนหน้า 1–5 บรรทัด / แผงประวัติแบบสด
- หยุดแล้วบรรทัดที่รอแปลต่อจนเสร็จ (มีปุ่มหยุดทั้งหมดในแจ้งเตือน)

## 0.10.0-r1 (รุ่นทดสอบ, branch `feat/overlay-studio-signature-motion`)

applicationId `th.hansub.live` และ preview key เดิม ติดตั้งทับ 0.9.0-r1 ได้ ข้อมูลและโมเดลยังอยู่ ค่าตั้งซับและคำแปลเดิมถูกย้ายเข้าโปรไฟล์ใหม่อัตโนมัติ
**ยังไม่ผ่านการทดสอบบนเครื่องจริง**

### แก้ไข

- **กรอบ OCR ล้นจอในแนวนอน**: กรอบพื้นที่ตรวจจับ ที่จับมุม และแถบคำแนะนำ อยู่ในพื้นที่ปลอดภัยแล้ว ไม่เข้าไปใต้แถบนำทางหรือรอยบาก ซับลอยและคำแปลบนจอใช้พื้นที่ปลอดภัยจริงของหน้าต่าง คำนวณใหม่เมื่อหมุนจอหรือแถบระบบเปลี่ยน

### ใหม่

- **ปรับแต่งการแสดงผล (Overlay Studio)**: แยกตั้งค่าคำแปลบนจอ ซับจากจอ ซับจากเสียง แถบลอย และเส้นขอบจอ ตำแหน่งแยกแนวตั้ง/แนวนอน จุดยึด 9 จุด ตำแหน่งและขนาดแบบเปอร์เซ็นต์ ตัวอักษร สี พื้นผิว เส้นขอบ มุมโค้ง ระยะใน วางคำแปลแบบทับต้นฉบับ/กล่องข้างต้นฉบับ/แผงรวม พรีเซ็ต Cinema, Clean, Glass Lite, Manga/OCR, High Contrast และพรีเซ็ตของคุณเอง
- **แก้ซับบนจอจริง**: กดค้างที่ซับ หรือปุ่ม "ปรับซับ" ในแจ้งเตือน ลาก ย่อขยายจากมุม/ขอบ หยิกสองนิ้ว ย้อน ยกเลิก เสร็จ ล็อกตำแหน่ง แตะทะลุ ย่อเหลือปุ่มเล็ก ซ่อนเมื่อว่าง ค้างซับ
- **การเคลื่อนไหว** 3 ระดับ (ปิด/เบา/เต็ม) ทั้งแอป แถบลอยขยายและดูดติดขอบแบบสปริง ซับใหม่เปลี่ยนแบบนุ่ม
- **หน้าแนะนำใหม่** 4 หน้า ฟองข้อความจีน–ไทยเคลื่อนไหวต่อเนื่องเมื่อปัด หน้าสุดท้ายแสดงสถานะสิทธิ์และชุดภาษาจริง ดูอีกครั้งได้ในตั้งค่า

### เปลี่ยน

- ตัวเลือกขนาด/ความทึบ/บรรทัดของซับและคำแปลในหน้าตั้งค่าย้ายไปอยู่ในหน้าปรับแต่งการแสดงผล ปุ่ม A−/A+ บนซับเสียงย้ายไปอยู่ในแถบแก้ไข (กดค้างที่ซับ)

## 0.9.0-r1 (รุ่นทดสอบ, branch `feat/hansub-live-screen-translation`)

applicationId `th.hansub.live` เดิม เซ็นด้วย preview key เดิม (SHA-256 `a38e19c9…`) จึงติดตั้งทับรุ่น 0.8.0-r1 (1080, 1082) ได้ ข้อมูลและโมเดลที่โหลดไว้ยังอยู่
versionCode = 1000 + เลขรัน CI (มากกว่า 1082) ดาวน์โหลดจาก GitHub pre-release `preview-feat-<versionCode>`
**ยังไม่ผ่านการทดสอบบนเครื่องจริง**

### ใหม่

- **แปลบนหน้าจอ 3 โหมด**: ทั้งหน้าจอ, เลื่อนอ่าน, เฉพาะพื้นที่ วางคำแปลทับตำแหน่งข้อความในแอปอื่น แตะผ่านคำแปลได้
  - เมื่อเลื่อนหรือเปลี่ยนหน้า คำแปลเก่าในบริเวณนั้นหายทันที แล้วขึ้นใหม่เมื่ออ่านตำแหน่งใหม่เสร็จ ข้อความเดิมที่เคยแปลใช้ cache จึงขึ้นเร็ว
  - แถบลอย: พัก/แปลต่อ, สลับคำแปล/สองภาษา/ต้นฉบับ, หยุด, แตะโลโก้เพื่อเปลี่ยนโหมด ภาษา สลับภาษา อ่านใหม่ หรือย่อเหลือปุ่มเดียว ลากย้ายได้และจำตำแหน่งแยกแนวตั้งแนวนอน
  - เส้นขอบจอบอกสถานะ (ปิดได้) แจ้งเตือนมีปุ่มพักและหยุด
  - แอปที่ห้ามจับภาพจะขึ้นสถานะ "แอปนี้ห้ามจับภาพ" ไม่พยายามข้าม
  - ปิดจอแล้วพักเอง ปลดล็อกแล้วแปลต่อ เครื่องร้อนหรือประหยัดแบตจะอ่านถี่น้อยลง
- **ภาษา**: ต้นทางอัตโนมัติ (จีน/อังกฤษ), จีน, อังกฤษ, ญี่ปุ่น, เกาหลี ปลายทางไทย อังกฤษ จีน (OCR ญี่ปุ่นและเกาหลีโหลดผ่าน Google Play services ครั้งแรก)
- **แปลข้อความ**: พิมพ์ วาง แชร์จากแอปอื่น หรือเลือกข้อความแล้วกด "HanSub แปล" สลับภาษา คัดลอก แชร์
- **คำศัพท์และชื่อเฉพาะ**: ใช้กับทุกโหมด ค้นหา เพิ่ม แก้ ลบ นำเข้า/ส่งออกผ่านคลิปบอร์ด (รวมรายชื่อตัวละครเดิมให้อัตโนมัติ)
- **ประวัติการแปล**: ปิดเป็นค่าเริ่มต้น เปิดแล้วเก็บในเครื่อง ค้นหา ลบ ล้าง เลือกอายุ 7 วัน 30 วัน หรือจนกว่าจะลบ
- **คู่มือเริ่มใช้งาน** ทีละขั้นสำหรับผู้ติดตั้งใหม่ ข้ามได้ทุกขั้น
- **แปลภาพ**: ดูภาพแบบวางคำแปลทับ และแชร์คำแปล
- **ซับลอย**: ตั้งขนาด ความทึบ จำนวนบรรทัด ซับยาวจะย่อตัวอักษรหรือเพิ่มบรรทัดแทนการตัดทิ้ง ซับที่ค่อยๆ ขึ้นทีละคำรวมเป็นบรรทัดเดียวในไฟล์ส่งออก
- **โมเดล**: ชุดภาษาญี่ปุ่นและเกาหลี, พื้นที่ว่าง, ตรวจพื้นที่ก่อนโหลด, โหลดผ่าน Wi-Fi เท่านั้น, ไม่ให้ลบโมเดลระหว่างแปล, ที่มาและสัญญาอนุญาต
- **วัดคุณภาพในเครื่อง**: ชุดประโยคจีน–ไทย 100 คู่ วัด chrF, CER ของ OCR และเวลา
- หน้าตา: สี accent เป็น teal ทั้งแอป ไอคอนใหม่เป็นสองกรอบข้อความ มีไอคอนแบบ themed (Android 13+)

### แก้ไข

- lint error 5 รายการเดิม: `windowLightNavigationBar` บน API 26, การจับ SecurityException ของไมค์, custom view ที่ไม่ได้ใช้ AppCompat
- ShareLink: ข้อความที่ไม่ใช่ลิงก์ YouTube ไปหน้าแปลข้อความแทนการแจ้งว่าใช้ไม่ได้

### ข้อจำกัดที่รู้

- ไม่ได้ทดสอบบนเครื่องจริง โดยเฉพาะ OPPO Reno 15 / ColorOS
- ML Kit อ่านตัวอักษรไทยบนภาพไม่ได้ จึงแปลจากไทยบนหน้าจอไม่ได้
- ข้อความที่เปลี่ยนเฉพาะใต้กล่องคำแปลโดยไม่มีอะไรรอบข้างเปลี่ยน จะไม่ถูกตรวจพบจนกว่าจะกดอ่านใหม่
- การวางคำแปลแบบสองภาษาอาจบังข้อความรอบข้างมากขึ้น
- ซับจากจอ (โหมดซับวิดีโอ) ยังแสดงไทยอย่างเดียว เพื่อกันการอ่านซับของตัวเองซ้ำ
- การตรวจภาพถูกป้องกันใช้การดูว่าเฟรมดำเกือบทั้งหมด 3 ครั้งติด ฉากมืดสนิทนานๆ อาจถูกนับเป็นภาพถูกป้องกันชั่วคราว

### อัปเกรดและย้อนกลับ

- อัปเกรด: ติดตั้ง APK ทับได้เลย
- ย้อนกลับ: Android ไม่ให้ติดตั้ง versionCode ที่ต่ำกว่าทับ ต้องถอนการติดตั้งก่อน (ข้อมูลในแอปและโมเดลที่โหลดไว้จะหาย) แล้วติดตั้ง `preview-r1-1082`
- key ใหม่ที่เพิ่ม: `glossary_v1`, `history_enabled`, `history_days`, `live_*`, `overlay_*`, `sub_*`, `edge_glow`, `wifi_only`, `onboarded`, `text_source`, `text_target` รุ่นเก่าไม่อ่าน key เหล่านี้ จึงไม่มีผลเสียเมื่อย้อนกลับ

## 0.8.0-r1 (1080, 1082)

หน้าตาแบบ iOS, แก้ปัดเลื่อนไม่ได้, ตรวจอัปเดตผ่านฟีดเมื่อ API ปฏิเสธ (รายละเอียดใน PR #7)

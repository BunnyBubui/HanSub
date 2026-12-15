# Design Reference Audit (0.10.0-r1)

อ่าน source ของแอปอ้างอิงแบบอ่านอย่างเดียว ไม่แก้ ไม่ push ไม่คัดลอกไฟล์หรือ asset มาใช้ นำมาเฉพาะ "หลักการ" และตัวเลขจังหวะ (ค่า easing, damping) ที่เป็นสูตรทั่วไป แล้วเขียนใหม่ในโค้ดของ HanSub

| Reference | Repository | Commit ที่อ่าน |
|---|---|---|
| Lumora | `BunnyBubui/lumacamera` (URL ในสเปกเขียน `luma-camera` แต่ repo จริงชื่อ `lumacamera`) | `06626aeb91a0e84b5197eb6b404f7488c0ba3c51` |
| Sonapt | `BunnyBubui/sonapt` | `8baf65346eaee35850016d6a44c6be80bfb200b8` |
| Tasora | `BunnyBubui/tasora` (ค้นจากรายการ repo ของบัญชี) | `f81432dc405e3181fa832e9a1b84458e13e1522d` |
| HanSub ก่อนงานนี้ | `BunnyBubui/HanSub` branch `feat/hansub-live-screen-translation` | `40e8cbf` |

## สิ่งที่พบและสิ่งที่นำมาใช้

| หลักฐาน (repo@SHA:path) | สิ่งที่พบ | นำมาใช้ใน HanSub | ไม่ใช้ / เหตุผล |
|---|---|---|---|
| lumacamera@06626ae:`app/src/main/java/th/ogay/luma/GlassKit.kt:57-59` | เส้นโค้ง EASE (0.32,0.72,0,1), SPRING (0.34,1.56,0.64,1), POP | HanSub มีค่าเดียวกันอยู่แล้วใน `Motion.java` คงไว้เป็นชุดเดียวทั้งแอป | — |
| lumacamera@06626ae:`GlassKit.kt:415-460` | การเปิด/ปิดแผงด้วย damped spring (zeta ≈ 0.6–0.68, ω 13.5–17) มุมโค้ง morph ตาม และลูกแผงลอยขึ้นตามทีละชิ้น | `MotionSpec.spring(t, zeta, w)` + token `SOFT_ZETA 0.78 / SOFT_W 15`, `SNAP_ZETA 0.72 / SNAP_W 19` ใช้กับซับลอยและแถบลอยตอนดูดติดขอบ, แถวปุ่มแถบลอยขยายจากปุ่มต้นทาง | ใช้ damping สูงกว่า (0.72–0.78) เพราะเป็น overlay ที่ต้องอ่านข้อความ แกว่งน้อยกว่ากล้อง |
| lumacamera@06626ae:`GlassWidgets.kt:1200-1230` | segmented knob เลื่อนด้วย spring ~440 ms สีค่อยๆ เปลี่ยนตามตำแหน่ง | `Ui.Segmented` ของ HanSub ทำแบบนี้อยู่แล้ว ใช้ต่อใน Studio (แท็บ ระดับการเคลื่อนไหว ตัวเลือกทั้งหมด) | — |
| lumacamera@06626ae:`LumoraLogo.kt` | intro วาดโลโก้ | — | onboarding ของ HanSub ใช้ฟองข้อความเล่าเรื่องแทน ตามสเปก |
| sonapt@8baf653:`app/src/main/java/th/ogay/sonapt/Motion.java` | reduced = ค่าตั้ง reduce_motion หรือ animator ของระบบปิด, กดย่อ 0.97 + SPRING, ปิด haptic ขณะจับเสียง, rise/pop | `Motion.spec(Context)` รวมค่าระดับ Off/Subtle/Signature กับ animator ของระบบ (ระบบปิด = Off เสมอ), กดย่อตามระดับ 0.97 / 0.985 / 1 | haptic ระหว่างแปลไม่เพิ่ม เพราะ overlay ทำงานบนแอปอื่น |
| sonapt@8baf653:`PillSwitch.java` | knob สวิตช์เลื่อนแบบ spring ~300 ms | `Ui.Toggle` เดิมของ HanSub ใช้หลักเดียวกันอยู่แล้ว | — |
| sonapt@8baf653:`GlowFx.java` | envelope ความสว่างแบบ keyframe ตามสถานะทำงาน | เส้นขอบจอระหว่างแปล: เคลื่อนไหวเบาๆ เฉพาะระดับ Signature (`motion.ambient()`), ปิดได้แยก, หยุดเมื่อพัก | ไม่ใช้ blur/shader เพิ่ม |
| sonapt@8baf653:`Intro.java` | intro: เส้นโลโก้ + ตัวอักษรค่อยๆ ชิด | — | ใช้ bubble storyboard แทน |
| tasora@f81432d:`app/src/main/java/th/ogay/tasora/TasoraUi.kt:35-46` | `Motion.SPRING` + ฟังก์ชัน spring(t, zeta, w) | สูตรเดียวกันใน `MotionSpec.spring` (มี unit test) | — |
| tasora@f81432d:`Ui.kt:42-50` | Curves EASE/RISE/OUT, MENU spring(0.78,16,500), SHEET spring(0.86,13,550) | เลือก zeta 0.78 เป็นค่า SOFT; sheet ของ HanSub ใช้ `Ui.Sheet` เดิม | ไม่เพิ่มเส้นโค้งชุดที่สาม เพื่อให้ทั้งแอปมีภาษาเดียว |
| tasora@f81432d:`MainActivity.kt:100-117` | ลากการ์ด: ยกขึ้น scale 1.02 แล้วปล่อยด้วย SPRING | ซับลอยยก 1.02 / แถบลอยยก 1.03 ขณะลาก แล้ว spring กลับ | — |
| tasora@f81432d:`Glass.kt` | sheet ด้วยเส้นโค้ง SHEET, การ์ดเรียบ ลำดับชั้นชัด | Studio จัดเป็นกลุ่มการ์ด (Ui.Group) ตามลำดับ: ตัวอย่าง → พรีเซ็ต → แท็บ → ตัวเลือก | — |

## ข้อสรุปการออกแบบ

- ทิศทาง: **Soft Spring + Magnetic Bubble + Continuous Morph** — spring เฉพาะสิ่งที่ผู้ใช้ลากหรือกด, การเปลี่ยนหน้าใช้ duration คงที่ (NAV 280 ms) คาดเดาได้
- สีและพื้นผิวคงของ HanSub (teal accent, กระจกเบาแบบโปร่งแสง ไม่ blur) ไม่เปลี่ยนเป็น palette ฟ้าในสเปก เพราะผู้ใช้เคยขอให้ลดสีแสบตาและยอมรับธีม teal แล้ว
- ไม่เพิ่ม library animation; ทุกอย่างเป็น ViewPropertyAnimator / ValueAnimator / Choreographer ของ Android

## ข้อจำกัด

- อ่านจาก source เท่านั้น ไม่ได้ติดตั้งแอปอ้างอิงบนเครื่อง จึงเทียบ "ความรู้สึก" บนจอจริงไม่ได้

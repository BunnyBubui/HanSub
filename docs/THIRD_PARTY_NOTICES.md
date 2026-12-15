# Third-party notices

ข้อมูลสัญญาอนุญาตตรวจเมื่อ 14 ธันวาคม 2026 จากหน้าของผู้เผยแพร่แต่ละราย ควรตรวจซ้ำก่อนเผยแพร่บน Play Store
HanSub **ไม่แจกจ่ายไฟล์โมเดลขนาดใหญ่เอง**: โมเดลถอดเสียงและ Hy-MT2 ถูกโหลดจากผู้เผยแพร่โดยตรงบนเครื่องของผู้ใช้เมื่อผู้ใช้กดโหลด และตรวจ SHA-256 ที่ปักไว้ใน `ModelHash` ก่อนใช้

## ไลบรารีที่รวมอยู่ใน APK

| ส่วนประกอบ | รุ่น | สัญญาอนุญาต | หมายเหตุ |
|---|---|---|---|
| Google ML Kit Text Recognition v2 Chinese (bundled) | 16.0.1 | ML Kit Terms of Service / Google APIs Terms | โมเดลอยู่ใน APK |
| Google ML Kit Text Recognition v2 Japanese, Korean (Play services, unbundled) | 16.0.1 | ML Kit Terms of Service | โมเดลโหลดผ่าน Google Play services |
| Google ML Kit Translation | 17.0.3 | ML Kit Terms of Service; [Translation attribution](https://developers.google.com/ml-kit/language/translation/translation-terms) | แสดง "Powered by Google Translate" ในหน้าตั้งค่าและโมเดล |
| sherpa-onnx Android AAR | 2.0.2 | Apache License 2.0 | k2-fsa/sherpa-onnx |
| ONNX Runtime (อยู่ใน AAR ของ sherpa-onnx) | ตาม AAR | MIT | |
| Kotlin standard library | 1.9.24 | Apache License 2.0 | runtime ของ AAR |
| llama.cpp / ggml | commit ที่ปักใน `app/src/main/cpp/CMakeLists.txt` | MIT | ดึงจาก github.com/ggml-org/llama.cpp ตอน build แล้ว build ด้วย CMake (arm64-v8a) |
| JUnit 4 (test เท่านั้น) | 4.13.2 | Eclipse Public License 1.0 | ไม่อยู่ใน APK |

## โมเดลที่ผู้ใช้โหลดเอง

| โมเดล | แหล่ง | สัญญาอนุญาต | เงื่อนไขสำคัญ |
|---|---|---|---|
| SenseVoice-Small (int8, แปลงโดย sherpa-onnx) | huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09 | FunASR Model Open Source License v1.1 (Alibaba) | ไม่ใช่ OSI, ต้องให้เครดิตแหล่งและผู้สร้าง, คงชื่อโมเดล |
| Zipformer-CTC zh int8 | huggingface.co/csukuangfj/sherpa-onnx-zipformer-ctc-zh-int8-2025-07-03 | Apache License 2.0 (k2-fsa/icefall) | |
| Silero VAD | github.com/k2-fsa/sherpa-onnx releases (asr-models) | MIT (snakers4/silero-vad) | |
| CAM++ speaker embedding (3D-Speaker) | github.com/k2-fsa/sherpa-onnx releases (speaker-recongition-models) | Apache License 2.0 | |
| Hy-MT2-1.8B GGUF | huggingface.co/tencent/Hy-MT2-1.8B-GGUF | Tencent HY Community License Agreement | ใช้ไม่ได้ในสหภาพยุโรปตามตัวสัญญา (territory) มีข้อจำกัดการใช้งานตาม acceptable use policy ต้องให้ผู้ดูแลโปรเจกต์อ่านตัวเต็มก่อนเผยแพร่เชิงพาณิชย์ |
| ML Kit translation packs zh, th, en, ja, ko | Google (ผ่าน ML Kit) | ML Kit Terms | จัดการโดย ML Kit แอปตรวจ checksum ภายในไม่ได้ |

## ข้อมูลทดสอบ

`app/src/main/assets/bench/zh_th_v1.tsv` (100 คู่ประโยคจีน–ไทย) เขียนขึ้นใหม่สำหรับโปรเจกต์นี้ ไม่ได้คัดลอกจากซับ หนัง หรือเอกสารของผู้อื่น ใช้ภายใต้สัญญาอนุญาตของ repository
ภาพทดสอบ OCR ถูกวาดขึ้นบนเครื่องจากประโยคชุดเดียวกัน ไม่มีภาพของบุคคลที่สาม

## สิ่งที่ไม่ได้ใช้

ไม่ได้ใช้ endpoint ที่ไม่เปิดสาธารณะของ Google Translate, ไม่ได้ดึง caption track ของ YouTube, ไม่ได้ใช้โลโก้หรือโค้ดของ Google Circle to Search

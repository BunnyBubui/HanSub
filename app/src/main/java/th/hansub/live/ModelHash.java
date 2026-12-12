package th.hansub.live;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * SHA-256 and exact size of every model file the app downloads, pinned so a changed, broken or
 * swapped file is never used. The values were taken from the same addresses by the model-hashes
 * CI workflow. If an upstream file is ever replaced, its download fails here until the pin is updated.
 */
final class ModelHash {
    private ModelHash() {}

    static final class Pin {
        final String sha256;
        final long size;

        Pin(String sha256, long size) {
            this.sha256 = sha256;
            this.size = size;
        }
    }

    private static final String SV =
            "https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09/resolve/main/";
    private static final String ZP =
            "https://huggingface.co/csukuangfj/sherpa-onnx-zipformer-ctc-zh-int8-2025-07-03/resolve/main/";
    private static final String GH = "https://github.com/k2-fsa/sherpa-onnx/releases/download/";
    private static final Map<String, Pin> PINS = new HashMap<>();

    static {
        pin(SV + "tokens.txt", "f449eb28dc567533d7fa59be34e2abca8784f771850c78a47fb731a31429a1dc", 315_894L);
        pin(SV + "model.int8.onnx", "12ca1a2ae7ecf3e0019ef2822307ee0b5cadc9196569e379b4c4026f8205276d", 237_115_547L);
        pin(GH + "asr-models/silero_vad.onnx", "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6", 643_854L);
        pin(GH + "speaker-recongition-models/3dspeaker_speech_campplus_sv_zh-cn_16k-common.onnx",
                "e6af4d4c444f3dab01d991bb9b7d5af98eb979e329f6c8880a19d5553561ed25", 28_281_139L);
        pin(ZP + "tokens.txt", "6fed8c6c248516f38e7faa19404b57413e8ce259f1cbc1fa4aebc86eac32fdfd", 13_366L);
        pin(ZP + "model.int8.onnx", "e291b9c468b651e2697caa09bc684326c3addc6a019e78eb537cfd1a8248ca07", 367_074_356L);
        pin("https://huggingface.co/tencent/Hy-MT2-1.8B-GGUF/resolve/main/Hy-MT2-1.8B-Q4_K_M.gguf",
                "dc5f44fcf1fa496ee7ad725982c0c8c553a4de00259b53af84c4b89fb0c06699", 1_133_080_448L);
    }

    private static void pin(String url, String sha, long size) {
        PINS.put(url, new Pin(sha, size));
    }

    /** The pin for this address, or null when the address is not one the app knows. */
    static Pin of(String url) {
        return PINS.get(url);
    }

    /** Whether a finished file on disk has the pinned size. Cheap: used to spot stale files without hashing. */
    static boolean sizeMatches(String url, long size) {
        Pin p = of(url);
        return p != null && p.size == size;
    }

    static String sha256(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            return sha256(in);
        }
    }

    static String sha256(InputStream in) throws IOException {
        MessageDigest d;
        try {
            d = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 not available", e);
        }
        byte[] buf = new byte[256 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) d.update(buf, 0, n);
        StringBuilder sb = new StringBuilder(64);
        for (byte b : d.digest()) sb.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        return sb.toString();
    }

    /**
     * Checks a downloaded file against its pin. On any mismatch the file is deleted and an error with a
     * plain Thai message is thrown, so nothing unverified is ever renamed into place.
     */
    static void verify(String url, File file) throws IOException {
        Pin p = of(url);
        if (p == null) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
            throw new IOException("ไม่รู้จักไฟล์โมเดลนี้ จึงไม่ใช้");
        }
        if (file.length() != p.size) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
            throw new IOException("ขนาดไฟล์โมเดลไม่ตรง ลบแล้ว ลองดาวน์โหลดใหม่");
        }
        if (!p.sha256.equals(sha256(file))) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
            throw new IOException("ไฟล์โมเดลไม่ตรงกับที่ตรวจไว้ (SHA-256) ลบแล้ว ลองดาวน์โหลดใหม่");
        }
    }
}

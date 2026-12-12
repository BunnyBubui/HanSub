package th.hansub.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.Test;

public class ModelHashTest {
    private static final String VAD = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx";

    @Test public void sha256MatchesKnownVector() throws IOException {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                ModelHash.sha256(new ByteArrayInputStream("abc".getBytes(StandardCharsets.US_ASCII))));
    }

    @Test public void everyDownloadAddressIsPinned() {
        String sv = "https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09/resolve/main/";
        String zp = "https://huggingface.co/csukuangfj/sherpa-onnx-zipformer-ctc-zh-int8-2025-07-03/resolve/main/";
        for (String u : new String[]{sv + "tokens.txt", sv + "model.int8.onnx", VAD, zp + "tokens.txt", zp + "model.int8.onnx",
                "https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-recongition-models/3dspeaker_speech_campplus_sv_zh-cn_16k-common.onnx",
                "https://huggingface.co/tencent/Hy-MT2-1.8B-GGUF/resolve/main/Hy-MT2-1.8B-Q4_K_M.gguf"}) {
            ModelHash.Pin p = ModelHash.of(u);
            assertNotNull(u, p);
            assertEquals(64, p.sha256.length());
            assertTrue(p.size > 10_000);
        }
        assertTrue(ModelHash.sizeMatches(VAD, 643_854L));
        assertFalse(ModelHash.sizeMatches(VAD, 643_853L));
        assertFalse(ModelHash.sizeMatches("https://example.com/x", 1));
    }

    @Test public void wrongFileIsDeleted() throws IOException {
        File f = File.createTempFile("model", ".part");
        try (FileOutputStream out = new FileOutputStream(f)) { out.write(new byte[643_854]); }
        try {
            ModelHash.verify(VAD, f);
            fail("a file of zeros must not pass");
        } catch (IOException expected) {
            assertFalse(f.exists());
        }
        File g = File.createTempFile("model", ".part");
        try {
            ModelHash.verify("https://example.com/unknown", g);
            fail("unknown address must not pass");
        } catch (IOException expected) {
            assertFalse(g.exists());
        }
    }
}

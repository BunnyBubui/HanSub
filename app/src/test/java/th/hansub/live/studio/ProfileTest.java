package th.hansub.live.studio;

import static org.junit.Assert.*;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

import th.hansub.live.geometry.OverlayGeometry;

public class ProfileTest {
    @Test public void styleValidatesEveryRead() {
        OverlayStyle s = OverlayStyle.decode("textSp=500;bgOpacity=-4;line=NaN;textColor=#80FF0000;bgColor=red;unknown=1;radius=7.4", null);
        assertEquals(48f, s.num(StyleKeys.TEXT_SP), 0f);
        assertEquals(0f, s.num(StyleKeys.BG_OPACITY), 0f);
        assertEquals(StyleKeys.spec(StyleKeys.LINE).def, s.num(StyleKeys.LINE), 0f);
        assertEquals(0x80ff0000, s.color(StyleKeys.TEXT_COLOR));
        assertEquals(OverlayStyle.defaultColor(StyleKeys.BG_COLOR), s.color(StyleKeys.BG_COLOR));
        assertEquals(7f, s.num(StyleKeys.RADIUS), 0f);
        assertFalse(s.has("unknown"));
        assertEquals(1.25f, OverlayStyle.EMPTY.with(StyleKeys.LINE, 1.27f).num(StyleKeys.LINE), 1e-4);
        try {
            OverlayStyle.EMPTY.with(StyleKeys.TEXT_COLOR, 3f);
            fail();
        } catch (IllegalArgumentException expected) {
            // colours go through withColor
        }
    }

    @Test public void profileRoundTripsAndSurvivesDamage() {
        OverlayProfile p = OverlayProfile.defaults(OverlayTarget.SUBTITLE_OCR)
                .withStyle(Presets.defaults(OverlayTarget.SUBTITLE_OCR).merge(Presets.GLASS.style)).withGeometry(true, new OverlayGeometry(1, 0.3f, 0.1f, 0.5f, 0f, 12, false));
        OverlayProfile back = OverlayProfile.decode(OverlayTarget.SUBTITLE_OCR, p.encode());
        assertEquals(p.style, back.style);
        assertEquals(p.landscape, back.landscape);
        assertEquals(p.portrait, back.portrait);
        OverlayProfile d = OverlayProfile.defaults(OverlayTarget.AUDIO_SUBTITLE);
        assertEquals(d.style, OverlayProfile.decode(OverlayTarget.AUDIO_SUBTITLE, null).style);
        assertEquals(d.style, OverlayProfile.decode(OverlayTarget.AUDIO_SUBTITLE, "v=1|broken").style);
        OverlayProfile partly = OverlayProfile.decode(OverlayTarget.AUDIO_SUBTITLE, "v=1|textSp=30|junk|" + d.landscape.encode());
        assertEquals(30f, partly.style.num(StyleKeys.TEXT_SP), 0f);
        assertEquals(d.portrait, partly.portrait);
    }

    @Test public void presetsReallyDiffer() {
        Set<OverlayStyle> seen = new HashSet<>();
        for (Presets.Preset p : Presets.builtIn()) {
            assertTrue(p.name, seen.add(p.style));
            assertNotNull(Presets.find(p.id));
        }
        assertEquals(5, seen.size());
        assertEquals(StyleKeys.PLACE_CALLOUT, Presets.MANGA.style.choice(StyleKeys.PLACEMENT));
        assertEquals(0f, Presets.CLEAN.style.num(StyleKeys.BG_OPACITY), 0f);
        OverlayStyle base = Presets.defaults(OverlayTarget.SUBTITLE_OCR);
        OverlayStyle applied = base.merge(Presets.HIGH_CONTRAST.style);
        assertEquals(0xffffe14d, applied.color(StyleKeys.TEXT_COLOR));
        assertEquals(base.num(StyleKeys.MAX_LINES), applied.num(StyleKeys.MAX_LINES), 0f);
    }

    @Test public void legacySettingsCarryOver() {
        Map<String, Object> old = new HashMap<>();
        old.put("sub_text", 120);
        old.put("sub_opacity", 60);
        old.put("sub_lines", 4);
        old.put("sub_bilingual", false);
        old.put("overlay_scale", 1.25f);
        old.put("overlay_opacity", 70);
        old.put("overlay_text", 85);
        old.put("overlay_view", 1);
        old.put("edge_glow", false);
        Map<OverlayTarget, OverlayProfile> m = ProfileMigration.fromLegacy(old);
        assertEquals(24f, m.get(OverlayTarget.SUBTITLE_OCR).style.num(StyleKeys.TEXT_SP), 0.01f);
        assertEquals(60f, m.get(OverlayTarget.SUBTITLE_OCR).style.num(StyleKeys.BG_OPACITY), 0f);
        assertEquals(4f, m.get(OverlayTarget.SUBTITLE_OCR).style.num(StyleKeys.MAX_LINES), 0f);
        assertEquals(20f, m.get(OverlayTarget.AUDIO_SUBTITLE).style.num(StyleKeys.TEXT_SP), 0.01f);
        assertEquals(StyleKeys.DISPLAY_TRANSLATION, m.get(OverlayTarget.AUDIO_SUBTITLE).style.choice(StyleKeys.DISPLAY));
        assertEquals(70f, m.get(OverlayTarget.SCREEN_OCR).style.num(StyleKeys.BG_OPACITY), 0f);
        assertEquals(StyleKeys.DISPLAY_BOTH, m.get(OverlayTarget.SCREEN_OCR).style.choice(StyleKeys.DISPLAY));
        assertFalse(m.get(OverlayTarget.EDGE).style.flag(StyleKeys.GLOW_ON));
        // Nothing set before: every profile equals its default.
        Map<OverlayTarget, OverlayProfile> fresh = ProfileMigration.fromLegacy(new HashMap<>());
        assertEquals(Presets.defaults(OverlayTarget.CONTROLS), fresh.get(OverlayTarget.CONTROLS).style);
    }
}

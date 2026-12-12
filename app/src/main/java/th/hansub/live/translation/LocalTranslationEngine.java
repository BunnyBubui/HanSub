package th.hansub.live.translation;

import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;
import th.hansub.live.ModelCatalog;
import th.hansub.live.core.PipelineContracts;

/** Owns the original ML Kit clients and downloaded packs; no model is deleted. */
public final class LocalTranslationEngine implements PipelineContracts.TranslationEngine {
    private final boolean pivot;
    /** ML Kit source language: Chinese by default, English for English captions and picture text. */
    private final String source;
    private Translator direct, chineseEnglish, englishThai;
    private boolean closed;
    private final TranslationCache<String> cache=new TranslationCache<>(128);
    public LocalTranslationEngine(String mode) {this(mode,TranslateLanguage.CHINESE);}
    public LocalTranslationEngine(String mode,String sourceLanguage) {
        source=TranslateLanguage.ENGLISH.equals(sourceLanguage)?TranslateLanguage.ENGLISH:TranslateLanguage.CHINESE;
        // Pivot goes through English, so it only means something for Chinese.
        pivot=ModelCatalog.PIVOT.equals(mode) && TranslateLanguage.CHINESE.equals(source);
    }
    public static LocalTranslationEngine english() {return new LocalTranslationEngine(ModelCatalog.FAST,TranslateLanguage.ENGLISH);}
    private Translator client(String source,String target) {
        return Translation.getClient(new TranslatorOptions.Builder().setSourceLanguage(source)
                .setTargetLanguage(target).build());
    }
    public void prepare(PipelineContracts.Result<Void> cb) {
        if(closed) return;
        DownloadConditions conditions=new DownloadConditions.Builder().build();
        if(pivot) {
            chineseEnglish=client(TranslateLanguage.CHINESE,TranslateLanguage.ENGLISH);
            englishThai=client(TranslateLanguage.ENGLISH,TranslateLanguage.THAI);
            chineseEnglish.downloadModelIfNeeded(conditions).addOnSuccessListener(v->{
                if(!closed) englishThai.downloadModelIfNeeded(conditions)
                    .addOnSuccessListener(v2->{if(!closed) cb.complete(null,null);})
                    .addOnFailureListener(e->{if(!closed) cb.complete(null,e);});
            }).addOnFailureListener(e->{if(!closed) cb.complete(null,e);});
        } else {
            direct=client(source,TranslateLanguage.THAI);
            direct.downloadModelIfNeeded(conditions)
                .addOnSuccessListener(v->{if(!closed) cb.complete(null,null);})
                .addOnFailureListener(e->{if(!closed) cb.complete(null,e);});
        }
    }
    @Override public void translate(String text,PipelineContracts.Result<String> cb) {
        if(closed) return;
        String cached=cache.get(text);
        if(cached!=null){cb.complete(cached,null);return;}
        PipelineContracts.Result<String> result=(thai,error)->{
            if(closed) return;
            if(error==null) cache.put(text,thai);
            cb.complete(thai,error);
        };
        if(pivot && chineseEnglish!=null && englishThai!=null) {
            chineseEnglish.translate(text).addOnSuccessListener(english->{
                if(!closed) englishThai.translate(english)
                    .addOnSuccessListener(thai->{if(!closed) result.complete(thai,null);})
                    .addOnFailureListener(e->{if(!closed) cb.complete(null,e);});
            }).addOnFailureListener(e->{if(!closed) cb.complete(null,e);});
        } else if(direct!=null) {
            direct.translate(text).addOnSuccessListener(thai->{if(!closed) result.complete(thai,null);})
                .addOnFailureListener(e->{if(!closed) cb.complete(null,e);});
        } else cb.complete(null,new IllegalStateException("Translation engine not ready"));
    }
    @Override public void close() {
        closed=true;cache.clear();
        if(direct!=null){direct.close();direct=null;}
        if(chineseEnglish!=null){chineseEnglish.close();chineseEnglish=null;}
        if(englishThai!=null){englishThai.close();englishThai=null;}
    }
}

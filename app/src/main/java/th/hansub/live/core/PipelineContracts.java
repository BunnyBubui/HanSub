package th.hansub.live.core;

/** Platform-neutral boundaries for later input/output adapters.
 * Text payloads are ephemeral; adapters must stop producing results after close.
 */
public final class PipelineContracts {
    private PipelineContracts() {}
    public interface Result<T> {void complete(T value, Throwable error);}
    public interface TextSource extends AutoCloseable {
        void start(Result<String> listener);
        @Override void close();
    }
    public interface OcrEngine extends AutoCloseable {
        void recognize(byte[] pixels,int width,int height,Result<String> callback);
        @Override void close();
    }
    public interface TranslationEngine extends AutoCloseable {
        void translate(String text,Result<String> callback);
        @Override void close();
    }
    public interface SpeechOutput extends AutoCloseable {
        void speak(long segmentId,String text);
        void stop();
        @Override void close();
    }
    public interface SubtitleOutput extends AutoCloseable {
        void show(String source,String translated);
        @Override void close();
    }
}

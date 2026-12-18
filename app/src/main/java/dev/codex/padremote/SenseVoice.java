package dev.codex.padremote;

import android.content.res.AssetManager;
import com.k2fsa.sherpa.onnx.OfflineModelConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig;
import com.k2fsa.sherpa.onnx.OfflineStream;

final class SenseVoice implements AutoCloseable {
    private final OfflineRecognizer recognizer;

    SenseVoice(AssetManager assets) {
        OfflineSenseVoiceModelConfig senseVoice = new OfflineSenseVoiceModelConfig();
        senseVoice.setModel("sensevoice/model.onnx");
        senseVoice.setLanguage("auto");
        senseVoice.setUseInverseTextNormalization(true);
        OfflineModelConfig model = new OfflineModelConfig();
        model.setSenseVoice(senseVoice);
        model.setTokens("sensevoice/tokens.txt");
        model.setNumThreads(2);
        OfflineRecognizerConfig config = new OfflineRecognizerConfig();
        config.setModelConfig(model);
        config.setDecodingMethod("greedy_search");
        recognizer = new OfflineRecognizer(assets, config);
    }

    String transcribe(float[] samples, int sampleRate) {
        OfflineStream stream = recognizer.createStream();
        try {
            stream.acceptWaveform(samples, sampleRate);
            recognizer.decode(stream);
            return TranscriptFormatter.format(recognizer.getResult(stream).getText());
        } finally {
            stream.release();
        }
    }

    @Override public void close() {
        recognizer.release();
    }
}

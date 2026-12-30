
package com.kisotis.bookbottest.recognition;

import com.k2fsa.sherpa.onnx.OnlineModelConfig;
import com.k2fsa.sherpa.onnx.OnlineRecognizer;
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OnlineStream;
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig;

import java.io.File;

/**
 * Bookbot Swahili streaming phoneme recognizer.
 *
 * The three model files and tokens.txt must already exist in modelDirectory:
 *   encoder-epoch-40-avg-7-chunk-16-left-128.int8.ort
 *   decoder-epoch-40-avg-7-chunk-16-left-128.int8.ort
 *   joiner-epoch-40-avg-7-chunk-16-left-128.int8.ort
 *   tokens.txt
 *
 * Audio input: mono float PCM, 16 kHz, normalized to [-1.0, 1.0].
 *
 * NOTE: This class returns phoneme tokens/text from Bookbot. It does not yet
 * convert IPA phonemes into Swahili words.
 */
public final class BookbotStreamingRecognizer {

    public static final int SAMPLE_RATE = 16000;

    private static final String ENCODER =
            "encoder-epoch-40-avg-7-chunk-16-left-128.int8.ort";
    private static final String DECODER =
            "decoder-epoch-40-avg-7-chunk-16-left-128.int8.ort";
    private static final String JOINER =
            "joiner-epoch-40-avg-7-chunk-16-left-128.int8.ort";
    private static final String TOKENS = "tokens.txt";

    private OnlineRecognizer recognizer;
    private OnlineStream stream;

    public BookbotStreamingRecognizer(File modelDirectory) throws Exception {
        if (modelDirectory == null || !modelDirectory.isDirectory()) {
            throw new IllegalArgumentException("Model directory does not exist");
        }

        String encoderPath = new File(modelDirectory, ENCODER).getAbsolutePath();
        String decoderPath = new File(modelDirectory, DECODER).getAbsolutePath();
        String joinerPath = new File(modelDirectory, JOINER).getAbsolutePath();
        String tokensPath = new File(modelDirectory, TOKENS).getAbsolutePath();

        requireFile(encoderPath);
        requireFile(decoderPath);
        requireFile(joinerPath);
        requireFile(tokensPath);

        OnlineTransducerModelConfig transducer =
                OnlineTransducerModelConfig.builder()
                        .setEncoder(encoderPath)
                        .setDecoder(decoderPath)
                        .setJoiner(joinerPath)
                        .build();

        OnlineModelConfig modelConfig =
                OnlineModelConfig.builder()
                        .setTransducer(transducer)
                        .setTokens(tokensPath)
                        .setNumThreads(1)
                        .setDebug(false)
                        .build();

        OnlineRecognizerConfig config =
                OnlineRecognizerConfig.builder()
                        .setOnlineModelConfig(modelConfig)
                        .setDecodingMethod("greedy_search")
                        .build();

        recognizer = new OnlineRecognizer(config);
        stream = recognizer.createStream();
    }

    private static void requireFile(String path) {
        File file = new File(path);
        if (!file.isFile() || file.length() == 0) {
            throw new IllegalArgumentException("Missing model file: " + path);
        }
    }

    /**
     * Feed the next microphone audio chunk and return the current partial result.
     */
    public synchronized String acceptAudio(float[] samples) {
        if (recognizer == null || stream == null) {
            throw new IllegalStateException("Recognizer is closed");
        }
        if (samples == null || samples.length == 0) {
            return "";
        }

        stream.acceptWaveform(samples, SAMPLE_RATE);

        while (recognizer.isReady(stream)) {
            recognizer.decode(stream);
        }

        return recognizer.getResult(stream).getText();
    }

    /**
     * Returns the current phoneme sequence without ending the stream.
     */
    public synchronized String getCurrentResult() {
        if (recognizer == null || stream == null) {
            return "";
        }
        return recognizer.getResult(stream).getText();
    }

    /**
     * Finish the current utterance and return its final phoneme sequence.
     */
    public synchronized String finishUtterance() {
        if (recognizer == null || stream == null) {
            return "";
        }

        float[] tail = new float[(int) (0.5f * SAMPLE_RATE)];
        stream.acceptWaveform(tail, SAMPLE_RATE);

        while (recognizer.isReady(stream)) {
            recognizer.decode(stream);
        }

        String result = recognizer.getResult(stream).getText();
        recognizer.reset(stream);
        return result;
    }

    public synchronized void close() {
        if (stream != null) {
            stream.release();
            stream = null;
        }
        if (recognizer != null) {
            recognizer.release();
            recognizer = null;
        }
    }
}

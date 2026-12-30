
package com.kisotis.bookbottest.recognition;

import com.k2fsa.sherpa.onnx.OnlineModelConfig;
import com.k2fsa.sherpa.onnx.OnlineRecognizer;
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OnlineStream;
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig;

import java.io.File;

public final class BookbotStreamingRecognizer {

    public static final int SAMPLE_RATE = 16000;

    private OnlineRecognizer recognizer;
    private OnlineStream stream;

    public BookbotStreamingRecognizer(File modelDirectory)
            throws Exception {

        if (modelDirectory == null ||
                !modelDirectory.isDirectory()) {
            throw new IllegalArgumentException(
                    "Model directory not found"
            );
        }

        String encoder = new File(
                modelDirectory,
                "encoder-epoch-40-avg-7-chunk-16-left-128.int8.ort"
        ).getAbsolutePath();

        String decoder = new File(
                modelDirectory,
                "decoder-epoch-40-avg-7-chunk-16-left-128.int8.ort"
        ).getAbsolutePath();

        String joiner = new File(
                modelDirectory,
                "joiner-epoch-40-avg-7-chunk-16-left-128.int8.ort"
        ).getAbsolutePath();

        String tokens = new File(
                modelDirectory,
                "tokens.txt"
        ).getAbsolutePath();

        checkFile(encoder);
        checkFile(decoder);
        checkFile(joiner);
        checkFile(tokens);

        OnlineTransducerModelConfig transducer =
                new OnlineTransducerModelConfig();

        transducer.setEncoder(encoder);
        transducer.setDecoder(decoder);
        transducer.setJoiner(joiner);

        OnlineModelConfig model =
                new OnlineModelConfig();

        model.setTransducer(transducer);
        model.setTokens(tokens);
        model.setNumThreads(1);
        model.setDebug(false);

        OnlineRecognizerConfig config =
                new OnlineRecognizerConfig();

        config.setModelConfig(model);
        config.setDecodingMethod("greedy_search");
        config.setEnableEndpoint(true);

        recognizer = new OnlineRecognizer(null, config);

        stream = recognizer.createStream("");
    }

    private void checkFile(String path) {
        File file = new File(path);

        if (!file.exists() ||
                !file.isFile() ||
                file.length() == 0) {
            throw new IllegalArgumentException(
                    "Missing model file: " + path
            );
        }
    }

    public synchronized String acceptAudio(float[] samples) {

        if (recognizer == null || stream == null) {
            throw new IllegalStateException(
                    "Recognizer is closed"
            );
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

    public synchronized boolean isEndpoint() {
        if (recognizer == null || stream == null) {
            return false;
        }

        return recognizer.isEndpoint(stream);
    }

    public synchronized void resetStream() {
        if (recognizer != null && stream != null) {
            recognizer.reset(stream);
        }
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

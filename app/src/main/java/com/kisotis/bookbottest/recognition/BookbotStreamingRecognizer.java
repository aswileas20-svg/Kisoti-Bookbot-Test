
package com.kisotis.bookbottest.recognition;

import java.io.File;

import com.k2fsa.sherpa.onnx.OnlineModelConfig;
import com.k2fsa.sherpa.onnx.OnlineRecognizer;
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OnlineStream;
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig;

public class BookbotStreamingRecognizer {

    private OnlineRecognizer recognizer;
    private OnlineStream stream;

    private boolean closed = false;

    public BookbotStreamingRecognizer(String modelDirectory) {

        String stage = "Kuanza uchunguzi";

        try {
            File directory = new File(modelDirectory);

            stage = "Kukagua folder ya model";

            if (!directory.exists() || !directory.isDirectory()) {
                throw new Exception(
                    "Folder ya model haipo: " + modelDirectory
                );
            }

            File encoder = new File(directory,
                "encoder-epoch-40-avg-7-chunk-16-left-128.int8.ort");

            File decoder = new File(directory,
                "decoder-epoch-40-avg-7-chunk-16-left-128.int8.ort");

            File joiner = new File(directory,
                "joiner-epoch-40-avg-7-chunk-16-left-128.int8.ort");

            File tokens = new File(directory, "tokens.txt");

            stage = "Kukagua mafaili ya model";

            checkFile(encoder);
            checkFile(decoder);
            checkFile(joiner);
            checkFile(tokens);

            stage = "Kuunda Transducer Model Config";

            OnlineTransducerModelConfig transducer =
                new OnlineTransducerModelConfig();

            transducer.setEncoder(encoder.getAbsolutePath());
            transducer.setDecoder(decoder.getAbsolutePath());
            transducer.setJoiner(joiner.getAbsolutePath());

            stage = "Kuunda Online Model Config";

            OnlineModelConfig model = new OnlineModelConfig();

            model.setTransducer(transducer);
            model.setTokens(tokens.getAbsolutePath());
            model.setNumThreads(1);
            model.setDebug(false);

            stage = "Kuunda Online Recognizer Config";

            OnlineRecognizerConfig config =
                new OnlineRecognizerConfig();

            config.setModelConfig(model);
            config.setDecodingMethod("greedy_search");
            config.setEnableEndpoint(true);

            stage = "Kuanzisha OnlineRecognizer";

            recognizer = new OnlineRecognizer(null, config);

            stage = "Kuunda Online Stream";

            stream = recognizer.createStream("");

        } catch (Throwable error) {

            releaseResources();

            String message =
                "MODEL INITIALIZATION FAILED\n" +
                "Hatua: " + stage + "\n" +
                "Hitilafu: " + error.getClass().getSimpleName() +
                "\nMaelezo: " + error.getMessage();

            throw new IllegalStateException(message, error);
        }
    }

    private void checkFile(File file) throws Exception {

        if (!file.exists()) {
            throw new Exception(
                "Faili halipo: " + file.getName()
            );
        }

        if (!file.isFile()) {
            throw new Exception(
                "Si faili halali: " + file.getName()
            );
        }

        if (file.length() <= 0) {
            throw new Exception(
                "Faili lina ukubwa wa sifuri: " + file.getName()
            );
        }
    }

    public synchronized String acceptAudio(float[] samples) {

        if (closed || recognizer == null || stream == null) {
            throw new IllegalStateException(
                "Recognizer haijaanzishwa au imefungwa."
            );
        }

        try {
            stream.acceptWaveform(samples, 16000);

            while (recognizer.isReady(stream)) {
                recognizer.decode(stream);
            }

            return recognizer.getResult(stream).getText();

        } catch (Throwable error) {

            throw new IllegalStateException(
                "Hitilafu wakati wa kuchakata sauti: " +
                error.getClass().getSimpleName() +
                " - " + error.getMessage(),
                error
            );
        }
    }

    public synchronized boolean isEndpoint() {

        if (closed || recognizer == null || stream == null) {
            return false;
        }

        return recognizer.isEndpoint(stream);
    }

    public synchronized void resetStream() {

        if (closed || recognizer == null || stream == null) {
            return;
        }

        recognizer.reset(stream);
    }

    private void releaseResources() {

        try {
            if (stream != null) {
                stream.release();
                stream = null;
            }
        } catch (Throwable ignored) {
        }

        try {
            if (recognizer != null) {
                recognizer.release();
                recognizer = null;
            }
        } catch (Throwable ignored) {
        }
    }

    public synchronized void close() {

        if (closed) {
            return;
        }

        closed = true;
        releaseResources();
    }
}

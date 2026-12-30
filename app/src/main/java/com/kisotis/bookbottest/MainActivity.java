
package com.kisotis.bookbottest;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.kisotis.bookbottest.recognition.BookbotStreamingRecognizer;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

public class MainActivity extends Activity {

    private static final int REQUEST_MIC = 100;
    private static final int SAMPLE_RATE = 16000;

    private Button startButton;
    private TextView statusText;
    private TextView resultText;

    private volatile boolean recording = false;
    private volatile boolean destroyed = false;

    private AudioRecord audioRecord;
    private Thread recordingThread;
    private Thread setupThread;

    private BookbotStreamingRecognizer recognizer;

    private final String BASE_URL =
            "https://huggingface.co/bookbot/" +
            "sherpa-onnx-ort-zipformer-streaming-robust-sw-v4/resolve/main/";

    private final String[] MODEL_FILES = {
            "encoder-epoch-40-avg-7-chunk-16-left-128.int8.ort",
            "decoder-epoch-40-avg-7-chunk-16-left-128.int8.ort",
            "joiner-epoch-40-avg-7-chunk-16-left-128.int8.ort",
            "tokens.txt"
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        createInterface();
        prepareModel();
    }

    private void createInterface() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 24, 24, 24);

        statusText = new TextView(this);
        statusText.setText("Preparing Bookbot model...");
        statusText.setTextSize(17);
        statusText.setPadding(0, 10, 0, 20);

        startButton = new Button(this);
        startButton.setText("START");
        startButton.setEnabled(false);

        resultText = new TextView(this);
        resultText.setTextSize(20);
        resultText.setText("Recognized phonemes will appear here.");
        resultText.setPadding(0, 20, 0, 20);

        ScrollView scrollView = new ScrollView(this);
        scrollView.addView(resultText);

        root.addView(statusText);
        root.addView(startButton);
        root.addView(scrollView);

        setContentView(root);

        startButton.setOnClickListener(v -> {
            if (recording) {
                stopListening();
            } else {
                checkMicrophonePermission();
            }
        });
    }

    private void prepareModel() {
        setupThread = new Thread(() -> {
            try {
                File modelDirectory =
                        new File(getFilesDir(), "bookbot_model");

                if (!modelDirectory.exists()
                        && !modelDirectory.mkdirs()) {
                    throw new Exception("Cannot create model directory");
                }

                for (String filename : MODEL_FILES) {
                    File target = new File(modelDirectory, filename);

                    if (target.exists() && target.length() > 0) {
                        continue;
                    }

                    downloadFile(filename, target);
                }

                BookbotStreamingRecognizer newRecognizer =
                        new BookbotStreamingRecognizer(modelDirectory);

                if (destroyed) {
                    newRecognizer.close();
                    return;
                }

                recognizer = newRecognizer;

                runOnUiThread(() -> {
                    statusText.setText("Model ready. Press START.");
                    startButton.setEnabled(true);
                });

            } catch (Exception e) {
                showError("Model error: " + e.getMessage());
            }
        });

        setupThread.start();
    }

    private void downloadFile(String filename, File destination)
            throws Exception {

        URL url = new URL(BASE_URL + filename);
        HttpURLConnection connection =
                (HttpURLConnection) url.openConnection();

        connection.setRequestMethod("GET");
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(60000);
        connection.setInstanceFollowRedirects(true);

        File temporary = new File(
                destination.getAbsolutePath() + ".part"
        );

        try {
            connection.connect();

            int response = connection.getResponseCode();

            if (response != HttpURLConnection.HTTP_OK) {
                throw new Exception(
                        "Download failed: HTTP " + response
                );
            }

            long total = connection.getContentLengthLong();
            long downloaded = 0;

            try (InputStream input = new BufferedInputStream(
                    connection.getInputStream());
                 FileOutputStream output =
                         new FileOutputStream(temporary)) {

                byte[] buffer = new byte[8192];
                int count;

                while ((count = input.read(buffer)) != -1) {
                    if (destroyed) {
                        throw new Exception("App closed");
                    }

                    output.write(buffer, 0, count);
                    downloaded += count;

                    if (total > 0) {
                        int percent =
                                (int) (downloaded * 100 / total);

                        final String message =
                                "Downloading " + filename +
                                " (" + percent + "%)";

                        runOnUiThread(() ->
                                statusText.setText(message)
                        );
                    }
                }

                output.flush();
            }

            if (!temporary.exists() || temporary.length() == 0) {
                throw new Exception("Downloaded file is empty");
            }

            if (destination.exists()) {
                destination.delete();
            }

            if (!temporary.renameTo(destination)) {
                throw new Exception("Cannot save model file");
            }

        } finally {
            connection.disconnect();
            if (temporary.exists()) {
                temporary.delete();
            }
        }
    }

    private void checkMicrophonePermission() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED) {
            startListening();
        } else {
            requestPermissions(
                    new String[]{Manifest.permission.RECORD_AUDIO},
                    REQUEST_MIC
            );
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults) {

        super.onRequestPermissionsResult(
                requestCode, permissions, grantResults
        );

        if (requestCode == REQUEST_MIC
                && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startListening();
        } else {
            statusText.setText("Microphone permission denied.");
        }
    }

    private void startListening() {
        if (recognizer == null || recording) {
            return;
        }

        int minimumBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
        );

        if (minimumBuffer <= 0) {
            statusText.setText("AudioRecord is not supported.");
            return;
        }

        int bufferSize = Math.max(minimumBuffer, 3200);

        try {
            audioRecord = new AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
            );

            if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
                throw new Exception("Microphone initialization failed");
            }

            recognizer.resetStream();

            recording = true;
            audioRecord.startRecording();

            startButton.setText("STOP");
            statusText.setText("Listening...");

            recordingThread = new Thread(() -> {
                short[] pcmBuffer = new short[1600];
                float[] floatBuffer = new float[1600];

                try {
                    while (recording && !destroyed) {
                        int count = audioRecord.read(
                                pcmBuffer,
                                0,
                                pcmBuffer.length
                        );

                        if (count <= 0) {
                            continue;
                        }

                        for (int i = 0; i < count; i++) {
                            floatBuffer[i] =
                                    pcmBuffer[i] / 32768.0f;
                        }

                        float[] audio = new float[count];

                        System.arraycopy(
                                floatBuffer, 0, audio, 0, count
                        );

                        String result =
                                recognizer.acceptAudio(audio);

                        if (result != null && !result.isEmpty()) {
                            runOnUiThread(() -> {
                                if (!destroyed) {
                                    resultText.setText(result);
                                }
                            });
                        }

                        if (recognizer.isEndpoint()) {
                            recognizer.resetStream();
                        }
                    }

                } catch (Exception e) {
                    showError("Audio error: " + e.getMessage());

                } finally {
                    releaseAudioRecord();

                    recording = false;

                    runOnUiThread(() -> {
                        if (!destroyed) {
                            startButton.setText("START");
                            statusText.setText("Stopped.");
                        }
                    });
                }
            });

            recordingThread.start();

        } catch (Exception e) {
            recording = false;
            releaseAudioRecord();
            statusText.setText("Start error: " + e.getMessage());
            startButton.setText("START");
        }
    }

    private void stopListening() {
        recording = false;

        if (audioRecord != null) {
            try {
                audioRecord.stop();
            } catch (Exception ignored) {
            }
        }

        startButton.setText("START");
        statusText.setText("Stopping...");
    }

    private synchronized void releaseAudioRecord() {
        if (audioRecord != null) {
            try {
                audioRecord.release();
            } catch (Exception ignored) {
            }

            audioRecord = null;
        }
    }

    private void showError(String message) {
        runOnUiThread(() -> {
            if (!destroyed) {
                statusText.setText(message);
                startButton.setEnabled(false);
            }
        });
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        recording = false;

        if (audioRecord != null) {
            try {
                audioRecord.stop();
            } catch (Exception ignored) {
            }
        }

        if (recordingThread != null) {
            try {
                recordingThread.join(1500);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }

        if (recognizer != null &&
                (recordingThread == null || !recordingThread.isAlive())) {
            recognizer.close();
            recognizer = null;
        }

        super.onDestroy();
    }
}

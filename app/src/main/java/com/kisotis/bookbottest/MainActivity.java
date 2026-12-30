
package com.kisotis.bookbottest;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.kisotis.bookbottest.recognition.BookbotModelDownloader;
import com.kisotis.bookbottest.recognition.BookbotStreamingRecognizer;

import java.io.File;

public class MainActivity extends Activity {

    private static final int SAMPLE_RATE = 16000;
    private static final int REQUEST_AUDIO = 100;

    private TextView status;
    private TextView transcript;
    private Button startButton;

    private BookbotStreamingRecognizer recognizer;

    private volatile boolean isRecording = false;
    private AudioRecord audioRecord;
    private Thread recordingThread;

    private boolean modelReady = false;
    private boolean loadingModel = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        createInterface();
        prepareModel();
    }

    private void createInterface() {

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(24, 24, 24, 24);

        status = new TextView(this);
        status.setText("Kisoti Bookbot - Preparing model...");
        status.setTextSize(16);

        startButton = new Button(this);
        startButton.setText("START LISTENING");
        startButton.setEnabled(false);
        startButton.setOnClickListener(v -> checkPermission());

        transcript = new TextView(this);
        transcript.setText("Streaming phonemes will appear here.");
        transcript.setTextSize(20);
        transcript.setPadding(0, 24, 0, 24);

        layout.addView(status);
        layout.addView(startButton);
        layout.addView(transcript);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(layout);

        setContentView(scroll);
    }

    private void prepareModel() {

        if (loadingModel || modelReady) {
            return;
        }

        loadingModel = true;
        status.setText("Downloading Bookbot model...");

        new Thread(() -> {

            File modelDirectory = new File(
                    getFilesDir(),
                    "bookbot_model"
            );

            BookbotModelDownloader.download(
                    modelDirectory,
                    new BookbotModelDownloader.ProgressListener() {

                        @Override
                        public void onProgress(
                                String file,
                                int percent
                        ) {
                            runOnUiThread(() ->
                                    status.setText(
                                            "Downloading: " + file
                                                    + "\n" + percent + "%"
                                    )
                            );
                        }

                        @Override
                        public void onComplete(File directory) {

                            try {
                                recognizer =
                                        new BookbotStreamingRecognizer(
                                                directory
                                        );

                                runOnUiThread(() -> {
                                    loadingModel = false;
                                    modelReady = true;

                                    status.setText(
                                            "Bookbot model ready"
                                    );

                                    startButton.setEnabled(true);
                                });

                            } catch (Exception e) {
                                showError(
                                        "Recognizer initialization failed: "
                                                + e.getMessage()
                                );
                            }
                        }

                        @Override
                        public void onError(String message) {
                            showError(
                                    "Model download failed: " + message
                            );
                        }
                    }
            );

        }).start();
    }

    private void showError(String message) {

        runOnUiThread(() -> {
            loadingModel = false;
            modelReady = false;
            status.setText(message);
            startButton.setEnabled(false);
        });
    }

    private void checkPermission() {

        if (!modelReady) {
            status.setText("Bookbot model is not ready.");
            return;
        }

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {

            requestPermissions(
                    new String[]{
                            Manifest.permission.RECORD_AUDIO
                    },
                    REQUEST_AUDIO
            );

        } else {
            startListening();
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] results
    ) {
        super.onRequestPermissionsResult(
                requestCode,
                permissions,
                results
        );

        if (requestCode == REQUEST_AUDIO
                && results.length > 0
                && results[0] == PackageManager.PERMISSION_GRANTED) {

            startListening();
        }
    }

    private void startListening() {

        if (isRecording || recognizer == null) {
            return;
        }

        int minBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
        );

        if (minBuffer <= 0) {
            status.setText("Invalid microphone buffer.");
            return;
        }

        int bufferSize = Math.max(
                minBuffer * 2,
                SAMPLE_RATE / 5
        );

        AudioRecord recorder = new AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
        );

        if (recorder.getState()
                != AudioRecord.STATE_INITIALIZED) {

            recorder.release();
            status.setText("Microphone initialization failed.");
            return;
        }

        audioRecord = recorder;

        try {
            recorder.startRecording();
        } catch (Exception e) {
            recorder.release();
            audioRecord = null;
            status.setText("Cannot start microphone: " + e.getMessage());
            return;
        }

        isRecording = true;

        startButton.setText("STOP LISTENING");
        status.setText("Listening - Bookbot streaming");

        recordingThread = new Thread(() -> {

            short[] shortBuffer = new short[1600];

            try {
                while (isRecording) {

                    int read = recorder.read(
                            shortBuffer,
                            0,
                            shortBuffer.length
                    );

                    if (read > 0) {

                        float[] audio = new float[read];

                        for (int i = 0; i < read; i++) {
                            audio[i] = shortBuffer[i] / 32768.0f;
                        }

                        String result =
                                recognizer.acceptAudio(audio);

                        if (result != null && !result.isEmpty()) {

                            runOnUiThread(() -> {
                                transcript.setText(result);
                            });
                        }

                        if (recognizer.isEndpoint()) {

                            String finalResult =
                                    recognizer.getCurrentResult();

                            recognizer.resetStream();

                            if (finalResult != null
                                    && !finalResult.isEmpty()) {

                                runOnUiThread(() -> {
                                    transcript.setText(
                                            finalResult
                                    );
                                });
                            }
                        }

                    } else if (read < 0) {
                        runOnUiThread(() ->
                                status.setText(
                                        "Microphone read error: " + read
                                )
                        );
                        break;
                    }
                }

            } catch (Exception e) {

                runOnUiThread(() ->
                        status.setText(
                                "Streaming error: " + e.getMessage()
                        )
                );

            } finally {

                isRecording = false;

                try {
                    recorder.stop();
                } catch (Exception ignored) {
                }

                recorder.release();

                if (audioRecord == recorder) {
                    audioRecord = null;
                }

                runOnUiThread(() -> {
                    startButton.setText("START LISTENING");
                    if (!isFinishing()) {
                        status.setText("Listening stopped");
                    }
                });
            }

        });

        recordingThread.start();
    }

    private void stopListening() {

        isRecording = false;

        AudioRecord recorder = audioRecord;

        if (recorder != null) {
            try {
                recorder.stop();
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    protected void onDestroy() {

        stopListening();

        if (recognizer != null) {
            recognizer.close();
            recognizer = null;
        }

        super.onDestroy();
    }
}

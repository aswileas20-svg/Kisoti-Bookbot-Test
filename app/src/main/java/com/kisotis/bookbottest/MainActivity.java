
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

import com.kisotis.bookbottest.recognition.SwahiliLexiconDecoder;

import java.io.IOException;

public class MainActivity extends Activity {

    private static final int SAMPLE_RATE = 16000;
    private static final int REQUEST_AUDIO = 100;

    private TextView status;
    private TextView transcript;
    private Button startButton;

    private AudioRecord audioRecord;
    private Thread recordingThread;

    private volatile boolean isRecording = false;

    private SwahiliLexiconDecoder decoder;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        createInterface();
        loadDecoder();
    }

    private void createInterface() {

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(24, 24, 24, 24);

        status = new TextView(this);
        status.setText("Kisoti Bookbot Test - Loading...");

        transcript = new TextView(this);
        transcript.setText("Waiting for recognition...");
        transcript.setTextSize(20);

        startButton = new Button(this);
        startButton.setText("START LISTENING");
        startButton.setOnClickListener(v -> checkPermission());

        layout.addView(status);
        layout.addView(startButton);
        layout.addView(transcript);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(layout);

        setContentView(scroll);
    }

    private void loadDecoder() {

        try {
            decoder = SwahiliLexiconDecoder.load(this);

            status.setText(
                    "Ready - Swahili lexicon loaded successfully"
            );

            transcript.setText(
                    "Lexicon is available offline.\n"
                    + "Bookbot recognizer is not connected yet."
            );

        } catch (IOException e) {

            decoder = null;

            status.setText("Lexicon loading failed");

            transcript.setText(
                    e.getMessage() == null
                            ? "Could not load Swahili lexicon."
                            : e.getMessage()
            );
        }
    }

    private void checkPermission() {

        if (decoder == null) {
            status.setText("Decoder is not ready.");
            return;
        }

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {

            requestPermissions(
                    new String[]{Manifest.permission.RECORD_AUDIO},
                    REQUEST_AUDIO
            );

        } else {
            startRecording();
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] results) {

        super.onRequestPermissionsResult(
                requestCode,
                permissions,
                results
        );

        if (requestCode == REQUEST_AUDIO
                && results.length > 0
                && results[0] == PackageManager.PERMISSION_GRANTED) {

            startRecording();
        }
    }

    private void startRecording() {

        if (isRecording) {
            stopRecording();
            return;
        }

        int minBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
        );

        if (minBuffer <= 0) {
            status.setText("Invalid microphone buffer size.");
            return;
        }

        try {

            audioRecord = new AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuffer * 2
            );

            if (audioRecord.getState()
                    != AudioRecord.STATE_INITIALIZED) {

                status.setText("Microphone initialization failed");
                audioRecord.release();
                audioRecord = null;
                return;
            }

            audioRecord.startRecording();

            isRecording = true;

            startButton.setText("STOP LISTENING");
            status.setText("Microphone active - capture test");

            recordingThread = new Thread(() -> {

                short[] buffer = new short[3200];

                while (isRecording) {

                    int read = audioRecord.read(
                            buffer,
                            0,
                            buffer.length
                    );

                    if (read < 0) {
                        break;
                    }

                    // Audio capture only.
                    // Bookbot streaming recognition is not connected.
                }
            });

            recordingThread.start();

        } catch (SecurityException | IllegalStateException e) {

            status.setText("Microphone error: " + e.getMessage());
            stopRecording();
        }
    }

    private void stopRecording() {

        isRecording = false;

        if (audioRecord != null) {

            try {
                audioRecord.stop();
            } catch (IllegalStateException ignored) {
            }

            audioRecord.release();
            audioRecord = null;
        }

        startButton.setText("START LISTENING");
        status.setText("Stopped");
    }

    @Override
    protected void onDestroy() {
        stopRecording();
        super.onDestroy();
    }
}

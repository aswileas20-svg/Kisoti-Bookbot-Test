

package com.kisotis.bookbottest;

import android.Manifest;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.app.Activity;

public class MainActivity extends Activity {

    private TextView status;
    private TextView transcript;
    private Button startButton;
    private AudioRecord audioRecord;
    private Thread recordingThread;
    private volatile boolean isRecording = false;

    private static final int SAMPLE_RATE = 16000;
    private static final int REQUEST_AUDIO = 100;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(24, 24, 24, 24);

        status = new TextView(this);
        status.setText("Kisoti Bookbot Test - Ready");

        transcript = new TextView(this);
        transcript.setText("Streaming transcript will appear here.");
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

    private void checkPermission() {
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
            int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);

        if (requestCode == REQUEST_AUDIO
                && results.length > 0
                && results[0] == PackageManager.PERMISSION_GRANTED) {
            startRecording();
        }
    }

    private void startRecording() {
        int minBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
        );

        audioRecord = new AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuffer * 2
        );

        if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
            status.setText("Microphone initialization failed");
            return;
        }

        audioRecord.startRecording();
        isRecording = true;

        startButton.setText("STOP LISTENING");
        status.setText("Listening...");

        recordingThread = new Thread(() -> {
            short[] buffer = new short[3200];

            while (isRecording) {
                int read = audioRecord.read(buffer, 0, buffer.length);

                if (read > 0) {
                    // Audio capture test only.
                    // Bookbot streaming recognition will be connected next.
                }
            }
        });

        recordingThread.start();
    }
}

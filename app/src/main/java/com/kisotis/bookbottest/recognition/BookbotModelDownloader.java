

package com.kisotis.bookbottest.recognition;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

public final class BookbotModelDownloader {

    private static final String BASE_URL =
            "https://huggingface.co/bookbot/" +
            "sherpa-onnx-ort-zipformer-streaming-robust-sw-v4/" +
            "resolve/main/";

    private static final String[] FILES = {
            "encoder-epoch-40-avg-7-chunk-16-left-128.int8.ort",
            "decoder-epoch-40-avg-7-chunk-16-left-128.int8.ort",
            "joiner-epoch-40-avg-7-chunk-16-left-128.int8.ort",
            "tokens.txt"
    };

    public interface ProgressListener {
        void onProgress(String file, int percent);
        void onComplete(File directory);
        void onError(String message);
    }

    private BookbotModelDownloader() {
    }

    public static void download(
            File directory,
            ProgressListener listener
    ) {

        try {
            if (!directory.exists() && !directory.mkdirs()) {
                throw new Exception("Cannot create model directory");
            }

            for (String fileName : FILES) {
                downloadFile(directory, fileName, listener);
            }

            listener.onComplete(directory);

        } catch (Exception e) {
            listener.onError(e.getMessage() == null
                    ? "Model download failed"
                    : e.getMessage());
        }
    }

    private static void downloadFile(
            File directory,
            String fileName,
            ProgressListener listener
    ) throws Exception {

        File destination = new File(directory, fileName);

        if (destination.exists() && destination.length() > 0) {
            listener.onProgress(fileName, 100);
            return;
        }

        File temporary = new File(
                directory,
                fileName + ".part"
        );

        URL url = new URL(BASE_URL + fileName);

        HttpURLConnection connection =
                (HttpURLConnection) url.openConnection();

        connection.setRequestMethod("GET");
        connection.setConnectTimeout(30000);
        connection.setReadTimeout(60000);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty(
                "User-Agent",
                "Kisoti-Bookbot-Test"
        );

        try {
            int response = connection.getResponseCode();

            if (response != HttpURLConnection.HTTP_OK) {
                throw new Exception(
                        "Download failed: HTTP " + response
                );
            }

            int total = connection.getContentLength();

            try (InputStream input = new BufferedInputStream(
                    connection.getInputStream());
                 FileOutputStream output =
                         new FileOutputStream(temporary)) {

                byte[] buffer = new byte[8192];
                long downloaded = 0;
                int count;
                int lastPercent = -1;

                while ((count = input.read(buffer)) != -1) {
                    output.write(buffer, 0, count);
                    downloaded += count;

                    if (total > 0) {
                        int percent = (int) (
                                downloaded * 100L / total
                        );

                        if (percent != lastPercent) {
                            listener.onProgress(
                                    fileName,
                                    percent
                            );
                            lastPercent = percent;
                        }
                    }
                }

                output.flush();
            }

            if (!temporary.exists() || temporary.length() == 0) {
                throw new Exception(
                        "Downloaded file is empty: " + fileName
                );
            }

            if (destination.exists() && !destination.delete()) {
                throw new Exception(
                        "Cannot replace model file: " + fileName
                );
            }

            if (!temporary.renameTo(destination)) {
                throw new Exception(
                        "Cannot save model file: " + fileName
                );
            }

        } finally {
            connection.disconnect();

            if (temporary.exists()) {
                temporary.delete();
            }
        }
    }
}

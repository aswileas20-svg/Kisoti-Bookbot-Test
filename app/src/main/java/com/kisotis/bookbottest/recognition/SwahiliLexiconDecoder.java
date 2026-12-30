
package com.kisotis.bookbottest.recognition;

import android.content.Context;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class SwahiliLexiconDecoder {

    private static final String ASSET_FILE = "swahili_lexicon.txt";
    private static final double UNKNOWN_PENALTY = -12.0;
    private static final double WORD_PENALTY = -2.0;

    private final List<Entry> entries = new ArrayList<>();

    private SwahiliLexiconDecoder() {
    }

    public static SwahiliLexiconDecoder load(Context context)
            throws IOException {

        SwahiliLexiconDecoder decoder =
                new SwahiliLexiconDecoder();

        try (InputStream input =
                     context.getAssets().open(ASSET_FILE);
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(
                             input,
                             StandardCharsets.UTF_8))) {

            String line;

            while ((line = reader.readLine()) != null) {

                line = line.trim();

                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }

                String[] fields = line.split("\\t");

                if (fields.length < 2) {
                    continue;
                }

                String word = fields[0].trim();
                String pronunciation = fields[1].trim();

                if (word.isEmpty() || pronunciation.isEmpty()) {
                    continue;
                }

                int frequency = 1;

                if (fields.length >= 3) {
                    try {
                        frequency = Math.max(
                                1,
                                Integer.parseInt(fields[2].trim())
                        );
                    } catch (NumberFormatException ignored) {
                        frequency = 1;
                    }
                }

                String[] phonemes =
                        pronunciation.split("\\s+");

                decoder.entries.add(
                        new Entry(word, phonemes, frequency)
                );
            }
        }

        if (decoder.entries.isEmpty()) {
            throw new IOException(
                    "Swahili lexicon is empty or invalid."
            );
        }

        return decoder;
    }

    /**
     * Converts Bookbot phoneme tokens into candidate Swahili words.
     *
     * Input must contain the actual token strings from Bookbot,
     * not token IDs.
     */
    public synchronized String decode(List<String> inputTokens) {

        if (inputTokens == null || inputTokens.isEmpty()) {
            return "";
        }

        List<String> tokens = new ArrayList<>();

        for (String token : inputTokens) {
            if (token != null && !token.trim().isEmpty()) {
                tokens.add(token.trim());
            }
        }

        if (tokens.isEmpty()) {
            return "";
        }

        int count = tokens.size();

        Path[] best = new Path[count + 1];

        best[0] = new Path(0.0, "");

        for (int position = 0; position < count; position++) {

            Path current = best[position];

            if (current == null) {
                continue;
            }

            // Unknown phoneme fallback.
            String unknown = "⟦" + tokens.get(position) + "⟧";

            update(
                    best,
                    position + 1,
                    current.score + UNKNOWN_PENALTY,
                    append(current.text, unknown)
            );

            // Match dictionary pronunciations.
            for (Entry entry : entries) {

                int length = entry.phonemes.length;

                if (position + length > count) {
                    continue;
                }

                if (!matches(tokens, position, entry.phonemes)) {
                    continue;
                }

                double score =
                        Math.log(entry.frequency)
                                + WORD_PENALTY
                                + (length * 0.02);

                update(
                        best,
                        position + length,
                        current.score + score,
                        append(current.text, entry.word)
                );
            }
        }

        Path result = best[count];

        return result == null ? "" : result.text.trim();
    }

    private static boolean matches(
            List<String> input,
            int start,
            String[] pronunciation) {

        for (int i = 0; i < pronunciation.length; i++) {

            if (!input.get(start + i)
                    .equals(pronunciation[i])) {
                return false;
            }
        }

        return true;
    }

    private static void update(
            Path[] paths,
            int position,
            double score,
            String text) {

        Path old = paths[position];

        if (old == null || score > old.score) {
            paths[position] = new Path(score, text);
        }
    }

    private static String append(String oldText, String word) {

        if (oldText == null || oldText.isEmpty()) {
            return word;
        }

        return oldText + " " + word;
    }

    private static final class Entry {

        final String word;
        final String[] phonemes;
        final int frequency;

        Entry(
                String word,
                String[] phonemes,
                int frequency) {

            this.word = word;
            this.phonemes = phonemes;
            this.frequency = frequency;
        }
    }

    private static final class Path {

        final double score;
        final String text;

        Path(double score, String text) {
            this.score = score;
            this.text = text;
        }
    }
}

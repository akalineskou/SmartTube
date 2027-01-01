package com.liskovsoft.smartyoutubetv2.common.misc;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class VideoSectionsStore {
    private static final String FILE_NAME = "video_sections.json";
    private static final String START_MS = "startMs";
    private static final String END_MS = "endMs";

    private final File mFile;

    public VideoSectionsStore(File filesDir) {
        if (filesDir == null) {
            throw new IllegalArgumentException("Files directory is required");
        }

        mFile = new File(filesDir, FILE_NAME);
    }

    public List<Section> getSections(String videoId) throws IOException, JSONException {
        if (videoId == null || videoId.isEmpty()) {
            return Collections.emptyList();
        }

        JSONArray sections = readDatabase().optJSONArray(videoId);
        if (sections == null) {
            return Collections.emptyList();
        }

        List<Section> result = new ArrayList<>();
        for (int i = 0; i < sections.length(); i++) {
            JSONObject section = sections.getJSONObject(i);
            long startMs = section.getLong(START_MS);
            long endMs = section.getLong(END_MS);
            validateSection(startMs, endMs);
            result.add(new Section(startMs, endMs));
        }

        return result;
    }

    public void addSection(String videoId, long startMs, long endMs) throws IOException, JSONException {
        if (videoId == null || videoId.isEmpty()) {
            throw new IllegalArgumentException("Video ID is required");
        }
        if (startMs < 0 || endMs <= startMs) {
            throw new IllegalArgumentException("Video section end must be after its start");
        }

        JSONObject database = readDatabase();
        JSONArray sections = database.optJSONArray(videoId);
        if (sections == null) {
            sections = new JSONArray();
        }
        sections.put(new JSONObject().put(START_MS, startMs).put(END_MS, endMs));
        database.put(videoId, sections);
        writeDatabase(database);
    }

    public boolean removeSection(String videoId, int sectionIndex) throws IOException, JSONException {
        if (videoId == null || videoId.isEmpty() || sectionIndex < 0) {
            return false;
        }

        JSONObject database = readDatabase();
        JSONArray sections = database.optJSONArray(videoId);
        if (sections == null || sectionIndex >= sections.length()) {
            return false;
        }

        JSONArray remainingSections = new JSONArray();
        for (int i = 0; i < sections.length(); i++) {
            if (i != sectionIndex) {
                remainingSections.put(sections.get(i));
            }
        }

        if (remainingSections.length() == 0) {
            database.remove(videoId);
        } else {
            database.put(videoId, remainingSections);
        }
        writeDatabase(database);
        return true;
    }

    private JSONObject readDatabase() throws IOException, JSONException {
        if (!mFile.exists()) {
            return new JSONObject();
        }

        try (FileInputStream input = new FileInputStream(mFile);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
            }
            return new JSONObject(new String(output.toByteArray(), StandardCharsets.UTF_8));
        }
    }

    private void writeDatabase(JSONObject database) throws IOException {
        File parent = mFile.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Unable to create video sections directory");
        }

        File temporaryFile = new File(parent, FILE_NAME + ".tmp");
        try (FileOutputStream output = new FileOutputStream(temporaryFile)) {
            output.write(database.toString().getBytes(StandardCharsets.UTF_8));
            output.getFD().sync();
        }

        if (!temporaryFile.renameTo(mFile)) {
            throw new IOException("Unable to save video sections");
        }
    }

    private static void validateSection(long startMs, long endMs) throws JSONException {
        if (startMs < 0 || endMs <= startMs) {
            throw new JSONException("Invalid video section range");
        }
    }

    public static final class Section {
        public final long startMs;
        public final long endMs;

        public Section(long startMs, long endMs) {
            this.startMs = startMs;
            this.endMs = endMs;
        }
    }
}

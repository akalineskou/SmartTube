package com.liskovsoft.smartyoutubetv2.common.misc;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class VideoSectionsStoreTest {
    @Rule
    public final TemporaryFolder mTemporaryFolder = new TemporaryFolder();

    @Test
    public void storesMultipleSectionsPerVideo() throws Exception {
        File filesDir = mTemporaryFolder.newFolder();
        VideoSectionsStore store = new VideoSectionsStore(filesDir);

        store.addSection("video-1", 1_000, 5_000);
        store.addSection("video-1", 8_000, 12_000);
        store.addSection("video-2", 2_000, 4_000);

        List<VideoSectionsStore.Section> videoOneSections =
                new VideoSectionsStore(filesDir).getSections("video-1");
        List<VideoSectionsStore.Section> videoTwoSections =
                new VideoSectionsStore(filesDir).getSections("video-2");

        assertEquals(2, videoOneSections.size());
        assertEquals(1_000, videoOneSections.get(0).startMs);
        assertEquals(5_000, videoOneSections.get(0).endMs);
        assertEquals(8_000, videoOneSections.get(1).startMs);
        assertEquals(12_000, videoOneSections.get(1).endMs);
        assertEquals(1, videoTwoSections.size());
        assertEquals(2_000, videoTwoSections.get(0).startMs);
        assertEquals(4_000, videoTwoSections.get(0).endMs);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsSectionsWithEndAtOrBeforeStart() throws Exception {
        new VideoSectionsStore(mTemporaryFolder.newFolder()).addSection("video-1", 5_000, 5_000);
    }

    @Test
    public void removesOnlyTheSelectedSection() throws Exception {
        VideoSectionsStore store = new VideoSectionsStore(mTemporaryFolder.newFolder());
        store.addSection("video-1", 1_000, 5_000);
        store.addSection("video-1", 8_000, 12_000);
        store.addSection("video-2", 2_000, 4_000);

        assertTrue(store.removeSection("video-1", 0));
        assertFalse(store.removeSection("video-1", 4));

        List<VideoSectionsStore.Section> videoOneSections = store.getSections("video-1");
        assertEquals(1, videoOneSections.size());
        assertEquals(8_000, videoOneSections.get(0).startMs);
        assertEquals(12_000, videoOneSections.get(0).endMs);
        assertEquals(1, store.getSections("video-2").size());
    }
}

package com.liskovsoft.smartyoutubetv2.common.misc;

import com.liskovsoft.smartyoutubetv2.common.utils.Utils;

import org.junit.Test;

import java.io.File;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class BackupAndRestoreManagerTest {
    @Test
    public void fdroidRestoreIncludesStableAppMediaBackupDirectory() {
        File fdroidMediaDir = new File("/storage/emulated/0/Android/media/app.smarttube.fdroid");

        assertEquals(
                new File("/storage/emulated/0/Android/media/org.smarttube.stable/data"),
                BackupAndRestoreManager.getStableBackupDataDir(
                        fdroidMediaDir, Utils.PACKAGE_NAME_SMARTTUBE_FDROID));
    }

    @Test
    public void stableRestoreDoesNotScanFdroidAppMediaBackupDirectory() {
        File stableMediaDir = new File("/storage/emulated/0/Android/media/org.smarttube.stable");

        assertNull(BackupAndRestoreManager.getStableBackupDataDir(
                stableMediaDir, Utils.PACKAGE_NAME_SMARTTUBE_STABLE));
    }
}

package com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers;

import android.os.Handler;
import android.os.Looper;

import com.liskovsoft.googlecommon.common.helpers.ServiceHelper;
import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.sharedutils.mylogger.Log;
import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.BasePlayerController;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.UiOptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.PlaybackView;
import com.liskovsoft.smartyoutubetv2.common.misc.VideoSectionsStore;
import com.liskovsoft.smartyoutubetv2.common.misc.VideoSectionsStore.Section;
import com.liskovsoft.smartyoutubetv2.common.misc.GDriveBackupWorker;
import com.liskovsoft.smartyoutubetv2.common.utils.AppDialogUtil;

import org.json.JSONException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class VideoSectionsController extends BasePlayerController {
    private static final String TAG = VideoSectionsController.class.getSimpleName();
    private static final long LOOP_CHECK_INTERVAL_MS = 100;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mLoopCheck = this::checkLoop;
    private VideoSectionsStore mStore;
    private String mVideoId;
    private long mPendingStartMs = -1;
    private Section mActiveSection;
    private boolean mHideSectionsDialog;

    @Override
    public void onNewVideo(Video item) {
        String videoId = item != null ? item.videoId : null;
        if (!Objects.equals(mVideoId, videoId)) {
            stopLoop();
            mPendingStartMs = -1;
        }
        mVideoId = videoId;
    }

    @Override
    public void onFinish() {
        stopLoop();
        mPendingStartMs = -1;
        mHideSectionsDialog = false;
    }

    @Override
    public void onViewDestroyed() {
        stopLoop();
        mPendingStartMs = -1;
        mHideSectionsDialog = false;
    }

    @Override
    public void onButtonClicked(int buttonId, int buttonState) {
        if (buttonId == R.id.action_video_sections) {
            showSectionsDialog();
        }
    }

    private void showSectionsDialog() {
        Video video = getVideo();
        if (video == null || video.videoId == null) {
            MessageHelpers.showMessage(getContext(), R.string.video_sections_unavailable);
            return;
        }

        mVideoId = video.videoId;
        mHideSectionsDialog = false;
        AppDialogPresenter dialog = getAppDialogPresenter();
        List<Section> savedSections;
        List<OptionItem> sections;
        try {
            savedSections = getStore().getSections(mVideoId);
            sections = createSectionOptions(savedSections);
        } catch (IOException | JSONException error) {
            Log.e(TAG, "Failed to read video sections", error);
            MessageHelpers.showLongMessage(getContext(), error.getMessage());
            return;
        }

        if (sections.isEmpty()) {
            dialog.appendSingleButton(UiOptionItem.from(getContext().getString(R.string.video_sections_no_saved_sections)));
        } else {
            dialog.appendRadioCategory(getContext().getString(R.string.video_sections_category), sections);
            dialog.appendSingleButton(UiOptionItem.from(
                    getContext().getString(R.string.video_sections_delete),
                    option -> showDeleteSectionDialog(savedSections)));
        }

        dialog.appendSingleButton(UiOptionItem.from(
                getContext().getString(R.string.video_sections_set_a),
                option -> setPointA()));

        String setPointBTitle = getContext().getString(R.string.video_sections_set_b);
        if (mPendingStartMs >= 0) {
            setPointBTitle += " (" + ServiceHelper.millisToTimeText(mPendingStartMs) + ")";
        }
        dialog.appendSingleButton(UiOptionItem.from(setPointBTitle, option -> setPointB()));
        dialog.appendSingleButton(UiOptionItem.from(
                getContext().getString(R.string.video_sections_stop_loop),
                option -> {
                    stopLoop();
                    MessageHelpers.showMessage(getContext(), R.string.video_sections_loop_stopped);
                }));
        dialog.appendSingleButton(UiOptionItem.from(
                getContext().getString(R.string.video_sections_hide_controls),
                option -> {
                    mHideSectionsDialog = true;
                    dialog.closeDialog();
                    if (getPlayer() != null) {
                        getPlayer().showOverlay(false);
                    }
                }));
        dialog.appendSingleButton(UiOptionItem.from(
                getContext().getString(R.string.video_sections_close_controls),
                option -> {
                    stopLoop();
                    dialog.closeDialog();
                }));
        dialog.showDialog(getContext().getString(R.string.video_sections_title), this::onSectionsDialogClosed);
    }

    private List<OptionItem> createSectionOptions(List<Section> savedSections) {
        List<OptionItem> options = new ArrayList<>();
        for (int i = 0; i < savedSections.size(); i++) {
            Section section = savedSections.get(i);
            String title = getSectionTitle(i, section);
            boolean isActive = mActiveSection != null
                    && mActiveSection.startMs == section.startMs
                    && mActiveSection.endMs == section.endMs;
            options.add(UiOptionItem.from(title, option -> startLoop(section), isActive));
        }
        return options;
    }

    private void showDeleteSectionDialog(List<Section> savedSections) {
        AppDialogPresenter dialog = getAppDialogPresenter();
        List<OptionItem> options = new ArrayList<>();
        for (int i = 0; i < savedSections.size(); i++) {
            int sectionIndex = i;
            String sectionTitle = getSectionTitle(i, savedSections.get(i));
            options.add(UiOptionItem.from(sectionTitle, option -> AppDialogUtil.showConfirmationDialog(
                    getContext(),
                    getContext().getString(R.string.video_sections_delete_confirm, sectionTitle),
                    () -> deleteSection(sectionIndex))));
        }

        dialog.appendStringsCategory(getContext().getString(R.string.video_sections_delete), options);
        dialog.showDialog(getContext().getString(R.string.video_sections_delete));
    }

    private String getSectionTitle(int index, Section section) {
        return getContext().getString(
                R.string.video_sections_loop,
                index + 1,
                ServiceHelper.millisToTimeText(section.startMs),
                ServiceHelper.millisToTimeText(section.endMs));
    }

    private void deleteSection(int sectionIndex) {
        try {
            if (!getStore().removeSection(mVideoId, sectionIndex)) {
                MessageHelpers.showMessage(getContext(), R.string.video_sections_delete_missing);
                return;
            }

            stopLoop();
            GDriveBackupWorker.requestBackup(getContext());
            MessageHelpers.showMessage(getContext(), R.string.video_sections_delete_success);
            getAppDialogPresenter().closeDialog();
        } catch (IOException | JSONException error) {
            Log.e(TAG, "Failed to delete video section", error);
            MessageHelpers.showLongMessage(getContext(), error.getMessage());
        }
    }

    private void setPointA() {
        long positionMs = getCurrentPosition();
        if (positionMs < 0) {
            MessageHelpers.showMessage(getContext(), R.string.video_sections_unavailable);
            return;
        }

        mPendingStartMs = positionMs;
        MessageHelpers.showMessage(getContext(), getContext().getString(
                R.string.video_sections_point_a_set,
                ServiceHelper.millisToTimeText(positionMs)));
    }

    private void setPointB() {
        if (mPendingStartMs < 0) {
            MessageHelpers.showMessage(getContext(), R.string.video_sections_set_a_first);
            return;
        }

        long endMs = getCurrentPosition();
        if (endMs < 0) {
            MessageHelpers.showMessage(getContext(), R.string.video_sections_unavailable);
            return;
        }
        if (endMs <= mPendingStartMs) {
            MessageHelpers.showMessage(getContext(), R.string.video_sections_b_after_a);
            return;
        }

        try {
            getStore().addSection(mVideoId, mPendingStartMs, endMs);
            mPendingStartMs = -1;
            MessageHelpers.showMessage(getContext(), R.string.video_sections_saved);
            GDriveBackupWorker.requestBackup(getContext());
        } catch (IOException | JSONException error) {
            Log.e(TAG, "Failed to save video section", error);
            MessageHelpers.showLongMessage(getContext(), error.getMessage());
        }
    }

    private long getCurrentPosition() {
        PlaybackView player = getPlayer();
        return player != null && player.isEngineInitialized() && player.containsMedia()
                ? player.getPositionMs() : -1;
    }

    private void startLoop(Section section) {
        if (getPlayer() == null || !getPlayer().isEngineInitialized() || !getPlayer().containsMedia()) {
            MessageHelpers.showMessage(getContext(), R.string.video_sections_unavailable);
            return;
        }

        stopLoop();
        mActiveSection = section;
        getPlayer().setPositionMs(section.startMs);
        mHandler.postDelayed(mLoopCheck, LOOP_CHECK_INTERVAL_MS);
    }

    private void stopLoop() {
        mHandler.removeCallbacks(mLoopCheck);
        mActiveSection = null;
    }

    private void onSectionsDialogClosed() {
        if (!mHideSectionsDialog) {
            stopLoop();
        }
        mHideSectionsDialog = false;
    }

    private void checkLoop() {
        Section section = mActiveSection;
        if (section == null) {
            return;
        }

        PlaybackView player = getPlayer();
        if (player != null && player.isEngineInitialized() && player.containsMedia()
                && player.getPositionMs() >= section.endMs) {
            player.setPositionMs(section.startMs);
        }

        mHandler.postDelayed(mLoopCheck, LOOP_CHECK_INTERVAL_MS);
    }

    private VideoSectionsStore getStore() {
        if (mStore == null) {
            mStore = new VideoSectionsStore(getContext().getFilesDir());
        }
        return mStore;
    }
}

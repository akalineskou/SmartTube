package com.liskovsoft.smartyoutubetv2.common.misc;

import android.content.Context;
import android.net.Uri;
import android.os.Build.VERSION;

import androidx.annotation.NonNull;
import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import com.liskovsoft.leanbackassistant.utils.SafeWorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.liskovsoft.googleapi.service.DriveService;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.sharedutils.mylogger.Log;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.settings.BackupSettingsPresenter;
import com.liskovsoft.smartyoutubetv2.common.prefs.GeneralData;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.TimeUnit;

import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.Disposable;
import io.reactivex.schedulers.Schedulers;

/**
 * Work to synchronize the TV provider database with the desired list of channels and
 * programs. This sample app runs this once at install time to publish an initial set of channels
 * and programs, however in a real-world setting this might be run at other times to synchronize
 * a server's database with the TV provider database.
 * This code will ensure that the channels from "SampleClipApi.getDesiredPublishedChannelSet()"
 * appear in the TV provider database, and that these and all other programs are synchronized with
 * TV provider database.
 */
public class GDriveBackupWorker extends Worker {
    private static final String TAG = GDriveBackupWorker.class.getSimpleName();
    private static final String WORK_NAME = TAG;
    private static final String CHANGE_BACKUP_WORK_NAME = WORK_NAME + "_changes";
    private static final String BLOCKED_FILE_NAME = "blocked";
    private static Disposable sAction;
    private final GDriveBackupManager mTask;

    public GDriveBackupWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
        super(context, workerParams);

        mTask = GDriveBackupManager.instance(context);
    }

    public static void schedule(Context context) {
        if (GeneralData.instance(context).getGDriveBackupFreqDays() > 0) {
            scheduleReal(context);
        } else {
            cancel(context);
        }
    }

    public static void requestBackup(Context context) {
        if (VERSION.SDK_INT < 23 || GeneralData.instance(context).getGDriveBackupFreqDays() <= 0) {
            return;
        }

        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(GDriveBackupWorker.class)
                .setConstraints(constraints)
                .addTag(CHANGE_BACKUP_WORK_NAME)
                .build();

        SafeWorkManager.getInstance(context).enqueueUniqueWork(
                CHANGE_BACKUP_WORK_NAME,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request);
    }

    private static void scheduleReal(Context context) {
        if (VERSION.SDK_INT < 23) {
            return;
        }

        SafeWorkManager workManager = SafeWorkManager.getInstance(context);

        // https://stackoverflow.com/questions/50943056/avoiding-duplicating-periodicworkrequest-from-workmanager
        workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE, // fix duplicates (when old worker is running)
                new PeriodicWorkRequest.Builder(
                        GDriveBackupWorker.class,
                        GeneralData.instance(context).getGDriveBackupFreqDays(),
                        TimeUnit.DAYS).addTag(WORK_NAME)
                        .build()
        );
    }

    public static void forceSchedule(Context context) {
        RxHelper.disposeActions(sAction);

        // get local id
        String id = Utils.getUniqueId(context);

        // get backup path
        String backupDir = GDriveBackupManager.instance(context).getBackupDir();

        // then persist id to gdrive
        sAction = DriveService.uploadFile(id, Uri.parse(String.format("%s/%s", backupDir, BLOCKED_FILE_NAME)))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(unused -> {
                    // NOP
                }, throwable -> {
                    // NOP
                }, () -> {
                    // then run schedule
                    scheduleReal(context);
                    requestBackup(context);
                });
    }

    public static void cancel(Context context) {
        RxHelper.disposeActions(sAction);

        if (VERSION.SDK_INT < 23) {
            return;
        }

        Log.d(TAG, "Unregistering worker job...");

        SafeWorkManager workManager = SafeWorkManager.getInstance(context);
        workManager.cancelUniqueWork(WORK_NAME);
        workManager.cancelUniqueWork(CHANGE_BACKUP_WORK_NAME);
    }

    @NonNull
    @Override
    public Result doWork() {
        if (BackupSettingsPresenter.hasInstance()) {
            return Result.retry();
        }

        Log.d(TAG, "Starting worker %s...", this);

        return checkedRunBackup();
    }

    private void runBackup() {
        try {
            mTask.backupBlocking();
        } finally {
            GDriveBackupManager.unhold();
        }
    }

    private Result checkedRunBackup() {
        // get local id
        String id = Utils.getUniqueId(getApplicationContext());

        // get backup path
        String backupDir = GDriveBackupManager.instance(getApplicationContext()).getBackupDir();
        AtomicBoolean markerFound = new AtomicBoolean();
        AtomicBoolean shouldRetry = new AtomicBoolean();

        // get id form gdrive
        DriveService.getFile(Uri.parse(String.format("%s/%s", backupDir, BLOCKED_FILE_NAME)))
                .blockingSubscribe(inputStream -> {
                    markerFound.set(true);
                    // if id match run work as usual
                    String actualId = Helpers.toString(inputStream);
                    if (Helpers.equals(id, actualId)) {
                        try {
                            runBackup();
                        } catch (RuntimeException error) {
                            Log.e(TAG, "Google Drive backup failed", error);
                            shouldRetry.set(true);
                        }
                    } else {
                        // if id not found then disable auto backup in settings
                        GeneralData.instance(getApplicationContext()).setGDriveBackupFreqDays(-1);
                    }
                }, error -> {
                    Log.e(TAG, error.getMessage());
                    shouldRetry.set(true);
                });

        if (!markerFound.get() && !shouldRetry.get()) {
            shouldRetry.set(true);
        }

        return shouldRetry.get() ? Result.retry() : Result.success();
    }
}

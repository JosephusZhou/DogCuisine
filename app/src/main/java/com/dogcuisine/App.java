package com.dogcuisine;

import android.app.Activity;
import android.app.Application;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.MediaStore;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dogcuisine.data.AppDatabase;
import com.dogcuisine.data.CategoryDao;
import com.dogcuisine.data.CategoryEntity;
import com.dogcuisine.data.RecipeEntity;
import com.dogcuisine.data.StepItem;
import com.dogcuisine.data.UserProfileEntity;
import com.dogcuisine.sync.WebDavSyncConfig;
import com.dogcuisine.sync.WebDavSyncManager;
import com.dogcuisine.ui.BackupRestoreActivity;
import com.dogcuisine.ui.WebDavSyncActivity;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.lang.reflect.Type;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class App extends Application {

    private static App instance;
    private volatile AppDatabase database;
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService autoSyncExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService autoBackupExecutor = Executors.newSingleThreadExecutor();
    private final ReentrantLock transferLock = new ReentrantLock();
    private final Object autoBackupMetaLock = new Object();
    private final AtomicBoolean regularAutoSyncRunning = new AtomicBoolean(false);
    private final AtomicBoolean coldStartSyncRunning = new AtomicBoolean(false);
    private final AtomicBoolean autoSyncRequested = new AtomicBoolean(false);
    private final AtomicBoolean coldStartCancelled = new AtomicBoolean(false);
    private final AtomicBoolean autoBackupInProgress = new AtomicBoolean(false);
    private final AutoBackupPolicy.ForegroundTransitionTracker foregroundTransitionTracker =
            new AutoBackupPolicy.ForegroundTransitionTracker();
    private volatile ExecutorService activeColdStartPool = null;

    private static final int COLD_START_CONNECT_TIMEOUT_MS = 8000;
    private static final int COLD_START_READ_TIMEOUT_MS = 20000;

    private static final String PREF_AUTO_BACKUP = "auto_backup";
    private static final String KEY_LAST_AUTO_BACKUP_TIME = "last_auto_backup_time";
    private static final String KEY_DATA_CHANGE_VERSION = "data_change_version";
    private static final String KEY_LAST_BACKED_UP_VERSION = "last_backed_up_version";
    private static final String AUTO_BACKUP_PREFIX = "dogcuisine_autobackup_";
    private static final long AUTO_BACKUP_INTERVAL_MS = 24 * 60 * 60 * 1000L; // 1 day
    private static final int AUTO_BACKUP_KEEP_COUNT = 3;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        database = AppDatabase.getInstance(this);
        registerForegroundAutoBackupCallback();

        // 确保数据库文件创建，并在首次运行时填充示例数据（仅当表为空）
        ioExecutor.execute(() -> {
            database.getOpenHelper().getWritableDatabase();
            CategoryDao categoryDao = database.categoryDao();
            Long defaultCategoryId = ensureDefaultCategories(categoryDao);
            ensureUserProfile(database);

            long count = database.recipeDao().count();
            if (count == 0) {
                long now = System.currentTimeMillis();
                List<RecipeEntity> seeds = Arrays.asList(
                        new RecipeEntity(
                                null,
                                getString(R.string.sample_recipe_1_name),
                                now,
                                now,
                                getString(R.string.sample_recipe_1_desc),
                                null,
                                "[]",
                                "",
                                defaultCategoryId,
                                0,
                                0
                        ),
                        new RecipeEntity(
                                null,
                                getString(R.string.sample_recipe_2_name),
                                now,
                                now,
                                getString(R.string.sample_recipe_2_desc),
                                null,
                                "[]",
                                "",
                                defaultCategoryId,
                                0,
                                0
                        ),
                        new RecipeEntity(
                                null,
                                getString(R.string.sample_recipe_3_name),
                                now,
                                now,
                                getString(R.string.sample_recipe_3_desc),
                                null,
                                "[]",
                                "",
                                defaultCategoryId,
                                0,
                                0
                        )
                );
                database.recipeDao().insertAll(seeds);
            }
            
            // 执行图片清理操作
            cleanupUnusedImages();

            // 冷启动升级既有 WebDAV 配置 URL（去除 query/fragment/尾斜杠及末尾 DogCuisine）
            WebDavSyncConfig.migrateUrlsIfNeeded(this);

            // 冷启动先在 autoBackupExecutor 上执行自动本地备份，再触发冷启动 WebDAV 补传：
            // 既不阻塞 ioExecutor 首页加载，也避免两个冷启动任务并发抢锁。
            scheduleAutoBackup(this::requestColdStartWebDavSyncIfConfigured);

            // 在冷启动编排提交后再开放前台切回触发，避免极短时间窗口内重复占位
            foregroundTransitionTracker.markStartupInitCompleted();
        });
    }

    private void registerForegroundAutoBackupCallback() {
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {
            }

            @Override
            public void onActivityStarted(@NonNull Activity activity) {
                if (foregroundTransitionTracker.onActivityStarted(SystemClock.elapsedRealtime())) {
                    // 备份恢复页（如从系统文件选择器选完 zip 返回）和 WebDAV 同步页切回时不触发自动备份，
                    // 避免与用户手动恢复/同步争抢 transferLock 或在覆盖旧数据前多打废包顶掉历史备份
                    if (activity instanceof BackupRestoreActivity
                            || activity instanceof WebDavSyncActivity) {
                        return;
                    }
                    triggerAutoBackupIfNeeded();
                }
            }

            @Override
            public void onActivityResumed(@NonNull Activity activity) {
            }

            @Override
            public void onActivityPaused(@NonNull Activity activity) {
            }

            @Override
            public void onActivityStopped(@NonNull Activity activity) {
                foregroundTransitionTracker.onActivityStopped(
                        activity.isChangingConfigurations(),
                        SystemClock.elapsedRealtime()
                );
            }

            @Override
            public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) {
            }

            @Override
            public void onActivityDestroyed(@NonNull Activity activity) {
            }
        });
    }

    @Nullable
    private Long ensureDefaultCategories(@NonNull CategoryDao categoryDao) {
        try {
            long categoryCount = categoryDao.count();
            if (categoryCount == 0) {
                List<CategoryEntity> defaults = Arrays.asList(
                        new CategoryEntity(null, getString(R.string.category_default), 0),
                        new CategoryEntity(null, getString(R.string.category_staple), 1),
                        new CategoryEntity(null, getString(R.string.category_snack), 2)
                );
                List<Long> ids = categoryDao.insertAll(defaults);
                if (ids != null && !ids.isEmpty()) {
                    return ids.get(0);
                }
            } else {
                List<CategoryEntity> categories = categoryDao.getAll();
                if (categories != null && !categories.isEmpty()) {
                    return categories.get(0).getId();
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }
    
    /**
     * 清理App私有目录中不在数据库中的图片
     */
    private void cleanupUnusedImages() {
        try {
            // 1. 获取数据库中所有图片路径
            Set<String> databaseImagePaths = new HashSet<>();
            List<RecipeEntity> recipes = database.recipeDao().getAll();
            Gson gson = new Gson();
            Type stepListType = new TypeToken<List<StepItem>>() {}.getType();
            
            for (RecipeEntity recipe : recipes) {
                // 添加封面图片路径
                if (recipe.getCoverImagePath() != null && !recipe.getCoverImagePath().isEmpty()) {
                    databaseImagePaths.add(recipe.getCoverImagePath());
                }
                
                // 添加步骤图片路径
                String stepsJson = recipe.getStepsJson();
                if (stepsJson != null && !stepsJson.isEmpty()) {
                    try {
                        List<StepItem> steps = gson.fromJson(stepsJson, stepListType);
                        if (steps != null) {
                            for (StepItem step : steps) {
                                List<String> stepImagePaths = step.getImagePaths();
                                if (stepImagePaths != null) {
                                    databaseImagePaths.addAll(stepImagePaths);
                                }
                            }
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }

                // 添加食材图片路径
                String ingredientJson = recipe.getIngredientJson();
                if (ingredientJson != null && !ingredientJson.isEmpty()) {
                    try {
                        StepItem ingredient = gson.fromJson(ingredientJson, StepItem.class);
                        if (ingredient != null && ingredient.getImagePaths() != null) {
                            databaseImagePaths.addAll(ingredient.getImagePaths());
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }
            }
            
            // 2. 扫描App私有目录中的图片
            File imagesDir = new File(getFilesDir(), "images");
            if (!imagesDir.exists() || !imagesDir.isDirectory()) {
                return; // 目录不存在，无需清理
            }
            
            File[] imageFiles = imagesDir.listFiles();
            if (imageFiles == null) {
                return; // 目录为空，无需清理
            }
            
            // 3. 比对并删除不在数据库中的图片
            int deletedCount = 0;
            for (File imageFile : imageFiles) {
                if (imageFile.isFile()) {
                    String imagePath = imageFile.getAbsolutePath();
                    if (!databaseImagePaths.contains(imagePath)) {
                        if (imageFile.delete()) {
                            deletedCount++;
                        }
                    }
                }
            }
            
            if (deletedCount > 0) {
                // 可以选择在这里添加日志，记录删除的图片数量
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void ensureUserProfile(@NonNull AppDatabase database) {
        try {
            if (database.userProfileDao().count() == 0) {
                database.userProfileDao().insert(new UserProfileEntity(0, null));
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @NonNull
    public static App getInstance() {
        return instance;
    }

    @NonNull
    public AppDatabase getDatabase() {
        return database;
    }

    public synchronized void reloadDatabase() {
        database = AppDatabase.resetInstance(this);
    }

    public void requestAutoWebDavUploadIfConfigured() {
        markLocalDataChanged();
        List<WebDavSyncConfig> currentConfigs = WebDavSyncConfig.loadAll(this);
        if (currentConfigs.isEmpty()) {
            return;
        }
        WebDavSyncConfig.markAllAccountsPending(this, currentConfigs);
        autoSyncRequested.set(true);
        autoSyncExecutor.execute(() -> {
            if (regularAutoSyncRunning.get()) {
                return;
            }
            transferLock.lock();
            regularAutoSyncRunning.set(true);
            try {
                while (autoSyncRequested.getAndSet(false)) {
                    Set<String> pendingIds = WebDavSyncConfig.getPendingAccountIds(this);
                    if (pendingIds.isEmpty()) {
                        break;
                    }
                    List<WebDavSyncConfig> configs = filterConfigsByIds(
                            WebDavSyncConfig.loadAll(this), pendingIds);
                    if (configs.isEmpty()) {
                        WebDavSyncConfig.clearPendingAccounts(this);
                        break;
                    }
                    uploadPendingParallel(configs, false);
                }
            } finally {
                regularAutoSyncRunning.set(false);
                transferLock.unlock();
            }
        });
    }

    /**
     * 冷启动补传：仅当待同步账本非空时，对未完成的账号使用短超时补传；账本为空则直接跳过，
     * 避免新装/重装设备将示例库误覆盖到远端。
     */
    private void requestColdStartWebDavSyncIfConfigured() {
        Set<String> pendingIds = WebDavSyncConfig.getPendingAccountIds(this);
        if (pendingIds.isEmpty()) {
            return;
        }
        if (WebDavSyncConfig.loadAll(this).isEmpty()) {
            WebDavSyncConfig.clearPendingAccounts(this);
            return;
        }
        autoSyncExecutor.execute(() -> {
            coldStartCancelled.set(false);
            transferLock.lock();
            coldStartSyncRunning.set(true);
            try {
                Set<String> currentPending = WebDavSyncConfig.getPendingAccountIds(this);
                if (!currentPending.isEmpty() && !coldStartCancelled.get()) {
                    List<WebDavSyncConfig> targets = filterConfigsByIds(
                            WebDavSyncConfig.loadAll(this), currentPending);
                    if (targets.isEmpty()) {
                        WebDavSyncConfig.clearPendingAccounts(this);
                    } else {
                        uploadPendingParallel(targets, true);
                    }
                }
            } finally {
                coldStartSyncRunning.set(false);
                transferLock.unlock();
            }
        });
    }

    @NonNull
    private List<WebDavSyncConfig> filterConfigsByIds(@NonNull List<WebDavSyncConfig> allConfigs,
                                                      @NonNull Set<String> ids) {
        List<WebDavSyncConfig> matched = new ArrayList<>();
        for (WebDavSyncConfig config : allConfigs) {
            if (ids.contains(config.id)) {
                matched.add(config);
            }
        }
        return matched;
    }

    private void uploadPendingParallel(@NonNull List<WebDavSyncConfig> configs, boolean isColdStart) {
        if (configs.isEmpty()) {
            return;
        }
        WebDavSyncManager snapshotManager = isColdStart
                ? new WebDavSyncManager(this, COLD_START_CONNECT_TIMEOUT_MS, COLD_START_READ_TIMEOUT_MS, coldStartCancelled)
                : new WebDavSyncManager(this);

        try (WebDavSyncManager.LocalSnapshot snapshot = snapshotManager.prepareLocalSnapshot()) {
            CountDownLatch latch = new CountDownLatch(configs.size());
            ExecutorService pool = Executors.newFixedThreadPool(configs.size());
            if (isColdStart) {
                activeColdStartPool = pool;
            }
            try {
                for (WebDavSyncConfig config : configs) {
                    pool.execute(() -> {
                        try {
                            if (isColdStart && coldStartCancelled.get()) {
                                return;
                            }
                            WebDavSyncManager manager = isColdStart
                                    ? new WebDavSyncManager(this, COLD_START_CONNECT_TIMEOUT_MS, COLD_START_READ_TIMEOUT_MS, coldStartCancelled)
                                    : new WebDavSyncManager(this);
                            manager.upload(config.url, config.user, config.pass, snapshot);
                            WebDavSyncConfig.removePendingAccount(this, config.id);
                        } catch (Exception e) {
                            e.printStackTrace();
                        } finally {
                            latch.countDown();
                        }
                    });
                }
                awaitAndShutdown(pool, latch);
            } finally {
                if (isColdStart && activeColdStartPool == pool) {
                    activeColdStartPool = null;
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void awaitAndShutdown(@NonNull ExecutorService pool, @NonNull CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            pool.shutdown();
        }
    }

    public boolean isAutoWebDavUploading() {
        return regularAutoSyncRunning.get();
    }

    /**
     * 为手动上传/恢复/校验或本地备份/恢复获取原子互斥锁；
     * 若当前仅冷启动补传在运行且允许中止（cancelColdStart=true），会立即通知中止并等待其释放锁。
     * 若常规后台自动上传正在运行，直接返回 false，不阻塞用户。
     */
    public boolean acquireUserTransferLock(boolean cancelColdStart) {
        if (regularAutoSyncRunning.get()) {
            return false;
        }
        if (cancelColdStart && coldStartSyncRunning.get()) {
            coldStartCancelled.set(true);
            ExecutorService pool = activeColdStartPool;
            if (pool != null) {
                pool.shutdownNow();
            }
        }
        while (true) {
            if (transferLock.tryLock()) {
                if (regularAutoSyncRunning.get()) {
                    transferLock.unlock();
                    return false;
                }
                return true;
            }
            if (regularAutoSyncRunning.get()) {
                return false;
            }
            if (cancelColdStart && coldStartSyncRunning.get()) {
                coldStartCancelled.set(true);
                ExecutorService pool = activeColdStartPool;
                if (pool != null) {
                    pool.shutdownNow();
                }
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
    }

    public void releaseUserTransferLock() {
        if (transferLock.isHeldByCurrentThread()) {
            transferLock.unlock();
        }
    }

    public void clearPendingSyncStateOnRestore() {
        autoSyncRequested.set(false);
        WebDavSyncConfig.clearPendingAccounts(this);
        markLocalDataChanged();
    }

    /**
     * 记录本地数据发生过有效变更（编辑菜谱/分类/收藏/评分，或本地/WebDAV 恢复），
     * 递增与系统时钟无关的单调版本号，供自动本地备份判断是否需要生成新副本。线程安全，可从任意线程调用。
     */
    public void markLocalDataChanged() {
        synchronized (autoBackupMetaLock) {
            SharedPreferences prefs = getSharedPreferences(PREF_AUTO_BACKUP, MODE_PRIVATE);
            long currentVersion = prefs.getLong(KEY_DATA_CHANGE_VERSION, 0L);
            long nextVersion = AutoBackupPolicy.nextChangeVersion(currentVersion);
            prefs.edit().putLong(KEY_DATA_CHANGE_VERSION, nextVersion).apply();
        }
    }

    public ExecutorService ioExecutor() {
        return ioExecutor;
    }

    // ==================== 自动本地备份 ====================

    private boolean shouldRunAutoBackupNow() {
        synchronized (autoBackupMetaLock) {
            SharedPreferences prefs = getSharedPreferences(PREF_AUTO_BACKUP, MODE_PRIVATE);
            long lastBackupTime = prefs.getLong(KEY_LAST_AUTO_BACKUP_TIME, 0L);
            long dataChangeVersion = prefs.getLong(KEY_DATA_CHANGE_VERSION, 0L);
            long lastBackedUpVersion = prefs.getLong(KEY_LAST_BACKED_UP_VERSION, 0L);
            return AutoBackupPolicy.shouldRunAutoBackup(
                    System.currentTimeMillis(),
                    lastBackupTime,
                    dataChangeVersion,
                    lastBackedUpVersion,
                    AUTO_BACKUP_INTERVAL_MS
            );
        }
    }

    /**
     * 检查是否需要自动备份，如果需要则在 autoBackupExecutor 上异步执行
     */
    private void triggerAutoBackupIfNeeded() {
        scheduleAutoBackup(null);
    }

    /**
     * 在 autoBackupExecutor 上调度自动本地备份；无论是否执行或成功，最终都会执行 onFinished（若有）。
     */
    private void scheduleAutoBackup(@Nullable Runnable onFinished) {
        if (!shouldRunAutoBackupNow()) {
            if (onFinished != null) {
                onFinished.run();
            }
            return;
        }
        if (!autoBackupInProgress.compareAndSet(false, true)) {
            if (onFinished != null) {
                onFinished.run();
            }
            return;
        }
        try {
            autoBackupExecutor.execute(() -> {
                try {
                    if (transferLock.tryLock()) {
                        try {
                            if (shouldRunAutoBackupNow()) {
                                performAutoBackup();
                                cleanupOldAutoBackups();
                            }
                        } catch (Exception e) {
                            e.printStackTrace();
                        } finally {
                            transferLock.unlock();
                        }
                    }
                } finally {
                    autoBackupInProgress.set(false);
                    if (onFinished != null) {
                        onFinished.run();
                    }
                }
            });
        } catch (RuntimeException e) {
            autoBackupInProgress.set(false);
            if (onFinished != null) {
                onFinished.run();
            }
            throw e;
        }
    }

    /**
     * 执行自动备份：在 WAL checkpoint 前拍下当前数据变更版本号与快照时间，
     * 将数据库文件和图片打包为 zip 写入公共下载目录，成功后一并记录备份时间与已覆盖版本号。
     */
    private void performAutoBackup() throws Exception {
        long backupSnapshotTime = System.currentTimeMillis();
        long snapshotVersion;
        synchronized (autoBackupMetaLock) {
            snapshotVersion = getSharedPreferences(PREF_AUTO_BACKUP, MODE_PRIVATE)
                    .getLong(KEY_DATA_CHANGE_VERSION, 0L);
        }

        String ts = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.CHINA)
                .format(new Date(backupSnapshotTime));
        String fileName = AUTO_BACKUP_PREFIX + ts + ".zip";

        File dbFile = getDatabasePath("dogcuisine.db");
        File imagesDir = new File(getFilesDir(), "images");

        // 将 WAL 内容刷入主数据库文件，不关闭数据库，避免并发访问风险
        // 注意：Android 的 execSQL 不支持 PRAGMA，必须用 query 方式执行
        getDatabase().getOpenHelper().getWritableDatabase()
                .query("PRAGMA wal_checkpoint(TRUNCATE)").close();

        ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
        values.put(MediaStore.Downloads.MIME_TYPE, "application/zip");
        values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
        values.put(MediaStore.Downloads.IS_PENDING, 1);

        Uri uri = getContentResolver().insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) {
            throw new IllegalStateException("Failed to create auto backup entry in Downloads");
        }

        try {
            try (java.io.OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out == null) {
                    throw new IllegalStateException("Failed to open output stream for auto backup");
                }
                try (ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(out))) {
                    if (dbFile.exists()) {
                        zipFileToStream(zos, dbFile, "db/dogcuisine.db");
                    }
                    if (imagesDir.exists()) {
                        zipDirToStream(zos, imagesDir, "images");
                    }
                }
            }

            // 标记写入完成
            ContentValues done = new ContentValues();
            done.put(MediaStore.Downloads.IS_PENDING, 0);
            getContentResolver().update(uri, done, null, null);
        } catch (Exception e) {
            // 备份失败时清理 MediaStore 中的残留条目
            getContentResolver().delete(uri, null, null);
            throw e;
        }

        // 记录快照时间与已覆盖的变更版本：打包期间发生的并发修改会递增到更大版本号，不会被本次备份误吞
        synchronized (autoBackupMetaLock) {
            getSharedPreferences(PREF_AUTO_BACKUP, MODE_PRIVATE)
                    .edit()
                    .putLong(KEY_LAST_AUTO_BACKUP_TIME, backupSnapshotTime)
                    .putLong(KEY_LAST_BACKED_UP_VERSION, snapshotVersion)
                    .apply();
        }
    }

    /**
     * 清理旧的自动备份文件，只保留最新的 AUTO_BACKUP_KEEP_COUNT 份。
     * 通过 MediaStore 查询以 AUTO_BACKUP_PREFIX 开头的 .zip 文件，
     * 不影响手动备份文件（手动备份使用 "dogcuisine_backup_" 前缀）。
     */
    private void cleanupOldAutoBackups() {
        try {
            String[] projection = {
                    MediaStore.Downloads._ID,
                    MediaStore.Downloads.DISPLAY_NAME
            };
            String selection = MediaStore.Downloads.DISPLAY_NAME + " LIKE ? AND "
                    + MediaStore.Downloads.DISPLAY_NAME + " LIKE ?";
            String[] selectionArgs = {AUTO_BACKUP_PREFIX + "%", "%.zip"};
            String sortOrder = MediaStore.Downloads.DISPLAY_NAME + " DESC";

            List<Uri> autoBackupUris = new ArrayList<>();
            List<String> autoBackupNames = new ArrayList<>();
            try (Cursor cursor = getContentResolver().query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    projection, selection, selectionArgs, sortOrder)) {
                if (cursor != null) {
                    int idCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID);
                    int nameCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME);
                    while (cursor.moveToNext()) {
                        long id = cursor.getLong(idCol);
                        autoBackupUris.add(ContentUris.withAppendedId(
                                MediaStore.Downloads.EXTERNAL_CONTENT_URI, id));
                        autoBackupNames.add(cursor.getString(nameCol));
                    }
                }
            }

            // 显式按文件名降序排序，确保最新备份在前
            Integer[] indices = new Integer[autoBackupNames.size()];
            for (int i = 0; i < indices.length; i++) indices[i] = i;
            Arrays.sort(indices, (a, b) -> autoBackupNames.get(b).compareTo(autoBackupNames.get(a)));

            List<Uri> sorted = new ArrayList<>(autoBackupUris.size());
            for (int idx : indices) {
                sorted.add(autoBackupUris.get(idx));
            }

            // 前 KEEP_COUNT 个保留，其余删除
            if (sorted.size() > AUTO_BACKUP_KEEP_COUNT) {
                for (int i = AUTO_BACKUP_KEEP_COUNT; i < sorted.size(); i++) {
                    getContentResolver().delete(sorted.get(i), null, null);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void zipFileToStream(ZipOutputStream zos, File file, String entryName) throws Exception {
        zos.putNextEntry(new ZipEntry(entryName));
        try (BufferedInputStream bis = new BufferedInputStream(new FileInputStream(file))) {
            byte[] buffer = new byte[4096];
            int len;
            while ((len = bis.read(buffer)) != -1) {
                zos.write(buffer, 0, len);
            }
        }
        zos.closeEntry();
    }

    private void zipDirToStream(ZipOutputStream zos, File dir, String baseName) throws Exception {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File file : files) {
            String entryName = baseName + "/" + file.getName();
            if (file.isDirectory()) {
                zipDirToStream(zos, file, entryName);
            } else {
                zipFileToStream(zos, file, entryName);
            }
        }
    }
}

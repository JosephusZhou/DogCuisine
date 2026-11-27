package com.dogcuisine;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AutoBackupPolicyTest {

    private static final long ONE_DAY_MS = 24 * 60 * 60 * 1000L;

    @Test
    public void firstBackupAlwaysRunsWhenNeverBackedUp() {
        long now = 1_700_000_000_000L;
        assertTrue(AutoBackupPolicy.shouldRunAutoBackup(now, 0L, 0L, 0L, ONE_DAY_MS));
        assertTrue(AutoBackupPolicy.shouldRunAutoBackup(now, 0L, 3L, 0L, ONE_DAY_MS));
    }

    @Test
    public void skipsWhenIntervalNotReachedEvenIfDataChanged() {
        long lastBackup = 1_700_000_000_000L;
        long now = lastBackup + ONE_DAY_MS - 1L;
        assertFalse(AutoBackupPolicy.shouldRunAutoBackup(now, lastBackup, 2L, 1L, ONE_DAY_MS));
    }

    @Test
    public void skipsWhenIntervalReachedWithoutNewChanges() {
        long lastBackup = 1_700_000_000_000L;
        long now = lastBackup + ONE_DAY_MS;
        // 兼容老版本升级：已有 lastBackup，但尚无变更版本号（均为 0）
        assertFalse(AutoBackupPolicy.shouldRunAutoBackup(now, lastBackup, 0L, 0L, ONE_DAY_MS));
        // 变更版本号未高于已备份版本
        assertFalse(AutoBackupPolicy.shouldRunAutoBackup(now, lastBackup, 5L, 5L, ONE_DAY_MS));
        assertFalse(AutoBackupPolicy.shouldRunAutoBackup(now, lastBackup, 4L, 5L, ONE_DAY_MS));
    }

    @Test
    public void runsWhenIntervalReachedAndDataChanged() {
        long lastBackup = 1_700_000_000_000L;
        long now = lastBackup + ONE_DAY_MS;
        assertTrue(AutoBackupPolicy.shouldRunAutoBackup(now, lastBackup, 2L, 1L, ONE_DAY_MS));
    }

    @Test
    public void preservesConcurrentChangeDuringBackupSnapshot() {
        long snapshotStart = 1_700_000_000_000L;
        // 打包前版本号为 3
        long snapshotVersion = 3L;
        // 打包期间并发发生一次数据修改，版本号递增为 4
        long currentVersionAfterConcurrentWrite = AutoBackupPolicy.nextChangeVersion(snapshotVersion);
        // 打包成功后写回的是 snapshotVersion = 3
        long nextDay = snapshotStart + ONE_DAY_MS;
        assertTrue(AutoBackupPolicy.shouldRunAutoBackup(
                nextDay, snapshotStart, currentVersionAfterConcurrentWrite, snapshotVersion, ONE_DAY_MS));
    }

    @Test
    public void consumesChangeVersionRegardlessOfClockJumpBeforeBackup() {
        // 模拟变更发生在时钟曾超前或 NTP 往回调慢之前，版本号推进到 10
        long changeVersion = AutoBackupPolicy.nextChangeVersion(9L);
        // 正常时间（即便比变更时的异常墙上时钟早）完成一次自动备份并记录已备份版本号为 10
        long normalBackupTime = 1_700_000_000_000L;
        long backedUpVersion = changeVersion;
        // 次日未再修改数据：版本号已消费，不会再重复打包
        long nextDay = normalBackupTime + ONE_DAY_MS;
        assertFalse(AutoBackupPolicy.shouldRunAutoBackup(
                nextDay, normalBackupTime, changeVersion, backedUpVersion, ONE_DAY_MS));
    }

    @Test
    public void skipsWhenSystemClockMovesBackward() {
        long lastBackup = 1_700_000_000_000L;
        long clockRolledBackNow = lastBackup - 10_000L;
        assertFalse(AutoBackupPolicy.shouldRunAutoBackup(clockRolledBackNow, lastBackup, 2L, 1L, ONE_DAY_MS));
    }

    @Test
    public void nextChangeVersionIsMonotonicAndBounded() {
        assertEquals(1L, AutoBackupPolicy.nextChangeVersion(0L));
        assertEquals(2L, AutoBackupPolicy.nextChangeVersion(1L));
        assertEquals(1L, AutoBackupPolicy.nextChangeVersion(-5L));
        assertEquals(Long.MAX_VALUE, AutoBackupPolicy.nextChangeVersion(Long.MAX_VALUE));
    }

    @Test
    public void foregroundTrackerDoesNotTriggerOnColdStartRegardlessOfOrder() {
        // 时序 A：Activity.onStart 先于初始化完成
        AutoBackupPolicy.ForegroundTransitionTracker trackerA =
                new AutoBackupPolicy.ForegroundTransitionTracker();
        assertFalse(trackerA.onActivityStarted(1_000L));
        trackerA.markStartupInitCompleted();

        // 时序 B：初始化完成先于 Activity.onStart
        AutoBackupPolicy.ForegroundTransitionTracker trackerB =
                new AutoBackupPolicy.ForegroundTransitionTracker();
        trackerB.markStartupInitCompleted();
        assertFalse(trackerB.onActivityStarted(1_000L));
    }

    @Test
    public void foregroundTrackerIgnoresInAppNavigationAndQuickConfigChanges() {
        AutoBackupPolicy.ForegroundTransitionTracker tracker =
                new AutoBackupPolicy.ForegroundTransitionTracker();
        tracker.markStartupInitCompleted();

        // 冷启动进入首页
        assertFalse(tracker.onActivityStarted(1_000L));
        // 跳转到子页面（Main -> Detail）
        assertFalse(tracker.onActivityStarted(2_000L));
        tracker.onActivityStopped(false, 2_100L);
        // 返回首页（Detail -> Main）
        assertFalse(tracker.onActivityStarted(3_000L));
        tracker.onActivityStopped(false, 3_100L);

        // 瞬时旋转屏幕/主题切换配置变更（短窗口内重建）-> 不触发
        tracker.onActivityStopped(true, 4_000L);
        assertFalse(tracker.onActivityStarted(4_200L));
    }

    @Test
    public void foregroundTrackerTriggersAfterConfigChangeFollowedByLongBackground() {
        AutoBackupPolicy.ForegroundTransitionTracker tracker =
                new AutoBackupPolicy.ForegroundTransitionTracker();
        tracker.markStartupInitCompleted();

        // 冷启动进入首页
        assertFalse(tracker.onActivityStarted(1_000L));
        // 模拟横屏锁屏：系统触发配置变更 stop，但息屏后新 Activity 直到很久以后解锁才 start
        tracker.onActivityStopped(true, 5_000L);
        assertTrue(tracker.onActivityStarted(5_000L + AutoBackupPolicy.DEFAULT_CONFIG_CHANGE_WINDOW_MS));
    }

    @Test
    public void foregroundTrackerIgnoresNonZeroStopConfigChangeFlag() {
        AutoBackupPolicy.ForegroundTransitionTracker tracker =
                new AutoBackupPolicy.ForegroundTransitionTracker();
        tracker.markStartupInitCompleted();

        // 两个页面重叠可见（startedCount = 2）
        assertFalse(tracker.onActivityStarted(1_000L));
        assertFalse(tracker.onActivityStarted(1_100L));
        // 第一个页面因配置变更 stop（startedCount 降为 1，不应污染后台状态）
        tracker.onActivityStopped(true, 1_200L);
        // 第二个页面正常退后台（startedCount 降为 0）
        tracker.onActivityStopped(false, 1_300L);
        // 切回前台 -> 正常触发
        assertTrue(tracker.onActivityStarted(1_400L));
    }

    @Test
    public void foregroundTrackerTriggersOnlyAfterLeavingAndReturningToForeground() {
        AutoBackupPolicy.ForegroundTransitionTracker tracker =
                new AutoBackupPolicy.ForegroundTransitionTracker();
        tracker.markStartupInitCompleted();

        // 冷启动
        assertFalse(tracker.onActivityStarted(1_000L));
        // 切到桌面（进入后台）
        tracker.onActivityStopped(false, 2_000L);
        // 切回前台 -> 触发一次
        assertTrue(tracker.onActivityStarted(3_000L));
        // 处于前台再打开子页面 -> 不触发
        assertFalse(tracker.onActivityStarted(4_000L));
        tracker.onActivityStopped(false, 4_100L);
        // 再次退到后台再切回 -> 再触发一次
        tracker.onActivityStopped(false, 5_000L);
        assertTrue(tracker.onActivityStarted(6_000L));
    }

    @Test
    public void foregroundTrackerDoesNotTriggerBeforeStartupInitCompletes() {
        AutoBackupPolicy.ForegroundTransitionTracker tracker =
                new AutoBackupPolicy.ForegroundTransitionTracker();

        // 初始化未完成时经历一次前后台切换
        assertFalse(tracker.onActivityStarted(1_000L));
        tracker.onActivityStopped(false, 2_000L);
        assertFalse(tracker.onActivityStarted(3_000L));

        // 初始化完成后，下一次真正退后台再切回才会触发
        tracker.markStartupInitCompleted();
        tracker.onActivityStopped(false, 4_000L);
        assertTrue(tracker.onActivityStarted(5_000L));
    }
}

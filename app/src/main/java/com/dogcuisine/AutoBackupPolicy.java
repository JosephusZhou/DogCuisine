package com.dogcuisine;

/**
 * 自动本地备份的纯判定策略与前后台切换状态机。
 * 不依赖 Android 框架类，便于在 JVM 单元测试中直接验证各类边界条件。
 */
public final class AutoBackupPolicy {

    /**
     * 配置变更（旋转屏幕、深浅色切换等）正常重建的短窗口时长。
     * 若 {@code onActivityStopped(true)} 到下次 {@code onActivityStarted} 的间隔超过该窗口，
     * 说明配置变更伴随锁屏/退后台，仍按真正切回前台处理。
     */
    public static final long DEFAULT_CONFIG_CHANGE_WINDOW_MS = 2000L;

    private AutoBackupPolicy() {
    }

    /**
     * 判断当前是否需要执行自动本地备份。
     *
     * <ul>
     *   <li>首次从未自动备份过（{@code lastBackupTimeMs <= 0}）：允许执行首份兜底备份。</li>
     *   <li>已有备份记录时：必须同时满足距上次备份达到 {@code intervalMs}，且期间有更新的数据变更版本
     *       （{@code dataChangeVersion > lastBackedUpVersion}）。</li>
     *   <li>若设备时钟回拨（{@code nowMs < lastBackupTimeMs}），不触发备份。</li>
     * </ul>
     */
    public static boolean shouldRunAutoBackup(long nowMs,
                                              long lastBackupTimeMs,
                                              long dataChangeVersion,
                                              long lastBackedUpVersion,
                                              long intervalMs) {
        long safeInterval = Math.max(0L, intervalMs);
        if (lastBackupTimeMs <= 0L) {
            return true;
        }
        if (nowMs < lastBackupTimeMs) {
            return false;
        }
        if (nowMs - lastBackupTimeMs < safeInterval) {
            return false;
        }
        return dataChangeVersion > lastBackedUpVersion;
    }

    /**
     * 计算下一次数据变更的单调递增版本号，与系统墙上时钟完全解耦。
     */
    public static long nextChangeVersion(long currentVersion) {
        if (currentVersion < 0L) {
            return 1L;
        }
        if (currentVersion == Long.MAX_VALUE) {
            return Long.MAX_VALUE;
        }
        return currentVersion + 1L;
    }

    /**
     * 跟踪 Activity 可见计数，识别真正“从后台切回前台”的时机，
     * 同时过滤冷启动首屏与瞬时配置变更（旋转屏幕、主题切换等）。
     */
    public static final class ForegroundTransitionTracker {
        private final long configChangeWindowMs;
        private int startedCount = 0;
        private boolean changingConfigurations = false;
        private long configChangeStoppedAtMs = 0L;
        private boolean hasEnteredBackground = false;
        private boolean startupInitCompleted = false;

        public ForegroundTransitionTracker() {
            this(DEFAULT_CONFIG_CHANGE_WINDOW_MS);
        }

        public ForegroundTransitionTracker(long configChangeWindowMs) {
            this.configChangeWindowMs = Math.max(0L, configChangeWindowMs);
        }

        public synchronized void markStartupInitCompleted() {
            startupInitCompleted = true;
        }

        /**
         * 对应 {@code onActivityStarted}。
         *
         * @param elapsedRealtimeMs 单调递增时钟（如 {@code SystemClock.elapsedRealtime()}）
         * @return 仅当冷启动初始化已完成且本次属于从后台切回前台时返回 {@code true}
         */
        public synchronized boolean onActivityStarted(long elapsedRealtimeMs) {
            boolean enteredForeground = (startedCount == 0);
            startedCount++;
            if (!enteredForeground) {
                return false;
            }
            if (changingConfigurations) {
                long elapsedSinceStop = elapsedRealtimeMs - configChangeStoppedAtMs;
                changingConfigurations = false;
                configChangeStoppedAtMs = 0L;
                if (elapsedSinceStop >= configChangeWindowMs) {
                    return startupInitCompleted;
                }
                return false;
            }
            if (!hasEnteredBackground) {
                return false;
            }
            hasEnteredBackground = false;
            return startupInitCompleted;
        }

        /**
         * 对应 {@code onActivityStopped}。
         *
         * @param isChangingConfigurations {@code activity.isChangingConfigurations()}
         * @param elapsedRealtimeMs        单调递增时钟（如 {@code SystemClock.elapsedRealtime()}）
         */
        public synchronized void onActivityStopped(boolean isChangingConfigurations,
                                                   long elapsedRealtimeMs) {
            if (startedCount > 0) {
                startedCount--;
            }
            if (startedCount == 0) {
                if (isChangingConfigurations) {
                    changingConfigurations = true;
                    configChangeStoppedAtMs = elapsedRealtimeMs;
                    hasEnteredBackground = false;
                } else {
                    changingConfigurations = false;
                    configChangeStoppedAtMs = 0L;
                    hasEnteredBackground = true;
                }
            }
        }
    }
}

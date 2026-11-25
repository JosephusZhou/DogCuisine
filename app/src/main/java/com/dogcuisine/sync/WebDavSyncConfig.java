package com.dogcuisine.sync;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import okhttp3.HttpUrl;

public final class WebDavSyncConfig {

    public static final String PREF_SYNC = "webdav_sync";
    public static final String PREF_PENDING_SYNC = "webdav_pending_sync";
    public static final String KEY_URL = "url";
    public static final String KEY_USER = "user";
    public static final String KEY_PASS = "pass";
    public static final String KEY_ACCOUNTS = "accounts";
    public static final String KEY_SELECTED_ID = "selected_id";
    public static final String SYNC_DIR_NAME = "DogCuisine";
    private static final String KEY_URL_MIGRATED_V1 = "url_migrated_v1";
    private static final String KEY_PENDING_IDS = "pending_account_ids";

    private static final String MIGRATED_DEFAULT_NAME = "默认配置";
    private static final Type ACCOUNT_LIST_TYPE = new TypeToken<List<AccountDto>>() {}.getType();
    private static final Type STRING_LIST_TYPE = new TypeToken<List<String>>() {}.getType();
    private static final Gson GSON = new Gson();

    public final String id;
    public final String name;
    public final String url;
    public final String user;
    public final String pass;

    public WebDavSyncConfig(@NonNull String id, @Nullable String name,
                            @NonNull String url, @Nullable String user, @Nullable String pass) {
        this.id = safe(id);
        this.name = safe(name);
        this.url = safe(url);
        this.user = safe(user);
        this.pass = safe(pass);
    }

    /**
     * 检查 URL 是否内嵌了 user:pass@ 形式的鉴权信息。
     */
    public static boolean containsEmbeddedUserInfo(@Nullable String rawUrl) {
        String trimmed = safe(rawUrl);
        if (trimmed.isEmpty()) {
            return false;
        }
        HttpUrl parsed = HttpUrl.parse(trimmed);
        if (parsed == null) {
            return false;
        }
        return !parsed.encodedUsername().isEmpty() || !parsed.encodedPassword().isEmpty();
    }

    /**
     * 规范化 WebDAV 服务器地址：
     * - 校验 http/https 协议与非空主机名，拒绝内嵌 user:pass@ 的 URL，非法返回 null；
     * - 去除 query、fragment、多余斜杠与尾斜杠；
     * - 若末尾路径段为 DogCuisine（忽略大小写），则自动剥离（同步/恢复时统一自动拼接）。
     */
    @Nullable
    public static String normalizeServerUrl(@Nullable String rawUrl) {
        String trimmed = safe(rawUrl);
        if (trimmed.isEmpty()) {
            return null;
        }
        HttpUrl parsed = HttpUrl.parse(trimmed);
        if (parsed == null) {
            return null;
        }
        String scheme = parsed.scheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
            return null;
        }
        if (parsed.host().isEmpty()) {
            return null;
        }
        if (!parsed.encodedUsername().isEmpty() || !parsed.encodedPassword().isEmpty()) {
            return null;
        }

        List<String> segments = new ArrayList<>();
        for (String seg : parsed.encodedPathSegments()) {
            if (!seg.isEmpty()) {
                segments.add(seg);
            }
        }
        while (!segments.isEmpty() && SYNC_DIR_NAME.equalsIgnoreCase(segments.get(segments.size() - 1))) {
            segments.remove(segments.size() - 1);
        }

        HttpUrl.Builder builder = new HttpUrl.Builder()
                .scheme(scheme.toLowerCase(Locale.ROOT))
                .host(parsed.host())
                .port(parsed.port());
        for (String seg : segments) {
            builder.addEncodedPathSegment(seg);
        }
        String result = builder.build().toString();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    /**
     * 规范化服务器地址；若原地址无法解析则回退保留去空白后的原值，避免迁移时丢失配置。
     */
    @NonNull
    public static String normalizeServerUrlOrKeep(@Nullable String rawUrl) {
        String normalized = normalizeServerUrl(rawUrl);
        return normalized != null ? normalized : safe(rawUrl);
    }

    /**
     * 计算实际同步目录 URL：先规范化服务器地址，再统一追加 /DogCuisine。
     */
    @NonNull
    public static String resolveSyncDirUrl(@NonNull String serverUrl) {
        String normalized = normalizeServerUrl(serverUrl);
        if (normalized != null) {
            return normalized + "/" + SYNC_DIR_NAME;
        }
        String trimmed = safe(serverUrl);
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed + "/" + SYNC_DIR_NAME;
    }

    /**
     * 冷启动显式触发一次旧配置 URL 升级迁移（幂等、线程安全）。
     */
    public static synchronized void migrateUrlsIfNeeded(@NonNull Context context) {
        loadAll(context);
    }

    /**
     * 读取全部配置，按保存顺序返回；首次调用若存在旧单配置或未规范化的旧 URL 则自动迁移并持久化。
     */
    @NonNull
    public static synchronized List<WebDavSyncConfig> loadAll(@NonNull Context context) {
        return loadAll(prefs(context));
    }

    @NonNull
    static synchronized List<WebDavSyncConfig> loadAll(@NonNull SharedPreferences sp) {
        String accountsJson = sp.getString(KEY_ACCOUNTS, null);
        boolean hasAccountsKey = accountsJson != null && !accountsJson.trim().isEmpty();
        List<WebDavSyncConfig> configs = parse(accountsJson);
        if (!configs.isEmpty()) {
            if (!sp.getBoolean(KEY_URL_MIGRATED_V1, false)) {
                List<WebDavSyncConfig> normalizedList = new ArrayList<>(configs.size());
                boolean changed = false;
                for (WebDavSyncConfig config : configs) {
                    String normalizedUrl = normalizeServerUrlOrKeep(config.url);
                    if (!normalizedUrl.equals(config.url)) {
                        changed = true;
                        normalizedList.add(new WebDavSyncConfig(
                                config.id, config.name, normalizedUrl, config.user, config.pass));
                    } else {
                        normalizedList.add(config);
                    }
                }
                SharedPreferences.Editor editor = sp.edit()
                        .putBoolean(KEY_URL_MIGRATED_V1, true)
                        .remove(KEY_URL)
                        .remove(KEY_USER)
                        .remove(KEY_PASS);
                if (changed) {
                    editor.putString(KEY_ACCOUNTS, toJson(normalizedList));
                }
                editor.apply();
                return normalizedList;
            }
            return configs;
        }

        // 若已经进入多配置存储形态（例如用户已删空全部配置）或已完成迁移，不再回退读取旧单配置。
        if (hasAccountsKey || sp.getBoolean(KEY_URL_MIGRATED_V1, false)) {
            if (sp.contains(KEY_URL) || sp.contains(KEY_USER) || sp.contains(KEY_PASS)
                    || !sp.getBoolean(KEY_URL_MIGRATED_V1, false)) {
                sp.edit()
                        .putBoolean(KEY_URL_MIGRATED_V1, true)
                        .remove(KEY_URL)
                        .remove(KEY_USER)
                        .remove(KEY_PASS)
                        .apply();
            }
            return configs;
        }

        // 迁移旧的单配置：url/user/pass
        String oldUrl = safe(sp.getString(KEY_URL, ""));
        if (oldUrl.isEmpty()) {
            return configs;
        }
        String normalizedOldUrl = normalizeServerUrlOrKeep(oldUrl);
        WebDavSyncConfig migrated = new WebDavSyncConfig(
                UUID.randomUUID().toString(),
                migrateName(normalizedOldUrl),
                normalizedOldUrl,
                sp.getString(KEY_USER, ""),
                sp.getString(KEY_PASS, "")
        );
        configs = new ArrayList<>();
        configs.add(migrated);
        sp.edit()
                .putString(KEY_ACCOUNTS, toJson(configs))
                .putString(KEY_SELECTED_ID, migrated.id)
                .putBoolean(KEY_URL_MIGRATED_V1, true)
                .remove(KEY_URL)
                .remove(KEY_USER)
                .remove(KEY_PASS)
                .apply();
        return configs;
    }

    public static synchronized void saveAll(@NonNull Context context, @NonNull List<WebDavSyncConfig> configs) {
        prefs(context).edit()
                .putString(KEY_ACCOUNTS, toJson(configs))
                .apply();
    }

    /**
     * 追加一条配置并设为选中，返回新建配置。
     */
    @NonNull
    public static synchronized WebDavSyncConfig add(@NonNull Context context, @Nullable String name,
                                                    @NonNull String url, @Nullable String user, @Nullable String pass) {
        List<WebDavSyncConfig> configs = loadAll(context);
        WebDavSyncConfig created = new WebDavSyncConfig(
                UUID.randomUUID().toString(), name, normalizeServerUrlOrKeep(url), user, pass);
        configs.add(created);
        saveAllAndSelected(context, configs, created.id);
        return created;
    }

    public static synchronized void update(@NonNull Context context, @NonNull String id, @Nullable String name,
                                           @NonNull String url, @Nullable String user, @Nullable String pass) {
        List<WebDavSyncConfig> configs = loadAll(context);
        String normalizedUrl = normalizeServerUrlOrKeep(url);
        for (int i = 0; i < configs.size(); i++) {
            if (configs.get(i).id.equals(id)) {
                configs.set(i, new WebDavSyncConfig(id, name, normalizedUrl, user, pass));
                saveAll(context, configs);
                return;
            }
        }
    }

    public static synchronized void delete(@NonNull Context context, @NonNull String id) {
        delete(prefs(context), id);
        removePendingAccount(context, id);
    }

    static synchronized void delete(@NonNull SharedPreferences sp, @NonNull String id) {
        List<WebDavSyncConfig> configs = loadAll(sp);
        boolean removed = false;
        for (int i = 0; i < configs.size(); i++) {
            if (configs.get(i).id.equals(id)) {
                configs.remove(i);
                removed = true;
                break;
            }
        }
        if (!removed) {
            return;
        }
        String selectedId = safe(sp.getString(KEY_SELECTED_ID, ""));
        if (id.equals(selectedId)) {
            selectedId = configs.isEmpty() ? "" : configs.get(0).id;
        }
        sp.edit()
                .putString(KEY_ACCOUNTS, toJson(configs))
                .putString(KEY_SELECTED_ID, selectedId)
                .apply();
    }

    /**
     * 兼容入口：返回当前选中配置；没有选中则返回第一条；没有配置返回 null。
     */
    @Nullable
    public static synchronized WebDavSyncConfig load(@NonNull Context context) {
        List<WebDavSyncConfig> configs = loadAll(context);
        if (configs.isEmpty()) {
            return null;
        }
        String selectedId = readSelectedId(context);
        for (WebDavSyncConfig config : configs) {
            if (config.id.equals(selectedId)) {
                return config;
            }
        }
        return configs.get(0);
    }

    @NonNull
    public static synchronized String getSelectedId(@NonNull Context context) {
        List<WebDavSyncConfig> configs = loadAll(context);
        if (configs.isEmpty()) {
            return "";
        }
        String selectedId = readSelectedId(context);
        for (WebDavSyncConfig config : configs) {
            if (config.id.equals(selectedId)) {
                return selectedId;
            }
        }
        return configs.get(0).id;
    }

    public static synchronized void setSelectedId(@NonNull Context context, @Nullable String id) {
        prefs(context).edit()
                .putString(KEY_SELECTED_ID, id == null ? "" : id.trim())
                .apply();
    }

    /**
     * 将当前全部已配置账号写入待同步账本（独立 SharedPreferences，已排除出系统备份）。
     */
    public static synchronized void markAllAccountsPending(@NonNull Context context,
                                                           @NonNull List<WebDavSyncConfig> configs) {
        Set<String> pending = readPendingIdsInternal(context);
        boolean changed = false;
        for (WebDavSyncConfig config : configs) {
            String safeId = safe(config.id);
            if (!safeId.isEmpty() && pending.add(safeId)) {
                changed = true;
            }
        }
        if (changed) {
            writePendingIdsInternal(context, pending);
        }
    }

    @NonNull
    public static synchronized Set<String> getPendingAccountIds(@NonNull Context context) {
        return new LinkedHashSet<>(readPendingIdsInternal(context));
    }

    public static synchronized void removePendingAccount(@NonNull Context context, @Nullable String id) {
        String safeId = safe(id);
        if (safeId.isEmpty()) {
            return;
        }
        Set<String> pending = readPendingIdsInternal(context);
        if (pending.remove(safeId)) {
            writePendingIdsInternal(context, pending);
        }
    }

    public static synchronized void clearPendingAccounts(@NonNull Context context) {
        pendingPrefs(context).edit().remove(KEY_PENDING_IDS).apply();
    }

    @NonNull
    private static SharedPreferences prefs(@NonNull Context context) {
        return context.getSharedPreferences(PREF_SYNC, Context.MODE_PRIVATE);
    }

    @NonNull
    private static SharedPreferences pendingPrefs(@NonNull Context context) {
        return context.getSharedPreferences(PREF_PENDING_SYNC, Context.MODE_PRIVATE);
    }

    @NonNull
    private static Set<String> readPendingIdsInternal(@NonNull Context context) {
        Set<String> result = new LinkedHashSet<>();
        String json = pendingPrefs(context).getString(KEY_PENDING_IDS, "");
        if (json == null || json.trim().isEmpty()) {
            return result;
        }
        try {
            List<String> ids = GSON.fromJson(json, STRING_LIST_TYPE);
            if (ids != null) {
                for (String id : ids) {
                    String safeId = safe(id);
                    if (!safeId.isEmpty()) {
                        result.add(safeId);
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return result;
    }

    private static void writePendingIdsInternal(@NonNull Context context, @NonNull Set<String> ids) {
        if (ids.isEmpty()) {
            pendingPrefs(context).edit().remove(KEY_PENDING_IDS).apply();
        } else {
            pendingPrefs(context).edit()
                    .putString(KEY_PENDING_IDS, GSON.toJson(new ArrayList<>(ids)))
                    .apply();
        }
    }

    /**
     * 一次性写入配置列表与选中项。
     */
    private static void saveAllAndSelected(@NonNull Context context,
                                           @NonNull List<WebDavSyncConfig> configs,
                                           @Nullable String selectedId) {
        prefs(context).edit()
                .putString(KEY_ACCOUNTS, toJson(configs))
                .putString(KEY_SELECTED_ID, selectedId == null ? "" : selectedId)
                .apply();
    }

    @NonNull
    private static String readSelectedId(@NonNull Context context) {
        return safe(prefs(context).getString(KEY_SELECTED_ID, ""));
    }

    @NonNull
    private static List<WebDavSyncConfig> parse(@Nullable String json) {
        List<WebDavSyncConfig> configs = new ArrayList<>();
        if (json == null || json.trim().isEmpty()) {
            return configs;
        }
        try {
            List<AccountDto> dtos = GSON.fromJson(json, ACCOUNT_LIST_TYPE);
            if (dtos != null) {
                for (AccountDto dto : dtos) {
                    if (dto != null) {
                        configs.add(dto.toConfig());
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return configs;
    }

    @NonNull
    private static String toJson(@NonNull List<WebDavSyncConfig> configs) {
        List<AccountDto> dtos = new ArrayList<>(configs.size());
        for (WebDavSyncConfig config : configs) {
            dtos.add(new AccountDto(config));
        }
        return GSON.toJson(dtos);
    }

    /**
     * 迁移旧配置时的名称：优先取 URL 的 host，取不到用「默认配置」。
     */
    @NonNull
    private static String migrateName(@NonNull String url) {
        HttpUrl parsed = HttpUrl.parse(url);
        String host = parsed != null ? safe(parsed.host()) : "";
        return host.isEmpty() ? MIGRATED_DEFAULT_NAME : host;
    }

    @NonNull
    private static String safe(@Nullable String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * Gson 序列化载体，避免直接读写 final 字段。
     */
    private static final class AccountDto {
        String id;
        String name;
        String url;
        String user;
        String pass;

        AccountDto(@NonNull WebDavSyncConfig config) {
            this.id = config.id;
            this.name = config.name;
            this.url = config.url;
            this.user = config.user;
            this.pass = config.pass;
        }

        @NonNull
        WebDavSyncConfig toConfig() {
            String safeId = safe(id);
            if (safeId.isEmpty()) {
                safeId = UUID.randomUUID().toString();
            }
            return new WebDavSyncConfig(safeId, name, url, user, pass);
        }
    }
}

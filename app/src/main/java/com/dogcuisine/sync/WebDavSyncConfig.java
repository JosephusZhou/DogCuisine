package com.dogcuisine.sync;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class WebDavSyncConfig {

    public static final String PREF_SYNC = "webdav_sync";
    public static final String PREF_PENDING_SYNC = "webdav_pending_sync";
    public static final String KEY_URL = "url";
    public static final String KEY_USER = "user";
    public static final String KEY_PASS = "pass";
    public static final String KEY_ACCOUNTS = "accounts";
    public static final String KEY_SELECTED_ID = "selected_id";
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
     * 读取全部配置，按保存顺序返回；首次调用若存在旧单配置则自动迁移并持久化。
     */
    @NonNull
    public static synchronized List<WebDavSyncConfig> loadAll(@NonNull Context context) {
        SharedPreferences sp = prefs(context);
        List<WebDavSyncConfig> configs = parse(sp.getString(KEY_ACCOUNTS, ""));
        if (!configs.isEmpty()) {
            return configs;
        }

        // 迁移旧的单配置：url/user/pass
        String oldUrl = safe(sp.getString(KEY_URL, ""));
        if (oldUrl.isEmpty()) {
            return configs;
        }
        WebDavSyncConfig migrated = new WebDavSyncConfig(
                UUID.randomUUID().toString(),
                migrateName(oldUrl),
                oldUrl,
                sp.getString(KEY_USER, ""),
                sp.getString(KEY_PASS, "")
        );
        configs = new ArrayList<>();
        configs.add(migrated);
        sp.edit()
                .putString(KEY_ACCOUNTS, toJson(configs))
                .putString(KEY_SELECTED_ID, migrated.id)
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
                UUID.randomUUID().toString(), name, url, user, pass);
        configs.add(created);
        saveAllAndSelected(context, configs, created.id);
        return created;
    }

    public static synchronized void update(@NonNull Context context, @NonNull String id, @Nullable String name,
                                           @NonNull String url, @Nullable String user, @Nullable String pass) {
        List<WebDavSyncConfig> configs = loadAll(context);
        for (int i = 0; i < configs.size(); i++) {
            if (configs.get(i).id.equals(id)) {
                configs.set(i, new WebDavSyncConfig(id, name, url, user, pass));
                saveAll(context, configs);
                return;
            }
        }
    }

    public static synchronized void delete(@NonNull Context context, @NonNull String id) {
        List<WebDavSyncConfig> configs = loadAll(context);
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
        String selectedId = readSelectedId(context);
        if (id.equals(selectedId)) {
            selectedId = configs.isEmpty() ? "" : configs.get(0).id;
        }
        saveAllAndSelected(context, configs, selectedId);
        removePendingAccount(context, id);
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
        String host = null;
        try {
            host = Uri.parse(url).getHost();
        } catch (Exception e) {
            e.printStackTrace();
        }
        host = safe(host);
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

package com.dogcuisine.sync;

import android.content.SharedPreferences;

import androidx.annotation.Nullable;

import com.google.gson.Gson;

import org.junit.After;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.HttpUrl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class WebDavSyncManagerTest {

    private MiniWebDavServer server;

    @After
    public void tearDown() throws Exception {
        if (server != null) {
            server.close();
            server = null;
        }
    }

    @Test
    public void testNormalizeServerUrlAndResolveSyncDirUrl() {
        // 尾斜杠、多余斜杠、query、fragment 统一规整
        assertEquals("https://xxx.com/dav", WebDavSyncConfig.normalizeServerUrl("https://xxx.com/dav/"));
        assertEquals("https://xxx.com/dav", WebDavSyncConfig.normalizeServerUrl("https://xxx.com/dav"));
        assertEquals("https://xxx.com/dav", WebDavSyncConfig.normalizeServerUrl("https://xxx.com/dav///"));
        assertEquals("https://xxx.com/dav", WebDavSyncConfig.normalizeServerUrl("https://xxx.com/dav?aaa=1"));
        assertEquals("https://xxx.com/dav", WebDavSyncConfig.normalizeServerUrl("https://xxx.com/dav#aaa"));
        assertEquals("https://xxx.com/dav", WebDavSyncConfig.normalizeServerUrl("https://xxx.com/dav/?aaa=1#bbb"));
        assertEquals("https://webdav.pcloud.com", WebDavSyncConfig.normalizeServerUrl("https://webdav.pcloud.com/"));
        assertEquals("https://webdav.pcloud.com", WebDavSyncConfig.normalizeServerUrl("https://webdav.pcloud.com"));

        // 自动剥离末尾 DogCuisine（忽略大小写），防止套娃
        assertEquals("https://app.koofr.net/dav/Koofr",
                WebDavSyncConfig.normalizeServerUrl("https://app.koofr.net/dav/Koofr/DogCuisine"));
        assertEquals("https://app.koofr.net/dav/Koofr",
                WebDavSyncConfig.normalizeServerUrl("https://app.koofr.net/dav/Koofr/dogcuisine/"));
        assertEquals("https://app.koofr.net/dav/Koofr",
                WebDavSyncConfig.normalizeServerUrl("https://app.koofr.net/dav/Koofr/DOGCUISINE"));
        assertEquals("https://app.koofr.net/dav/Koofr",
                WebDavSyncConfig.normalizeServerUrl("https://app.koofr.net/dav/Koofr/DogCuisine/?x=1#y"));
        assertEquals("https://webdav.pcloud.com",
                WebDavSyncConfig.normalizeServerUrl("https://webdav.pcloud.com/DogCuisine/"));
        assertEquals("https://webdav.pcloud.com",
                WebDavSyncConfig.normalizeServerUrl("https://webdav.pcloud.com/dogcuisine/DogCuisine"));

        // 保留自定义端口与已编码段
        assertEquals("http://192.168.1.10:5244/dav/My%20Backup",
                WebDavSyncConfig.normalizeServerUrl("http://192.168.1.10:5244/dav/My%20Backup/DogCuisine/"));
        assertEquals("https://example.com/dav",
                WebDavSyncConfig.normalizeServerUrl("https://example.com:443/dav/"));

        // 内嵌 user:pass@ 校验拦截，且迁移时保留原值不静默截断
        assertTrue(WebDavSyncConfig.containsEmbeddedUserInfo("https://alice:secret@example.com/dav"));
        assertTrue(WebDavSyncConfig.containsEmbeddedUserInfo("https://alice@example.com/dav"));
        assertFalse(WebDavSyncConfig.containsEmbeddedUserInfo("https://example.com/dav"));
        assertNull(WebDavSyncConfig.normalizeServerUrl("https://alice:secret@example.com/dav"));
        assertEquals("https://alice:secret@example.com/dav",
                WebDavSyncConfig.normalizeServerUrlOrKeep("https://alice:secret@example.com/dav"));

        // 非法地址返回 null
        assertNull(WebDavSyncConfig.normalizeServerUrl(null));
        assertNull(WebDavSyncConfig.normalizeServerUrl("   "));
        assertNull(WebDavSyncConfig.normalizeServerUrl("ftp://example.com/dav"));
        assertNull(WebDavSyncConfig.normalizeServerUrl("example.com/dav"));

        // 统一拼接 /DogCuisine
        assertEquals("https://xxx.com/dav/DogCuisine",
                WebDavSyncConfig.resolveSyncDirUrl("https://xxx.com/dav"));
        assertEquals("https://xxx.com/dav/DogCuisine",
                WebDavSyncConfig.resolveSyncDirUrl("https://xxx.com/dav/?a=1#b"));
        assertEquals("https://webdav.pcloud.com/DogCuisine",
                WebDavSyncConfig.resolveSyncDirUrl("https://webdav.pcloud.com"));
        assertEquals("https://app.koofr.net/dav/Koofr/DogCuisine",
                WebDavSyncConfig.resolveSyncDirUrl("https://app.koofr.net/dav/Koofr/DogCuisine/"));
        assertEquals("https://app.koofr.net/dav/Koofr/DogCuisine",
                WebDavSyncConfig.resolveSyncDirUrl("https://app.koofr.net/dav/Koofr/dogcuisine"));
    }

    @Test
    public void testParentDirUrlAndPathSegments() {
        assertNull(WebDavSyncManager.normalizeDirUrlForMkcol("https://webdav.pcloud.com"));
        assertNull(WebDavSyncManager.normalizeDirUrlForMkcol("https://webdav.pcloud.com/"));
        assertEquals(
                "https://webdav.pcloud.com/DogCuisine",
                WebDavSyncManager.normalizeDirUrlForMkcol("https://webdav.pcloud.com/DogCuisine")
        );
        assertEquals(
                "https://webdav.pcloud.com/DogCuisine",
                WebDavSyncManager.normalizeDirUrlForMkcol("https://webdav.pcloud.com/DogCuisine/?foo=1#bar")
        );

        assertNull(WebDavSyncManager.getParentDirUrl("https://webdav.pcloud.com"));
        assertNull(WebDavSyncManager.getParentDirUrl("https://webdav.pcloud.com/DogCuisine"));
        assertNull(WebDavSyncManager.getParentDirUrl("https://webdav.pcloud.com//DogCuisine"));

        assertEquals(
                "https://app.koofr.net/dav/Koofr",
                WebDavSyncManager.getParentDirUrl("https://app.koofr.net/dav/Koofr/DogCuisine")
        );
        assertEquals(
                "https://app.koofr.net/dav",
                WebDavSyncManager.getParentDirUrl("https://app.koofr.net/dav/Koofr")
        );
        assertNull(WebDavSyncManager.getParentDirUrl("https://app.koofr.net/dav"));

        assertEquals(
                "http://192.168.1.10:5244/dav/Dog%20Cuisine",
                WebDavSyncManager.getParentDirUrl("http://192.168.1.10:5244/dav/Dog%20Cuisine/Sub")
        );
    }

    @Test
    public void testSafeAuthRedirect() {
        HttpUrl httpsBase = HttpUrl.parse("https://app.koofr.net/dav/Koofr/DogCuisine/");
        assertTrue(WebDavSyncManager.isSafeAuthRedirect(
                httpsBase, HttpUrl.parse("https://app.koofr.net/dav/Koofr/DogCuisine")));
        assertFalse(WebDavSyncManager.isSafeAuthRedirect(
                httpsBase, HttpUrl.parse("http://app.koofr.net/dav/Koofr/DogCuisine")));
        assertFalse(WebDavSyncManager.isSafeAuthRedirect(
                httpsBase, HttpUrl.parse("https://evil.example.com/dav/Koofr/DogCuisine")));
        assertFalse(WebDavSyncManager.isSafeAuthRedirect(
                httpsBase, HttpUrl.parse("https://app.koofr.net:8443/dav/Koofr/DogCuisine")));

        // 仅允许 http:80 -> https:443 标准升级，拒绝跨端口重定向
        HttpUrl httpDefault = HttpUrl.parse("http://dav.example.com/DogCuisine/");
        assertTrue(WebDavSyncManager.isSafeAuthRedirect(
                httpDefault, HttpUrl.parse("https://dav.example.com/DogCuisine/")));
        assertFalse(WebDavSyncManager.isSafeAuthRedirect(
                httpDefault, HttpUrl.parse("https://dav.example.com:9999/DogCuisine/")));

        HttpUrl httpCustomPort = HttpUrl.parse("http://dav.example.com:5244/DogCuisine/");
        assertFalse(WebDavSyncManager.isSafeAuthRedirect(
                httpCustomPort, HttpUrl.parse("https://dav.example.com/DogCuisine/")));
        assertFalse(WebDavSyncManager.isSafeAuthRedirect(
                httpCustomPort, HttpUrl.parse("https://dav.example.com:5244/DogCuisine/")));
    }

    @Test
    public void testPcloudStyleSingleAndNestedMkcolWith409() throws Exception {
        Set<String> dirs = Collections.synchronizedSet(new HashSet<>());
        dirs.add("/");
        List<String> seenMethods = Collections.synchronizedList(new ArrayList<>());
        List<String> seenAuths = Collections.synchronizedList(new ArrayList<>());

        server = new MiniWebDavServer(req -> {
            seenMethods.add(req.method);
            seenAuths.add(req.headers.get("authorization"));
            String normalized = stripTrailingSlash(req.path);
            String parent = parentOf(normalized);
            if (dirs.contains(normalized)) {
                return new MiniResponse(405, null, "");
            }
            if (!dirs.contains(parent)) {
                return new MiniResponse(409, null, "parent missing");
            }
            dirs.add(normalized);
            return new MiniResponse(201, null, "");
        });

        // 单级目录：/DogCuisine（含 null logger 模拟 Release 路径）
        callEnsureRemoteDir(server.baseUrl() + "/DogCuisine", "alice", "secret", null, null);
        assertTrue(dirs.contains("/DogCuisine"));

        // 幂等重入：已存在目录返回 405 应成功
        callEnsureRemoteDir(server.baseUrl() + "/DogCuisine/", "alice", "secret", null, null);

        // 多级不存在目录（含 query/fragment 脏后缀）
        callEnsureRemoteDir(server.baseUrl() + "/Apps/Backups/DogCuisine?from=web#top", "alice", "secret", null, null);
        assertTrue(dirs.contains("/Apps"));
        assertTrue(dirs.contains("/Apps/Backups"));
        assertTrue(dirs.contains("/Apps/Backups/DogCuisine"));

        String expectedAuth = WebDavSyncManager.buildBasicAuthHeader("alice", "secret");
        for (String method : seenMethods) {
            assertEquals("MKCOL", method);
        }
        for (String auth : seenAuths) {
            assertEquals(expectedAuth, auth);
        }
    }

    @Test
    public void testKoofrStyleNestedMkcolWith404AndProtectedMountRoot() throws Exception {
        Set<String> dirs = Collections.synchronizedSet(new HashSet<>());
        dirs.add("/dav");
        dirs.add("/dav/Koofr");
        Set<String> mountRoots = new HashSet<>();
        mountRoots.add("/dav");
        mountRoots.add("/dav/Koofr");

        // 模拟大段错误响应体，验证 debug 日志截取上限与稳定性
        StringBuilder largeBody = new StringBuilder();
        for (int i = 0; i < 4000; i++) {
            largeBody.append('X');
        }
        List<String> logs = Collections.synchronizedList(new ArrayList<>());

        server = new MiniWebDavServer(req -> {
            String normalized = stripTrailingSlash(req.path);
            String parent = parentOf(normalized);
            if (mountRoots.contains(normalized)) {
                return new MiniResponse(403, null, largeBody.toString());
            }
            if (dirs.contains(normalized)) {
                return new MiniResponse(405, null, "");
            }
            if ("/dav".equals(parent)) {
                return new MiniResponse(403, null, largeBody.toString());
            }
            if (!dirs.contains(parent)) {
                return new MiniResponse(404, null, largeBody.toString());
            }
            dirs.add(normalized);
            return new MiniResponse(201, null, "");
        });

        // 直接同步到挂载根 /dav/Koofr（MKCOL 返回 403）不应误报错
        callEnsureRemoteDir(server.baseUrl() + "/dav/Koofr", "user", "pass", null, logs::add);

        // 在挂载根下创建多级目录：/dav/Koofr/Sub/DogCuisine
        callEnsureRemoteDir(server.baseUrl() + "/dav/Koofr/Sub/DogCuisine", "user", "pass", null, logs::add);
        assertTrue(dirs.contains("/dav/Koofr/Sub"));
        assertTrue(dirs.contains("/dav/Koofr/Sub/DogCuisine"));

        // 确认日志已按上限截断
        boolean foundTruncatedLog = false;
        for (String line : logs) {
            if (line.startsWith("MKCOL non-success body=")) {
                assertTrue(line.length() < 600);
                assertTrue(line.endsWith("..."));
                foundTruncatedLog = true;
            }
        }
        assertTrue(foundTruncatedLog);

        // 非法挂载点 /dav/WrongMount/DogCuisine 应明确报错而不是死循环
        try {
            callEnsureRemoteDir(server.baseUrl() + "/dav/WrongMount/DogCuisine", "user", "pass", null, null);
            fail("Expected IOException for invalid mount root");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("404"));
        }
    }

    @Test
    public void testMkcolSameOriginRedirectPreservesMethod() throws Exception {
        Set<String> dirs = Collections.synchronizedSet(new HashSet<>());
        List<String> methods = Collections.synchronizedList(new ArrayList<>());

        server = new MiniWebDavServer(req -> {
            methods.add(req.method);
            if ("/DogCuisine/".equals(req.path)) {
                return new MiniResponse(301, "/DogCuisine", "");
            }
            if ("/DogCuisine".equals(req.path)) {
                dirs.add("/DogCuisine");
                return new MiniResponse(201, null, "");
            }
            return new MiniResponse(404, null, "");
        });

        callEnsureRemoteDir(server.baseUrl() + "/DogCuisine", "u", "p", null, null);
        assertTrue(dirs.contains("/DogCuisine"));
        assertEquals(2, methods.size());
        assertEquals("MKCOL", methods.get(0));
        assertEquals("MKCOL", methods.get(1));
    }

    @Test
    public void testMkcolUnauthorizedFailsFast() throws Exception {
        server = new MiniWebDavServer(req -> new MiniResponse(401, null, "Unauthorized"));

        try {
            callEnsureRemoteDir(server.baseUrl() + "/DogCuisine", "u", "wrong", null, null);
            fail("Expected IOException on 401");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("401"));
        }
    }

    @Test
    public void testMkcolRespectsCancelSignal() throws Exception {
        AtomicBoolean cancelled = new AtomicBoolean(true);
        try {
            callEnsureRemoteDir("http://127.0.0.1:1/DogCuisine", "u", "p", cancelled, null);
            fail("Expected InterruptedIOException when cancelled");
        } catch (InterruptedIOException expected) {
            // expected
        }
    }

    @Test
    public void testFetchManifestForUpload409TriggersMkcolAndRetriesGet() throws Exception {
        Set<String> dirs = Collections.synchronizedSet(new HashSet<>());
        dirs.add("/");
        dirs.add("/dav");
        List<String> calls = Collections.synchronizedList(new ArrayList<>());

        server = new MiniWebDavServer(req -> {
            calls.add(req.method + " " + req.path);
            if ("GET".equals(req.method) && "/dav/DogCuisine/manifest.json".equals(req.path)) {
                if (!dirs.contains("/dav/DogCuisine")) {
                    // 模拟部分服务端在父目录不存在时连 GET 也返回 409
                    return new MiniResponse(409, null, "Conflict");
                }
                return new MiniResponse(404, null, "Not Found");
            }
            if ("MKCOL".equals(req.method)) {
                String normalized = stripTrailingSlash(req.path);
                if (dirs.contains(normalized)) {
                    return new MiniResponse(405, null, "");
                }
                if (!dirs.contains(parentOf(normalized))) {
                    return new MiniResponse(409, null, "");
                }
                dirs.add(normalized);
                return new MiniResponse(201, null, "");
            }
            return new MiniResponse(500, null, "");
        });

        String syncDirUrl = server.baseUrl() + "/dav/DogCuisine";
        WebDavSyncManager.SyncManifest manifest = WebDavSyncManager.fetchManifestForUpload(
                syncDirUrl,
                "user",
                "pass",
                5000,
                5000,
                null,
                new Gson(),
                null,
                code -> "manifest HTTP " + code,
                (code, target) -> "MKCOL failed HTTP " + code + " - " + target
        );

        assertNull(manifest);
        assertTrue(dirs.contains("/dav/DogCuisine"));
        assertEquals(3, calls.size());
        assertEquals("GET /dav/DogCuisine/manifest.json", calls.get(0));
        assertEquals("MKCOL /dav/DogCuisine/", calls.get(1));
        assertEquals("GET /dav/DogCuisine/manifest.json", calls.get(2));
    }

    @Test
    public void testFetchManifestForUpload200SkipsMkcolAnd403FailsDirectly() throws Exception {
        List<String> calls = Collections.synchronizedList(new ArrayList<>());
        server = new MiniWebDavServer(req -> {
            calls.add(req.method + " " + req.path);
            if ("GET".equals(req.method) && "/ok/DogCuisine/manifest.json".equals(req.path)) {
                return new MiniResponse(200, null, "{\"version\":1,\"updatedAt\":123,\"files\":[]}");
            }
            if ("GET".equals(req.method) && "/forbidden/DogCuisine/manifest.json".equals(req.path)) {
                return new MiniResponse(403, null, "Forbidden");
            }
            return new MiniResponse(500, null, "");
        });

        WebDavSyncManager.SyncManifest ok = WebDavSyncManager.fetchManifestForUpload(
                server.baseUrl() + "/ok/DogCuisine",
                "user",
                "pass",
                5000,
                5000,
                null,
                new Gson(),
                null,
                code -> "manifest HTTP " + code,
                (code, target) -> "MKCOL failed HTTP " + code + " - " + target
        );
        assertNotNull(ok);
        assertEquals(1, ok.version);
        assertEquals(Collections.singletonList("GET /ok/DogCuisine/manifest.json"), calls);

        calls.clear();
        try {
            WebDavSyncManager.fetchManifestForUpload(
                    server.baseUrl() + "/forbidden/DogCuisine",
                    "user",
                    "pass",
                    5000,
                    5000,
                    null,
                    new Gson(),
                    null,
                    code -> "manifest HTTP " + code,
                    (code, target) -> "MKCOL failed HTTP " + code + " - " + target
            );
            fail("Expected IOException on 403 manifest GET");
        } catch (IOException e) {
            assertEquals("manifest HTTP 403", e.getMessage());
        }
        assertEquals(Collections.singletonList("GET /forbidden/DogCuisine/manifest.json"), calls);
    }

    @Test
    public void testLegacySingleConfigMigrationAndDeleteAllDoesNotResurrect() {
        InMemorySharedPreferences sp = new InMemorySharedPreferences();
        sp.edit()
                .putString(WebDavSyncConfig.KEY_URL, "https://dav.jianguoyun.com/dav/DogCuisine/")
                .putString(WebDavSyncConfig.KEY_USER, "alice")
                .putString(WebDavSyncConfig.KEY_PASS, "secret")
                .apply();

        // 首次加载：从旧版单配置迁移并规范化 URL，同时清理旧键
        List<WebDavSyncConfig> migrated = WebDavSyncConfig.loadAll(sp);
        assertEquals(1, migrated.size());
        assertEquals("https://dav.jianguoyun.com/dav", migrated.get(0).url);
        assertEquals("dav.jianguoyun.com", migrated.get(0).name);
        assertEquals("alice", migrated.get(0).user);
        assertEquals("secret", migrated.get(0).pass);
        assertFalse(sp.contains(WebDavSyncConfig.KEY_URL));
        assertFalse(sp.contains(WebDavSyncConfig.KEY_USER));
        assertFalse(sp.contains(WebDavSyncConfig.KEY_PASS));

        // 删空全部配置后再次读取：必须为空，不能复活
        WebDavSyncConfig.delete(sp, migrated.get(0).id);
        List<WebDavSyncConfig> afterDelete = WebDavSyncConfig.loadAll(sp);
        assertTrue(afterDelete.isEmpty());

        // 模拟历史版本已删空（accounts="[]"）但旧 KEY_URL 仍残留的场景：也不能复活，且应清理旧键
        InMemorySharedPreferences residualSp = new InMemorySharedPreferences();
        residualSp.edit()
                .putString(WebDavSyncConfig.KEY_ACCOUNTS, "[]")
                .putString(WebDavSyncConfig.KEY_URL, "https://old.example.com/dav/DogCuisine")
                .putString(WebDavSyncConfig.KEY_USER, "olduser")
                .putString(WebDavSyncConfig.KEY_PASS, "oldpass")
                .apply();

        List<WebDavSyncConfig> afterUpgrade = WebDavSyncConfig.loadAll(residualSp);
        assertTrue(afterUpgrade.isEmpty());
        assertFalse(residualSp.contains(WebDavSyncConfig.KEY_URL));
        assertFalse(residualSp.contains(WebDavSyncConfig.KEY_USER));
        assertFalse(residualSp.contains(WebDavSyncConfig.KEY_PASS));
    }

    private void callEnsureRemoteDir(String url,
                                     String user,
                                     String pass,
                                     AtomicBoolean cancel,
                                     WebDavSyncManager.MkcolLogger logger) throws Exception {
        WebDavSyncManager.ensureRemoteDirInternal(
                url,
                user,
                pass,
                5000,
                5000,
                cancel,
                logger,
                (code, target) -> "MKCOL failed HTTP " + code + " - " + target
        );
    }

    private static String stripTrailingSlash(String path) {
        if (path.length() > 1 && path.endsWith("/")) {
            return path.substring(0, path.length() - 1);
        }
        return path;
    }

    private static String parentOf(String normalizedPath) {
        int idx = normalizedPath.lastIndexOf('/');
        return idx <= 0 ? "/" : normalizedPath.substring(0, idx);
    }

    private interface Handler {
        MiniResponse handle(MiniRequest req);
    }

    private static final class MiniRequest {
        final String method;
        final String path;
        final Map<String, String> headers;

        MiniRequest(String method, String path, Map<String, String> headers) {
            this.method = method;
            this.path = path;
            this.headers = headers;
        }
    }

    private static final class MiniResponse {
        final int status;
        final String location;
        final String body;

        MiniResponse(int status, String location, String body) {
            this.status = status;
            this.location = location;
            this.body = body == null ? "" : body;
        }
    }

    private static final class MiniWebDavServer implements AutoCloseable {
        private final ServerSocket serverSocket;
        private final ExecutorService executor = Executors.newCachedThreadPool();
        private volatile boolean running = true;

        MiniWebDavServer(Handler handler) throws IOException {
            this.serverSocket = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
            executor.execute(() -> {
                while (running) {
                    try {
                        Socket socket = serverSocket.accept();
                        executor.execute(() -> serve(socket, handler));
                    } catch (IOException e) {
                        if (running) {
                            e.printStackTrace();
                        }
                    }
                }
            });
        }

        String baseUrl() {
            return "http://127.0.0.1:" + serverSocket.getLocalPort();
        }

        private void serve(Socket socket, Handler handler) {
            try (Socket s = socket;
                 BufferedReader reader = new BufferedReader(
                         new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                 OutputStream out = s.getOutputStream()) {
                String requestLine = reader.readLine();
                if (requestLine == null || requestLine.isEmpty()) {
                    return;
                }
                String[] parts = requestLine.split(" ");
                String method = parts.length > 0 ? parts[0] : "";
                String path = parts.length > 1 ? parts[1] : "/";

                Map<String, String> headers = new HashMap<>();
                String line;
                while ((line = reader.readLine()) != null && !line.isEmpty()) {
                    int colon = line.indexOf(':');
                    if (colon > 0) {
                        String key = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
                        String value = line.substring(colon + 1).trim();
                        headers.put(key, value);
                    }
                }

                MiniResponse resp = handler.handle(new MiniRequest(method, path, headers));
                byte[] bodyBytes = resp.body.getBytes(StandardCharsets.UTF_8);
                StringBuilder sb = new StringBuilder();
                sb.append("HTTP/1.1 ").append(resp.status).append(" Status\r\n");
                if (resp.location != null) {
                    sb.append("Location: ").append(resp.location).append("\r\n");
                }
                sb.append("Content-Length: ").append(bodyBytes.length).append("\r\n");
                sb.append("Connection: close\r\n\r\n");
                out.write(sb.toString().getBytes(StandardCharsets.US_ASCII));
                if (bodyBytes.length > 0) {
                    out.write(bodyBytes);
                }
                out.flush();
            } catch (IOException ignore) {
                // test socket closed
            }
        }

        @Override
        public void close() throws IOException {
            running = false;
            serverSocket.close();
            executor.shutdownNow();
        }
    }

    private static final class InMemorySharedPreferences implements SharedPreferences {
        private final Map<String, Object> data = new HashMap<>();

        @Override
        public Map<String, ?> getAll() {
            return new HashMap<>(data);
        }

        @Nullable
        @Override
        public String getString(String key, @Nullable String defValue) {
            Object val = data.get(key);
            return val instanceof String ? (String) val : defValue;
        }

        @Nullable
        @Override
        @SuppressWarnings("unchecked")
        public Set<String> getStringSet(String key, @Nullable Set<String> defValues) {
            Object val = data.get(key);
            return val instanceof Set ? new HashSet<>((Set<String>) val) : defValues;
        }

        @Override
        public int getInt(String key, int defValue) {
            Object val = data.get(key);
            return val instanceof Integer ? (Integer) val : defValue;
        }

        @Override
        public long getLong(String key, long defValue) {
            Object val = data.get(key);
            return val instanceof Long ? (Long) val : defValue;
        }

        @Override
        public float getFloat(String key, float defValue) {
            Object val = data.get(key);
            return val instanceof Float ? (Float) val : defValue;
        }

        @Override
        public boolean getBoolean(String key, boolean defValue) {
            Object val = data.get(key);
            return val instanceof Boolean ? (Boolean) val : defValue;
        }

        @Override
        public boolean contains(String key) {
            return data.containsKey(key);
        }

        @Override
        public Editor edit() {
            return new InMemoryEditor();
        }

        @Override
        public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        }

        @Override
        public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        }

        private final class InMemoryEditor implements Editor {
            private final Map<String, Object> pending = new HashMap<>();
            private final Set<String> removals = new HashSet<>();
            private boolean clearAll = false;

            @Override
            public Editor putString(String key, @Nullable String value) {
                pending.put(key, value);
                removals.remove(key);
                return this;
            }

            @Override
            public Editor putStringSet(String key, @Nullable Set<String> values) {
                pending.put(key, values == null ? null : new HashSet<>(values));
                removals.remove(key);
                return this;
            }

            @Override
            public Editor putInt(String key, int value) {
                pending.put(key, value);
                removals.remove(key);
                return this;
            }

            @Override
            public Editor putLong(String key, long value) {
                pending.put(key, value);
                removals.remove(key);
                return this;
            }

            @Override
            public Editor putFloat(String key, float value) {
                pending.put(key, value);
                removals.remove(key);
                return this;
            }

            @Override
            public Editor putBoolean(String key, boolean value) {
                pending.put(key, value);
                removals.remove(key);
                return this;
            }

            @Override
            public Editor remove(String key) {
                removals.add(key);
                pending.remove(key);
                return this;
            }

            @Override
            public Editor clear() {
                clearAll = true;
                pending.clear();
                removals.clear();
                return this;
            }

            @Override
            public boolean commit() {
                apply();
                return true;
            }

            @Override
            public void apply() {
                if (clearAll) {
                    data.clear();
                }
                for (String key : removals) {
                    data.remove(key);
                }
                for (Map.Entry<String, Object> entry : pending.entrySet()) {
                    if (entry.getValue() == null) {
                        data.remove(entry.getKey());
                    } else {
                        data.put(entry.getKey(), entry.getValue());
                    }
                }
            }
        }
    }
}

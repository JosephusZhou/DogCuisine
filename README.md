# 线条小狗菜谱 · DogCuisine

> 专属于线条小狗的料理厨房 App。记录每一道菜谱，管理分类、评分和图片，并把数据牢牢握在自己手里。

[![Android](https://img.shields.io/badge/Android-13%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Room](https://img.shields.io/badge/Room-2.6.1-4CA5FF)](https://developer.android.com/training/data-storage/room)
[![License](https://img.shields.io/badge/License-GPL--3.0-blue)](./LICENSE)

DogCuisine 是一个原生 Android 菜谱管理应用。它提供分类浏览、收藏、1–5 星评分、关键词搜索、图文步骤、封面裁剪、首页礼盒随机抽奖、成长等级、本地备份恢复和多账号 WebDAV 同步等能力，界面采用暖黄、奶油色和金色图标的「线条小狗」视觉风格。

## 功能特性

### 菜谱管理

- 新增、编辑、删除菜谱，支持菜谱名称、封面、分类、评分、食材和多个图文步骤。
- 步骤支持长按拖动排序，每个步骤和食材都可以附加多张图片。
- 详情页支持收藏、评分、图片全屏预览，以及长按图片保存到系统相册。
- 主列表按最近更新时间排序，长按卡片可删除菜谱。

### 分类与筛选

- 分类支持新增、重命名、拖动排序和删除；分类下仍有菜谱时会禁止删除。
- 左侧分类栏内置两个「伪分类」：
  - **收藏**：固定 ID `-1`，展示所有已收藏菜谱。
  - **评分筛选**：ID `-101` 到 `-105`，分别对应 1–5 星筛选。
- 顶栏提供搜索入口，基于 SQL `LIKE` 匹配名称、正文和食材 JSON，输入后 500 ms 防抖查询；顶栏菜单提供「我的」与「关于」入口。

### 礼盒随机抽奖

- 首页右下角提供悬浮礼盒入口，3 秒无操作自动贴边收起，点击半露礼盒重新唤起。
- 打开盲盒抽奖弹窗后，可触发马尔济斯 / 小金毛轮番开箱动效、美食图标轮播气泡与彩纸礼花，点击结果卡片可直接跳转菜谱详情。
- 支持在弹窗内按真实分类（含历史未归类数据兜底）勾选参与抽奖的菜谱范围，排除偏好持久化保存在本地，并自动适配分类增删。

### 图片处理

- 支持从系统文档选择图片，自动处理 EXIF 旋转、采样缩放和 JPEG 压缩。
- 图片长边最大 1600 px，JPEG 质量从 85 逐步降到 65，目标单张不超过 600 KB。
- 封面支持自由缩放和拖动裁剪，输出 1080 × 1080 的方形图片。
- 删除菜谱时清理封面和步骤图片；应用启动时还会扫描并清理数据库之外的孤儿图片。

### 成长等级与我的/关于

菜谱数量达到阈值后自动升级，并弹出庆祝动画；也可在顶栏菜单「我的」页面查看当前等级与等级弹窗，在「关于」页面查看当前应用版本：

| 等级 | 称号 | 所需菜谱数 |
| --- | --- | --- |
| 1 | 暗黑料理制造者 | 10 |
| 2 | 狗狗学徒 | 200 |
| 3 | 初级狗狗厨师 | 300 |
| 4 | 中级狗狗厨霸 | 500 |
| 5 | 高级狗狗厨王 | 800 |
| 6 | 特级狗狗厨神 | 1000 |

### 数据备份与同步

本地备份恢复与 WebDAV 同步入口位于顶栏菜单「我的」页面中：

- **本地备份**：把数据库和图片目录打包为 zip，写入系统下载目录。
- **自动备份**：每天最多执行一次自动备份，只保留最近 3 份自动备份。
- **本地恢复**：选择备份 zip 后覆盖数据库和图片，重新加载数据库实例，并清空待同步账本。
- **多账号 WebDAV 配置**：支持添加、编辑、删除和切换多份 WebDAV 服务器配置；手动上传并行发往全部配置并逐条展示结果，恢复与一致性校验针对当前选中配置。
- **WebDAV 增量同步**：复用只读本地快照并按 SHA-256 校验增量上传新增或变更文件，删除远端多余文件，首次上传自动通过 `MKCOL` 递归建目录。
- **WebDAV 恢复**：下载远端文件并逐个校验 SHA-256，全部通过后再覆盖本地数据并清空待同步账本。
- **一致性校验**：对比本地与当前选中远端的 manifest，提示哪一侧缺少文件或内容不同。
- **自动上传与冷启动补传**：保存/删除菜谱、保存分类、切换收藏或更新评分时会自动触发后台并行上传并记录待同步账本；未完成的账号会在下次冷启动时自动补传，且账本已排除出系统备份，避免重装或换机时误覆盖远端。

## 技术栈

| 层次 | 技术 |
| --- | --- |
| 语言 | Kotlin、Java 17 |
| UI | Jetpack Compose Material 3 / Animation、Android View / Dialog、RecyclerView |
| 状态 | Activity 持有 `mutableStateOf` / `mutableStateListOf` |
| 数据 | Room 2.6.1、SQLite |
| 序列化 | Gson |
| 图片 | Coil、Android Bitmap / ExifInterface |
| 网络 | `HttpURLConnection` + `OkHttp`（`MKCOL` 建目录）实现的 WebDAV 客户端 |
| 构建 | Gradle Wrapper 8.13、AGP 8.13.2、Kotlin 2.0.21 |

## 环境要求

- JDK 17。
- Android Studio（建议使用支持 compileSdk 36 的版本）。
- Android SDK Platform 36。
- 最低运行版本：Android 13（API 33）。

## 快速开始

```bash
git clone https://github.com/JosephusZhou/DogCuisine.git
cd DogCuisine

# 构建 Debug APK
./gradlew :app:assembleDebug

# 安装到已连接的设备或模拟器
./gradlew :app:installDebug
```

Debug APK 输出路径：

```text
app/build/outputs/apk/debug/app-debug.apk
```

如果你使用 Android Studio，直接打开仓库根目录并运行 `app` 配置即可。首次打开时，应用会创建数据库、默认分类和 3 条示例菜谱。

### Release 签名

Release 构建通过根目录的 `key.properties` 读取签名配置（该文件已被 `.gitignore` 忽略）：

```properties
storeFile=/absolute/path/to/keystore.jks
storePassword=your_store_password
keyAlias=your_key_alias
keyPassword=your_key_password
```

配置完成后执行：

```bash
./gradlew :app:assembleRelease
```

`local.properties` 中的 `sdk.dir` 同样由本地环境生成，不应提交到版本库。

## 项目结构

```text
DogCuisine/
├── app/
│   ├── build.gradle                     # 应用模块配置与依赖
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/com/dogcuisine/
│       │   │   ├── App.java             # 全局 Application：数据库、线程池、互斥锁、自动备份/同步
│       │   │   ├── data/                # Room 实体、DAO、数据库、等级配置
│       │   │   ├── sync/                # WebDAV 多账号配置与同步实现
│       │   │   └── ui/                  # Activity、Compose 页面、主题与通用组件
│       │   └── res/                     # 字符串、颜色、主题、图标、布局与动画
│       └── test/java/com/dogcuisine/
│           └── sync/                    # WebDAV 同步与配置规范化单元测试
├── docs/
│   └── design/COLOR_GUIDE.md            # 颜色规范
├── gradle/libs.versions.toml            # 依赖版本目录
└── LICENSE                              # GPL-3.0
```

### 关键入口

| 文件 | 职责 |
| --- | --- |
| [App.java](app/src/main/java/com/dogcuisine/App.java) | 全局数据库、单线程 IO、示例数据、图片清理、传输互斥锁、自动备份、自动/冷启动 WebDAV 同步 |
| [MainActivity.kt](app/src/main/java/com/dogcuisine/ui/MainActivity.kt) | 主页面：分类栏、收藏/评分筛选、菜谱列表、搜索、礼盒抽奖与「我的」「关于」等二级页面入口 |
| [GiftBoxLuckyDraw.kt](app/src/main/java/com/dogcuisine/ui/GiftBoxLuckyDraw.kt) | 首页右下角悬浮礼盒入口与盲盒抽奖弹窗（动效、结果跳转与按分类范围筛选） |
| [AddRecipeActivity.kt](app/src/main/java/com/dogcuisine/ui/AddRecipeActivity.kt) | 新增/编辑菜谱：封面、分类、评分、食材、步骤、图片压缩与等级检查 |
| [RecipeDetailActivity.kt](app/src/main/java/com/dogcuisine/ui/RecipeDetailActivity.kt) | 详情页：收藏、评分、图片预览/保存、编辑入口 |
| [SearchRecipeActivity.kt](app/src/main/java/com/dogcuisine/ui/SearchRecipeActivity.kt) | 关键词搜索与防抖查询 |
| [CategoryManageActivity.kt](app/src/main/java/com/dogcuisine/ui/CategoryManageActivity.kt) | 分类新增、编辑、拖动排序、删除保护与未保存检查 |
| [CropCoverActivity.kt](app/src/main/java/com/dogcuisine/ui/CropCoverActivity.kt) | 封面缩放、拖动和方形裁剪 |
| [ProfileActivity.kt](app/src/main/java/com/dogcuisine/ui/ProfileActivity.kt) | 「我的」页面：等级展示与本地/远端备份同步入口 |
| [AboutActivity.kt](app/src/main/java/com/dogcuisine/ui/AboutActivity.kt) | 「关于」页面：应用图标、名称与版本展示 |
| [BackupRestoreActivity.kt](app/src/main/java/com/dogcuisine/ui/BackupRestoreActivity.kt) | 本地备份与恢复 |
| [WebDavSyncActivity.kt](app/src/main/java/com/dogcuisine/ui/WebDavSyncActivity.kt) | WebDAV 多配置管理、并行上传、选中项恢复与一致性校验 |
| [WebDavSyncConfig.java](app/src/main/java/com/dogcuisine/sync/WebDavSyncConfig.java) | WebDAV 多配置持久化、URL 规范化、旧配置迁移与待同步账本 |
| [WebDavSyncManager.java](app/src/main/java/com/dogcuisine/sync/WebDavSyncManager.java) | 只读快照、manifest、增量上传、自动建目录、下载校验与数据库重载 |
| [AppDatabase.java](app/src/main/java/com/dogcuisine/data/AppDatabase.java) | Room 数据库与迁移 |
| [DogCuisineTheme.kt](app/src/main/java/com/dogcuisine/ui/DogCuisineTheme.kt) | Compose 主题、颜色对象与页面渐变背景 |

## 架构概览

项目采用单模块、轻量分层的实现方式，不是标准的 ViewModel + Repository 架构：

- UI 层由 `AppCompatActivity` 承载 Compose 内容，页面直接持有 Compose 状态、DAO 和单线程 `ExecutorService`。
- 跨页面刷新主要依靠 `ActivityResultLauncher`、`setResult(RESULT_OK)` 和 `onResume()`。
- `App` 持有全局 `AppDatabase`、`ioExecutor`、自动备份线程和自动 WebDAV 上传线程。
- 恢复数据后会关闭并重建 Room 实例，相关页面每次使用前重新获取最新 DAO。

```mermaid
flowchart TD
    UI[Activity / Compose UI] --> APP[App 全局入口]
    APP --> DB[(Room: dogcuisine.db)]
    APP --> IMG[files/images]
    UI --> DB
    UI --> SYNC[WebDavSyncManager]
    SYNC --> DB
    SYNC --> IMG
    SYNC <--> REMOTE[(WebDAV 远端)]
    UI --> BACKUP[BackupRestoreActivity]
    BACKUP --> DB
    BACKUP --> IMG
```

## 数据存储

### Room 数据库

数据库文件为 `dogcuisine.db`，当前版本为 **8**，包含 3 张表：

| 表 | 关键字段 |
| --- | --- |
| `recipes` | `id`、`name`、`created_at`、`updated_at`、`content`、`cover_image_path`、`steps_json`、`ingredient_json`、`category_id`、`is_favorite`、`rating` |
| `categories` | `id`、`name`、`sort_order` |
| `user_profile` | `id`、`current_level` |

- `steps_json` 是 `List<StepItem>` 的 Gson 序列化结果。
- `ingredient_json` 是单个 `StepItem` 的 Gson 序列化结果。
- `StepItem` 包含可空文本和图片路径列表。
- 已提供 3 → 8 的 Room 迁移链。

### 图片目录

所有图片保存在应用私有目录：

```text
files/images/
├── cover_<timestamp>.jpg
└── <prefix>_<timestamp>.jpg
```

数据库存储图片的本地绝对路径。备份、恢复、同步和图片清理都依赖这一目录结构。

### 本地备份包结构

```text
dogcuisine_backup_yyyyMMdd_HHmmss.zip
├── db/
│   └── dogcuisine.db
└── images/
    └── ...
```

自动备份使用 `dogcuisine_autobackup_yyyyMMdd_HHmmss.zip` 命名，写入系统下载目录，保留最近 3 份。

### WebDAV 远端结构

```text
<WebDAV 服务器地址>/DogCuisine/
├── manifest.json
└── data_<URL-safe Base64(相对路径)>.bin
```

- 配置时只需填写 WebDAV 服务器地址（例如 `https://example.com/dav`），上传、恢复与校验会自动读写其下的 `DogCuisine` 目录，首次上传时自动通过 `MKCOL` 创建目录。
- `manifest.json` 记录每个文件的逻辑相对路径（`db/*`、`images/*`）、大小和 SHA-256，实际文件以扁平的 `data_<base64>.bin` 形式存放，避免深层子目录兼容性问题。
- 上传前通过 `PRAGMA wal_checkpoint(TRUNCATE)` 把 WAL 内容刷入主数据库，避免直接关闭正在使用的 Room 实例。
- 下载恢复会先完成所有文件的校验，再关闭数据库、覆盖数据库与图片目录，最后调用 `App.reloadDatabase()` 并清空待同步账本。
- 本地备份/恢复、自动备份与 WebDAV 同步/补传共用 `App` 传输互斥锁；待同步账本（`webdav_pending_sync.xml`）已通过系统备份规则排除，避免换机或重装后触发误上传。
- 若旧版配置曾将数据保存在非 `/DogCuisine` 目录，升级后统一读写 `<服务器地址>/DogCuisine`，原位置的旧备份不会被自动搬迁或删除。

## 设计规范

颜色、主题和渐变背景的完整约定见 [docs/design/COLOR_GUIDE.md](docs/design/COLOR_GUIDE.md)。

要点：

- 颜色唯一来源为 `app/src/main/res/values/colors.xml`。
- Compose 主题入口为 `DogCuisineTheme`，页面背景统一使用 `dogCuisineBackgroundBrush()`。
- 非 Material 语义色通过 `DogCuisineColors` 获取，避免在代码中硬编码十六进制颜色。

## 权限与隐私

- 仅声明 `android.permission.INTERNET`，用于 WebDAV 同步。
- 菜谱、分类、等级、图片和数据库均保存在应用私有目录。
- 应用不包含广告、统计或第三方分析 SDK。
- WebDAV 地址、用户名和密码保存在应用私有 `SharedPreferences` 中，当前未做额外加密；请使用可信的 WebDAV 服务并妥善保管设备。

## 已知限制

- WebDAV 同步以「整库 + 图片」为单位，没有字段级合并；多设备同时修改时可能出现后写覆盖。
- 恢复操作会整体覆盖本地数据库和图片目录，执行前建议先做一次本地备份。
- 收藏和评分筛选使用负数 ID 的伪分类，不属于真实 `categories` 表数据。
- Compose 主题当前固定为浅色暖色方案，深色模式尚未完整适配。
- 项目目前仅对 WebDAV 同步与配置规范化逻辑编写了单元测试，其余功能与仪器测试仍主要依赖手动回归验证。

## 参与贡献

1. 从 `main` 分支创建功能分支，保持改动范围聚焦。
2. 修改后至少执行一次 `./gradlew :app:assembleDebug`。
3. 涉及数据库、图片、备份或同步的改动，请同步检查上下游的读写、备份与同步链路。
4. 提交 Pull Request，并说明改动内容、验证方式和剩余风险。

## License

本项目基于 [GNU General Public License v3.0](./LICENSE) 开源。

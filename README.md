# 聆音 (LingYin) — 纯净本地安卓音乐播放器

一款轻量、无广告、完全离线的原生 Android 本地音乐播放器（Kotlin + Jetpack Compose + Media3 / ExoPlayer + Room）。

## 功能清单

- **本地音乐导入**
  - 导入整个音乐文件夹（SAF 持久化权限，递归扫描音频并自动匹配同目录同名 `.lrc` 歌词）
  - 手动多选本地音频文件（支持 MP3、FLAC、WAV、M4A、AAC、OGG、OPUS 等）
  - 一键扫描手机系统音乐库（MediaStore）
  - 自动解析歌名、歌手、专辑、时长与内嵌封面图并本地缓存
- **收藏与自建歌单**
  - 一键收藏至「我喜欢的音乐」
  - 新建、重命名、删除自建歌单，支持批量加歌、单曲加入/移出歌单
- **完整播放体验**
  - 顺序播放 / 列表循环 / 单曲循环 / 随机播放
  - 后台持续播放、下拉通知栏与锁屏切歌/暂停控制（Media3 `MediaSessionService`）
  - 来电/语音/其他媒体播放自动暂停，拔出有线耳机或断开蓝牙自动暂停，支持线控与蓝牙耳机按键
  - 进度条拖动、当前播放队列查看与跳转、自动记忆上次播放歌曲与断点进度
- **本地歌词与睡眠定时**
  - 支持 `.lrc` 歌词同步滚动与点击歌词跳转进度（兼容 UTF-8 与 GBK/GB18030 中文编码，支持手动单曲绑定 `.lrc`）
  - 睡眠定时关闭：15 / 30 / 45 / 60 分钟倒计时，或「播完当前歌曲后停止」
- **多皮肤与相册背景**
  - 内置 5 套精选皮肤：**极简素白**、**深邃暗夜**、**复古黑胶**（经典黑胶旋转唱片样式）、**莫兰迪柔粉**、**自然森绿**
  - 支持从手机相册选择任意照片作为背景图，并可自由调节背景遮罩深度
- **安全曲库管理**
  - 本地关键字搜索（歌名/歌手/专辑）与排序（添加时间/歌名/歌手）
  - 从曲库移除仅清理列表记录，**绝不删除手机里的原音频文件**

---

## 如何打包安装到安卓手机（二选一）

### 方式一：GitHub Actions 云端自动打包（无需在本机安装 Android Studio，最省事）

1. 在 GitHub 创建一个新仓库（公开或私有均可）。
2. 将本项目 `d:\播放器` 的全部文件推送到该仓库的 `main` 分支：
   ```bash
   git init
   git add .
   git commit -m "Initial commit: LingYin local music player"
   git branch -M main
   git remote add origin <你的仓库地址>
   git push -u origin main
   ```
3. 打开 GitHub 仓库的 **Actions** 页面，等待 **Build Android APK** 工作流运行完成（约 2~3 分钟）。
4. 点进该次构建记录，在底部 **Artifacts** 区域下载 `LingYin-Player-APK.zip`，解压得到 `app-debug.apk`。
5. 将 `app-debug.apk` 发到安卓手机上直接点击安装即可（如提示「未知来源」，允许安装即可）。

### 方式二：使用 Android Studio 本地打包

1. 安装 [Android Studio](https://developer.android.com/studio)（内置 JDK 17 与 Android SDK）。
2. 打开本目录 `d:\播放器`，等待 Gradle 自动同步完成。
3. 顶部菜单选择 **Build → Build Bundle(s) / APK(s) → Build APK(s)**（或直接连上开启 USB 调试的手机点绿色运行按钮安装）。
4. 生成的安装包位于：`app/build/outputs/apk/debug/app-debug.apk`。

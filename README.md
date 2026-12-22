# TV快传

一款面向 Android TV / 电视盒子的局域网文件快传工具，功能参考当贝市场「远程推送」。
电视端显示局域网二维码与地址，手机或电脑扫码后在浏览器中选择文件上传；APK 上传后自动调用系统安装器，其他类型文件按类型交给系统应用打开，也可在电视端列表中随时打开或删除。

## 功能特性

- **扫码上传**：电视端展示二维码与 `http://IP:9527/`，手机 / 电脑同局域网扫码即可打开上传页；选择文件后自动开始上传，无需再点按钮。
- **任意文件**：支持上传任意类型文件；上传采用流式写盘，内存占用恒定，不随文件增大而增加。
- **网页端管理**：上传页下方展示已上传文件列表，每个文件可单独删除；删除后电视端列表自动同步刷新。
- **自动安装**：APK 上传完成后立即调用系统安装器（Android 8+ 会引导开启「安装未知应用」权限）；非 APK 文件按类型交给系统应用打开。
- **文件管理**：电视端列表展示图标、文件名、大小、上传时间与安装状态。
  - APK 未安装：点击「打开」调用系统安装器
  - APK 已安装：点击「打开」直接启动对应应用
  - 非 APK：点击「打开」按文件类型用系统应用打开
  - 点击「删除」删除该文件；「删除所有文件」清空列表中的全部文件
- **上传限额**：单文件不超过 500 MB，上传目录总量不超过 2 GB，超出会被服务端拒绝（含伪造请求头的兜底校验）。
- **电视适配**：上下分区布局、大字号、焦点高亮，支持遥控器方向键与确定键；适配不同分辨率（sw1000dp / sw1800dp 资源）。
- **零后端依赖**：HTTP 服务与上传页面全部内置在 APK 中，无需服务器。

## 快速开始

1. 用 Android Studio（Hedgehog 或更高版本，JDK 17）打开项目根目录。
2. 连接电视 / 盒子，运行 `app` 模块安装到电视。
3. 打开 TV快传，确认手机与电视连接同一 Wi-Fi 或局域网。
4. 手机扫码屏幕上的二维码（或浏览器输入屏幕显示的地址）。
5. 在网页中选择文件，点击「上传文件」；APK 上传后在电视上确认安装，其他类型文件可在电视端列表中点「打开」。

> 上传目录：`/storage/emulated/0/Android/data/com.tvsend.app/files/Download/`
> 单文件上限 500 MB，目录总量上限 2 GB，支持任意文件类型。

## 预编译 APK

- 发布版（已签名，可直接安装）：`TV快传-v1.0.0-release.apk`
- 调试版：`app/build/outputs/apk/debug/app-debug.apk`

如需重新签名构建 Release，通过 `-P` 参数传入密钥信息（不会写入仓库）：

```bash
./gradlew assembleRelease \
  -PRELEASE_STORE_FILE=路径/tvsend-release.jks \
  -PRELEASE_STORE_PASSWORD=密码 \
  -PRELEASE_KEY_ALIAS=别名 \
  -PRELEASE_KEY_PASSWORD=密码
```

## 项目结构

```
tvsend/
├── app/src/main/
│   ├── AndroidManifest.xml                 权限、电视启动器、FileProvider
│   ├── java/com/tvsend/app/
│   │   ├── model/UploadedFile.java         文件信息模型
│   │   ├── server/
│   │   │   ├── UploadServer.java           局域网 HTTP 服务 / multipart 解析
│   │   │   └── WebPage.java                内置浏览器上传页
│   │   ├── ui/
│   │   │   ├── MainActivity.java           电视端主界面
│   │   │   └── FileAdapter.java            已上传文件列表
│   │   └── util/
│   │       ├── FileRepository.java         文件查询、打开、安装、删除
│   │       ├── NetworkUtil.java            局域网 IPv4 获取
│   │       └── QrCodeUtil.java             ZXing 二维码生成
│   └── res/                                布局、drawable、多尺寸资源
├── gradle/wrapper/                         Gradle 8.7 Wrapper
├── build.gradle / settings.gradle          AGP 8.5.2
└── LICENSE                                 MIT
```

## 技术说明

| 项目 | 说明 |
| --- | --- |
| 最低版本 | Android 5.0（API 21） |
| 编译版本 | compileSdk / targetSdk 34 |
| 语言 | Java 17 |
| 服务端口 | TCP 9527，监听 `0.0.0.0` |
| 接口 | `GET /` 上传页面；`GET /health` 健康检查；`POST /upload` multipart 上传；`GET /list` 文件列表；`POST /delete?name=xxx` 删除文件 |
| 上传限制 | 单文件 ≤ 500 MB，目录总量 ≤ 2 GB，类型不限；超限返回 HTTP 413 |
| 上传实现 | 流式写盘（64 KB 缓冲 + 跨块 boundary 匹配），内存恒定，`Content-Length` 预检 + 写盘兜底双重校验 |
| 依赖 | AndroidX Core、Annotation、RecyclerView，ZXing Core |

## 权限说明

- `INTERNET` / `ACCESS_WIFI_STATE` / `ACCESS_NETWORK_STATE`：局域网服务与 IP 获取。
- `REQUEST_INSTALL_PACKAGES`：Android 8+ 安装 APK；系统设置中需允许 TV快传安装未知应用。
- `WRITE_EXTERNAL_STORAGE`（`maxSdkVersion=28`）：部分 Android 5.x 电视定制系统需要该权限才能创建外置专属目录；Android 10+ 无需。
- 上传文件保存在应用专属外部目录，失败时回退到内置 files 目录。

## 常见问题

- **二维码打不开**：确认手机与电视在同一局域网，电视端保持前台运行；部分路由器开启了 AP 隔离，需关闭。
- **提示“文件超过 500MB”或“总大小不能超过 2GB”**：单个文件不得超过 500 MB，上传目录累计不得超过 2 GB；请压缩文件或先在电视端列表删除旧文件后再传。
- **电视提示“应用未安装”**：在电视设置中允许 TV快传安装未知来源应用，或检查 APK 是否适配电视架构。
- **非 APK 文件点“打开”没反应**：电视系统缺少能打开该文件类型的应用，属正常现象；文件已保存，可用其他方式访问。
- **端口被占用**：关闭占用 9527 端口的应用后重新打开 TV快传。

## 许可证

[MIT](LICENSE)

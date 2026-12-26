# Kernel Flasher

[![Release Build](https://github.com/MangTianYa/KernelFlasher/actions/workflows/release.yml/badge.svg)](https://github.com/MangTianYa/KernelFlasher/actions/workflows/release.yml)

基于 [capntrips/KernelFlasher](https://github.com/capntrips/KernelFlasher) 深度维护与现代化改造的 Android 内核刷写、备份与恢复工具（纯离线、仅支持 `arm64-v8a`、完整适配 Android 17 与 16 KB 页对齐）。

---

## 主要特性与改进

- **完整兼容 KernelSU / APatch / Magisk**
  - 修复 `init_boot` 设备在 KernelSU（LKM 模式）/ APatch 等非 Magisk 修补 ramdisk 下触发 `Invalid ramdisk in boot.img` 导致无法进入应用的问题。
  - `resetprop` 自动兼容 Magisk、KernelSU（`/data/adb/ksu/bin/resetprop`）与 APatch（`/data/adb/ap/bin/resetprop`）。
- **解除非活动槽位刷写限制**
  - 支持在 A/B 设备的**活动槽位与非活动槽位**执行刷入（AK3 压缩包 / 分区镜像）与备份恢复。
  - 刷入物理分区镜像直接写入目标槽位块设备；刷入 AK3 压缩包或逻辑分区到非活动槽位时，自动切换并校验 `ro.boot.slot_suffix`（及 `ro.boot.slot`），结束后无论成功或异常均自动恢复原槽位属性，防止误刷错误槽位。
- **彻底离线，零联网权限**
  - 移除 `android.permission.INTERNET` 等全部网络权限，删除在线更新模块、`OkHttp` 与 `Room` 数据库依赖，应用内不包含任何网络请求或隐私上报逻辑。
- **适配最新 Android 17（API 37）与 16 KB 页对齐**
  - `compileSdk` / `targetSdk` 升级至 **37**（Android 17），工具链升级至 Gradle `9.6.0`、AGP `9.4.1`、Kotlin `2.4.20`、Jetpack Compose BOM `2024.12.01`、`libsu 6.0.0`。
  - 彻底移除 32 位 `armeabi-v7a` 支持，仅构建 `arm64-v8a`。
  - 将独立命令行工具（`magiskboot`、`httools_static`、`lptools_static`）迁至 `assets/`，并对原生库启用未压缩 16 KB 对齐打包（`useLegacyPackaging = false`），通过 `zipalign -c -P 16` 校验，消除 Android 17 的 16 KB 兼容性警告。
- **稳定性与安全加固**
  - 启动解包、哈希计算与资源拷贝全部移至 `Dispatchers.IO` 后台线程，消除冷启动主线程卡顿。
  - 修复刷机/备份/恢复日志保存因 Android 11–17 分区存储权限报错的问题（统一通过 Root `FileSystemManager` 写入 `/sdcard/Download/`）。
  - 修复错误提示含 `/` 等字符时的导航路由闪退问题。
  - 对用户选择的文件名进行严格白名单过滤与规范路径检查，并完整引号转义 `flash_ak3.sh` 及 Shell 参数，防范路径穿越与 Root 命令注入。
  - 分区大小解析升级为 64 位 `ULong`，支持超过 4 GiB 的分区。

---

## 功能一览

- **设备与槽位信息**：查看设备型号、系统构建号、内核版本、当前活动槽位、A/B 槽位 `Boot` SHA-1 哈希与 `vendor_dlkm` 状态。
- **刷入**：支持刷入 AnyKernel3（`.zip`）内核包与单分区镜像（`boot`、`dtbo`、`init_boot`、`recovery`、`system_dlkm`、`vbmeta`、`vendor_boot`、`vendor_dlkm`、`vendor_kernel_boot`）。
- **备份与恢复**：按分区勾选备份至 `/sdcard/KernelFlasher/backups/`，支持原始分区镜像备份恢复与 AK3 备份重刷。
- **动态分区与调试工具**：支持 `vendor_dlkm` 挂载/卸载与映射/取消映射；一键导出 `console-ramoops`、`dmesg`、`logcat` 到 `/sdcard/Download/`。
- **高级重启**：支持重启系统、Userspace、Recovery、Bootloader、Download 与 EDL 模式。

---

## 环境要求与下载安装

- **系统要求**：Android 10+（`minSdk 29`），**仅支持 64 位 `arm64-v8a` 设备**。
- **权限要求**：需要 Root 权限（支持 KernelSU / APatch / Magisk），**不需要任何联网权限**。
- **下载**：前往 [Releases 页面](https://github.com/MangTianYa/KernelFlasher/releases) 下载最新的 `KernelFlasher-*-arm64-v8a-release.apk`（附 `.sha256` 校验文件）。

---

## 本地构建

### 前置环境
- JDK 17
- Android SDK Platform `android-37.0` 与 Build-Tools `37.0.0`

### 构建命令
```bash
# 编译 Debug APK
./gradlew assembleDebug

# 编译签名 Release APK（通过环境变量传入签名信息）
KEYSTORE_PATH=/path/to/release.jks \
KEYSTORE_PASSWORD=your_store_password \
KEY_ALIAS=release \
KEY_PASSWORD=your_key_password \
./gradlew assembleRelease
```

---

## GitHub Actions 自动发布

仓库已配置 [.github/workflows/release.yml](.github/workflows/release.yml)：

1. 在仓库 **Settings → Secrets and variables → Actions** 中配置以下 Secrets（若未配置，CI 会回退使用临时密钥签名）：
   - `KEYSTORE_BASE64`：Release Keystore 文件的 Base64 编码
   - `KEYSTORE_PASSWORD`：Keystore 密码
   - `KEY_ALIAS`：密钥别名
   - `KEY_PASSWORD`：密钥密码
2. 推送 `v*` 标签（如 `git tag v1.0.0-alpha22 && git push origin v1.0.0-alpha22`），或在 **Actions → Release Build** 手动点击 **Run workflow** 即可自动：
   - 使用 Android 17 SDK 编译并签名 Release APK；
   - 自动执行 `zipalign -c -P 16`（16 KB 对齐检查）、`aapt2` 无联网权限门禁检查及 `apksigner` 签名验证；
   - 生成 `.sha256` 校验文件并发布到 GitHub Releases。

---

## 安全提示

- 刷入 AnyKernel3 压缩包时，安装包内的 `update-binary` 与脚本会以 **Root 权限** 运行（这是 AnyKernel3 的标准机制），请仅刷入来源完全可信的内核包。
- 刷写前建议先使用内置功能备份当前槽位的核心分区。

---

## 致谢与许可

- 原项目：[capntrips/KernelFlasher](https://github.com/capntrips/KernelFlasher)
- 底层工具：[topjohnwu/libsu](https://github.com/topjohnwu/libsu)、[magiskboot](https://github.com/topjohnwu/Magisk)、[lptools](https://github.com/phhusson/vendor_lptools)、[Hashtree Patcher (httools)](https://github.com/capntrips/httools)
- 本项目遵循 [GPL-3.0](LICENSE) 开源协议。

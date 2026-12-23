# 去红一 · 免Root工具箱

一加锁屏大时钟那个红色数字 1，ColorOS 17 才给了关闭开关，老版本没有。
想去掉的人很多，现成办法却只有 root + LSPosed 模块。
这个项目想补上空缺：**免 root、免解锁，开源**，内置无线调试自配对（像揪咪/LADB，不用装 Shizuku），输一次 6 位配对码，
诊断锁屏时钟组件并可恢复地停用经典时钟，看能否换成无红1时钟。
顺带附带性能监测、系统优化等免 root 小工具。Apache-2.0。

> 状态：去红一的方法已在代码里（诊断 + 可逆停用 + 一键恢复），
> 尚未真机验证（作者自己的 Ace 5 还没测）。验证通过的机型/系统版本会列在这里；
> 你的机型试了行或不行，都欢迎提 issue 附诊断输出。

## 功能（v2.0）

- 性能监测：CPU 各核频率、GPU 频率、芯片温度、内存、存储、电池电量/温度/电压/电流、开机时长，可自动刷新
- 系统优化：动画速度（关闭 / 0.5 倍 / 恢复）、刷新率锁定试验（60/90/120Hz / 恢复）
- 锁屏红1试验：一加 ColorOS 15 锁屏大时钟红色 1 无原生开关时，
  经 Shizuku 诊断并可恢复地停用经典锁屏时钟组件，看是否换成无红1时钟
- 状态栏图标显隐、时钟显秒、24 小时制、电量百分比
- 悬浮美化状态栏（盖层式，非真改系统）

## 做不到的（实话）

- 内核调度、CPU 调频策略、温控、充电电流限制：这些要 root，本工具不做，也不会假装能做
- 真改 SystemUI 本体（锁屏时钟颜色、通知圆角等）：要 root + LSPosed

## 原理

- 内置无线调试自配对（v2.2 起，像揪咪/LADB）：应用自己连接本机 adbd
  执行 shell，不用装/不用打开 Shizuku。只需开无线调试、输一次 6 位配对码，
  之后凭应用私有目录保存的 RSA 密钥自动连接；只连 127.0.0.1。
- 先直写 Settings.Secure/System/Global；持有 WRITE_SECURE_SETTINGS 后免连接
- 自配对（或备选的 Shizuku）连接后一次性 `pm grant` 自授
  WRITE_SECURE_SETTINGS 并放行 WRITE_SETTINGS
- 组件停用等操作经 shell 执行（如 `pm disable-user`），全部可恢复；
  自配对失败时可回退 Shizuku

## 构建

无 Gradle 依赖的手动流水线（javac + aapt2 + d8 + zipalign + apksigner），见 `build-manual.sh`。
依赖已 vendored 在 `libs/`。签名请换成你自己的 keystore：
改 `build-manual.sh` 里的 keystore 路径与 alias（源码包不含任何签名密钥/密码）。

## 协议

Apache License 2.0，见 LICENSE。第三方依赖：

- Shizuku API 13.1.5（RikkaApps/Shizuku，Apache-2.0，Maven Central）
- libadb-android 3.1.1（MuntashirAkon/libadb-android，JitPack；
  GPL-3.0-or-later OR Apache-2.0 双授权，本项目选用 Apache-2.0）
- spake2-android 2.2.1（MuntashirAkon/spake2-java，JitPack，LGPL-3.0；
  以 JNI 动态库 libspake2.so 形式动态链接）
- conscrypt-android 2.5.3（google/conscrypt，Maven Central，Apache-2.0；
  含 libconscrypt_jni.so）
- bcprov / bcpkix / bcutil-jdk15to18 1.81（Bouncy Castle，Maven Central，
  Bouncy Castle 许可证，类 MIT）
- androidx.annotation 1.9.1（Google Maven，Apache-2.0，仅注解）

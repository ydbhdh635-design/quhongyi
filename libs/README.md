# 依赖下载

二进制依赖不进仓库，构建前把下面文件下载到本目录（版本与 build-manual.sh 一致）：

- shizuku-api-13.1.5.jar / shizuku-provider-13.1.5.jar / shizuku-aidl-13.1.5.jar
  Maven Central: dev.rikka.shizuku:api:13.1.5 等官方 AAR 里的 classes.jar
- libadb-android-3.1.1.aar — JitPack: com.github.MuntashirAkon:libadb-android:3.1.1
- spake2-android-2.2.1.aar — JitPack: com.github.MuntashirAkon:spake2-android:2.2.1
- conscrypt-android-2.5.3.aar — Maven Central: org.conscrypt:conscrypt-android:2.5.3
- bcprov-jdk15to18-1.81.jar / bcpkix-jdk15to18-1.81.jar / bcutil-jdk15to18-1.81.jar
  Maven Central: org.bouncycastle:*:1.81
- annotation-1.9.1.jar — Maven Central: androidx.annotation:annotation:1.9.1

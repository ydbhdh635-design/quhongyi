#!/bin/bash
# 去红一 · 免Root工具箱 v2.2 手动构建脚本
# Gradle 在本 VM 因守护进程回环通信失败无法使用（见 qingping-app/build-manual.sh 记录），
# 故用等价手动流水线：javac + aapt2 + d8 + zipalign + apksigner。
# Shizuku API 13.1.5 官方 AAR 从 Maven Central 下载，classes.jar 已 vendored 到 libs/。
# v2.2 内置无线调试自配对依赖（vendored 到 libs/，协议见 README）：
#   libadb-android 3.1.1（JitPack AAR，GPL-3.0-or-later OR Apache-2.0，选 Apache-2.0）
#   spake2-android 2.2.1（JitPack AAR，LGPL-3.0，含 libspake2.so）
#   conscrypt-android 2.5.3（Maven Central AAR，Apache-2.0，含 libconscrypt_jni.so）
#   bcprov/bcpkix/bcutil-jdk15to18 1.81（Maven Central，Bouncy Castle 许可证）
#   annotation 1.9.1（Google Maven，Apache-2.0，仅注解）
# 注意：api 的传递依赖 dev.rikka.shizuku:aidl（moe.shizuku.server.*）必须一并打入，
# v1.0/v1.1 漏了它，Shizuku 静态初始化实例化 IShizukuApplication$Stub 时
# NoClassDefFoundError，启动即退。v1.2 已补 shizuku-aidl-13.1.5.jar。
set -e
export JAVA_HOME=/home/hatch/opt/jdk-17.0.21+9
export PATH=$JAVA_HOME/bin:$PATH
APP=~/workspace/noroot-toolbox-app
SDK=~/android-sdk
BT=$SDK/build-tools/34.0.0
# libadb-android 的 PairingConnectionCtx$Role 会让 34.0.0 的 d8 内部 NPE，d8 单独用 35.0.0
BT_D8=$SDK/build-tools/35.0.0
AJAR=$SDK/platforms/android-34/android.jar
JUNIT=/home/hatch/opt/gradle-8.11.1/lib/junit-4.13.2.jar
HAMCREST=/home/hatch/opt/gradle-8.11.1/lib/hamcrest-core-1.3.jar
mkdir -p $APP/build-manual/aar-classes
for aar in libadb-android-3.1.1 spake2-android-2.2.1 conscrypt-android-2.5.3; do
  rm -rf $APP/build-manual/aar-$aar && mkdir -p $APP/build-manual/aar-$aar
  (cd $APP/build-manual/aar-$aar && jar xf $APP/libs/$aar.aar)
done
LIBS=$APP/libs/shizuku-api-13.1.5.jar:$APP/libs/shizuku-provider-13.1.5.jar:$APP/libs/shizuku-aidl-13.1.5.jar:$APP/build-manual/aar-libadb-android-3.1.1/classes.jar:$APP/build-manual/aar-spake2-android-2.2.1/classes.jar:$APP/build-manual/aar-conscrypt-android-2.5.3/classes.jar:$APP/libs/bcprov-jdk15to18-1.81.jar:$APP/libs/bcpkix-jdk15to18-1.81.jar:$APP/libs/bcutil-jdk15to18-1.81.jar:$APP/libs/annotation-1.9.1.jar
BUILD=$APP/build-manual
mkdir -p $BUILD/{gen,classes,dex,compiled,test-classes,lib-classes}
rm -rf $BUILD/gen $BUILD/classes $BUILD/dex $BUILD/compiled $BUILD/test-classes $BUILD/lib-classes
mkdir -p $BUILD/{gen,classes,dex,compiled,test-classes,lib-classes}

echo "== 1) 单元测试（JUnitCore） =="
javac -encoding UTF-8 -cp "$JUNIT" -d $BUILD/test-classes \
  $APP/app/src/main/java/com/uf/noroottoolbox/BlacklistLogic.java \
  $APP/app/src/main/java/com/uf/noroottoolbox/FloatBarLogic.java \
  $APP/app/src/main/java/com/uf/noroottoolbox/RedOneLogic.java \
  $APP/app/src/main/java/com/uf/noroottoolbox/MonitorLogic.java \
  $APP/app/src/test/java/com/uf/noroottoolbox/*.java
java -cp "$BUILD/test-classes:$JUNIT:$HAMCREST" org.junit.runner.JUnitCore \
  com.uf.noroottoolbox.BlacklistLogicTest \
  com.uf.noroottoolbox.FloatBarLogicTest \
  com.uf.noroottoolbox.RedOneLogicTest \
  com.uf.noroottoolbox.MonitorLogicTest

echo "== 2) aapt2 编译资源 =="
$BT/aapt2 compile --dir $APP/app/src/main/res -o $BUILD/compiled.zip
$BT/aapt2 link -o $BUILD/app-unaligned.apk \
  --manifest $APP/app/src/main/AndroidManifest.xml \
  -I "$AJAR" --java $BUILD/gen \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code 11 --version-name 2.2 \
  $BUILD/compiled.zip

echo "== 3) javac 编译全部源码 =="
javac -encoding UTF-8 -source 17 -target 17 -nowarn -cp "$AJAR:$LIBS" -d $BUILD/classes \
  $(find $BUILD/gen -name '*.java') \
  $(find $APP/app/src/main/java -name '*.java')

echo "== 4) 解出库 class 并 d8 生成 dex（bcprov 较大，可能多 dex） =="
cd $BUILD/lib-classes
jar xf $APP/libs/shizuku-api-13.1.5.jar
jar xf $APP/libs/shizuku-provider-13.1.5.jar
jar xf $APP/libs/shizuku-aidl-13.1.5.jar
jar xf $BUILD/aar-libadb-android-3.1.1/classes.jar
jar xf $BUILD/aar-spake2-android-2.2.1/classes.jar
jar xf $BUILD/aar-conscrypt-android-2.5.3/classes.jar
jar xf $APP/libs/bcprov-jdk15to18-1.81.jar
jar xf $APP/libs/bcpkix-jdk15to18-1.81.jar
jar xf $APP/libs/bcutil-jdk15to18-1.81.jar
jar xf $APP/libs/annotation-1.9.1.jar
# bcprov 里与安卓平台同名的 org.bouncycastle 旧类保留即可；删掉签名文件避免打包冲突
rm -rf META-INF/*.SF META-INF/*.RSA META-INF/*.DSA META-INF/versions module-info.class
cd $APP
$BT_D8/d8 --output $BUILD/dex --min-api 26 --lib "$AJAR" \
  $(find $BUILD/classes -name '*.class') \
  $(find $BUILD/lib-classes -name '*.class')

echo "== 5) 打包 dex 并签名 =="
cp $BUILD/app-unaligned.apk $BUILD/app.apk
python3 - "$BUILD/app.apk" "$BUILD/dex" "$BUILD" <<'PY'
import glob, os, sys, zipfile
apk, dexdir, build = sys.argv[1], sys.argv[2], sys.argv[3]
with zipfile.ZipFile(apk, 'a', zipfile.ZIP_DEFLATED) as z:
    for dex in sorted(glob.glob(os.path.join(dexdir, 'classes*.dex'))):
        z.write(dex, os.path.basename(dex))
        print("dex added", os.path.basename(dex))
    # 原生库：spake2 + conscrypt，arm64 与 v7a；.so 不压缩存放，zipalign -p 做页对齐
    for abi in ('arm64-v8a', 'armeabi-v7a'):
        for aar in ('aar-spake2-android-2.2.1', 'aar-conscrypt-android-2.5.3'):
            for so in sorted(glob.glob(os.path.join(build, aar, 'jni', abi, '*.so'))):
                z.write(so, 'lib/%s/%s' % (abi, os.path.basename(so)),
                        compress_type=zipfile.ZIP_STORED)
                print("so added", abi, os.path.basename(so))
PY
PW=$(cat "${KEYSTORE_PASSWORD_FILE:-./keystore-password.txt}")
$BT/zipalign -f -p 4 $BUILD/app.apk $BUILD/app-aligned.apk
$BT/apksigner sign --ks ${KEYSTORE:-./release.keystore} \
  --ks-key-alias noroottoolbox --ks-pass "pass:$PW" --key-pass "pass:$PW" \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out ~/workspace/noroot-toolbox.apk $BUILD/app-aligned.apk

cp ~/workspace/noroot-toolbox.apk ~/workspace/noroottoolbox-v22.apk
cp ~/workspace/noroot-toolbox.apk ~/workspace/quhongyi-v22.apk

echo "== 6) 验证 =="
# dex 完整性：Shizuku 引用的 moe.shizuku.server.* 必须真实在 dex 里（v1.1 漏打导致启动闪退）
for cls in IShizukuService IShizukuApplication IRemoteProcess IShizukuServiceConnection; do
  if ! $BT/dexdump -f $BUILD/dex/classes.dex | grep -q "Class descriptor  : 'Lmoe/shizuku/server/$cls;'"; then
    echo "MISSING DEX CLASS: moe.shizuku.server.$cls"; exit 1
  fi
done
echo "dex moe.shizuku.server.* classes present"
for cls in MainActivity AdbSelfConnect StatusBarOverlayService StatusBarOverlayView FloatBarLogic RedOneLogic MonitorLogic; do
  if ! $BT/dexdump -f $BUILD/dex/classes.dex | grep -q "Class descriptor  : 'Lcom/uf/noroottoolbox/$cls;'"; then
    echo "MISSING DEX CLASS: com.uf.noroottoolbox.$cls"; exit 1
  fi
done
echo "dex app classes present"
# 自配对依赖类必须在某个 dex 里（多 dex 时逐个查）
for desc in "Lio/github/muntashirakon/adb/AbsAdbConnectionManager;" "Lorg/conscrypt/OpenSSLProvider;" "Lorg/bouncycastle/jce/provider/BouncyCastleProvider;"; do
  found=0
  for dex in $BUILD/dex/classes*.dex; do
    if $BT/dexdump -f $dex | grep -q "Class descriptor  : '$desc'"; then found=1; break; fi
  done
  if [ $found -eq 0 ]; then echo "MISSING DEX CLASS: $desc"; exit 1; fi
done
echo "dex adb-self-connect dependency classes present"
unzip -l ~/workspace/noroot-toolbox.apk | grep -E "lib/(arm64-v8a|armeabi-v7a)/.*\.so|classes.*\.dex"
$BT/aapt2 dump badging ~/workspace/noroot-toolbox.apk | head -5
$BT/apksigner verify --verbose --print-certs ~/workspace/noroot-toolbox.apk
ls -l ~/workspace/noroot-toolbox.apk
sha256sum ~/workspace/noroot-toolbox.apk
echo BUILD_OK

package com.uf.noroottoolbox;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.Build;

import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.conscrypt.OpenSSLProvider;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Security;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.muntashirakon.adb.AbsAdbConnectionManager;
import io.github.muntashirakon.adb.AdbStream;
import io.github.muntashirakon.adb.android.AdbMdns;

/**
 * 内置无线调试自配对：应用自己连接本机 adbd，不用装/不用打开 Shizuku。
 *
 * 原理与揪咪/LADB 相同：Android 11+ 无线调试的 adbd 在本机监听 TLS 端口，
 * 首次用 6 位配对码做一次 SPAKE2 配对（libadb-android 实现），之后凭
 * 本应用私有目录里保存的 RSA 密钥直接连接。只连 127.0.0.1，mDNS 发现到
 * 的端口也只接受本机地址，避免误连局域网里别人的设备。
 *
 * 所有方法都是阻塞调用，必须在后台线程执行。
 */
public final class AdbSelfConnect {

    private static Manager manager;
    private static boolean conscryptInstalled = false;

    private AdbSelfConnect() {}

    private static final class Manager extends AbsAdbConnectionManager {
        private final PrivateKey privateKey;
        private final Certificate certificate;

        Manager(Context context) throws Exception {
            setApi(Build.VERSION.SDK_INT);
            setHostAddress("127.0.0.1");
            File dir = new File(context.getFilesDir(), "adb");
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            File keyFile = new File(dir, "private.key");
            File certFile = new File(dir, "cert.der");
            PrivateKey key = readPrivateKey(keyFile);
            Certificate cert = readCertificate(certFile);
            if (key == null || cert == null) {
                KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
                gen.initialize(2048, new SecureRandom());
                KeyPair pair = gen.generateKeyPair();
                key = pair.getPrivate();
                cert = selfSignedCertificate(pair);
                writeFile(keyFile, key.getEncoded());
                writeFile(certFile, cert.getEncoded());
            }
            privateKey = key;
            certificate = cert;
        }

        @Override
        protected PrivateKey getPrivateKey() {
            return privateKey;
        }

        @Override
        protected Certificate getCertificate() {
            return certificate;
        }

        @Override
        protected String getDeviceName() {
            return "quhongyi";
        }
    }

    private static synchronized Manager manager(Context context) throws Exception {
        if (!conscryptInstalled) {
            // libadb 的 TLS 1.3 / 配对握手需要 Conscrypt
            Security.insertProviderAt(new OpenSSLProvider(), 1);
            conscryptInstalled = true;
        }
        if (manager == null) {
            manager = new Manager(context.getApplicationContext());
        }
        return manager;
    }

    public static boolean isConnected(Context context) {
        try {
            return manager != null && manager.isConnected();
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 已配对过时直接连接：mDNS 找本机 _adb-tls-connect._tcp 端口，连 127.0.0.1。
     * 无线调试没开或没配对过会返回 false。
     */
    public static boolean connect(Context context) {
        try {
            Manager m = manager(context);
            if (m.isConnected()) return true;
            int port = discoverLocalPort(context, AdbMdns.SERVICE_TYPE_TLS_CONNECT, 6000);
            if (port <= 0) return false;
            return m.connect("127.0.0.1", port);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 首次配对：pairingPort &lt;= 0 时用 mDNS 自动发现配对端口；
     * 配对成功后顺带连接。返回 null 表示成功，否则是给用户看的失败原因。
     */
    public static String pairAndConnect(Context context, String pairingCode, int pairingPort) {
        try {
            Manager m = manager(context);
            int port = pairingPort;
            if (port <= 0) {
                port = discoverLocalPort(context, AdbMdns.SERVICE_TYPE_TLS_PAIRING, 8000);
            }
            if (port <= 0) {
                return "没找到配对端口。确认无线调试已开、已点「使用配对码配对设备」，"
                        + "配对弹窗别关，再重试；或把弹窗里的端口手动填进来。";
            }
            boolean paired = m.pair("127.0.0.1", port, pairingCode);
            if (!paired) {
                return "配对没成功，多半是配对码过期或输错。重新点「使用配对码配对设备」拿新码再试。";
            }
            if (connect(context)) return null;
            return "配对成功，但连接没建立。确认无线调试还开着，再点「自己连接」试一次。";
        } catch (Throwable t) {
            String msg = t.getMessage();
            return "配对失败：" + t.getClass().getSimpleName()
                    + (msg != null ? " " + msg : "")
                    + "。配对码弹窗切到后台可能会失效，重新拿码再试。";
        }
    }

    /** 经自配对 ADB 执行 shell 命令，返回合并输出；未连接/失败返回 null。 */
    public static String shell(Context context, String command) {
        try {
            Manager m = manager(context);
            if (!m.isConnected() && !connect(context)) return null;
            AdbStream stream = m.openStream("shell:" + command);
            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                Thread reader = new Thread(() -> {
                    try (InputStream in = stream.openInputStream()) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) > 0) {
                            out.write(buf, 0, n);
                        }
                    } catch (Throwable ignored) {
                    }
                });
                reader.setDaemon(true);
                reader.start();
                reader.join(20000);
                if (reader.isAlive()) {
                    try { stream.close(); } catch (Throwable ignored) {}
                    reader.join(2000);
                }
                return out.toString(StandardCharsets.UTF_8.name()).trim();
            } finally {
                try { stream.close(); } catch (Throwable ignored) {}
            }
        } catch (Throwable t) {
            return null;
        }
    }

    /** mDNS 发现本机 adbd 端口；只接受本机地址的广播。找不到返回 -1。 */
    private static int discoverLocalPort(Context context, String serviceType, long timeoutMs) {
        Set<String> local = localAddresses();
        AtomicInteger foundPort = new AtomicInteger(-1);
        CountDownLatch latch = new CountDownLatch(1);
        AdbMdns mdns = new AdbMdns(context.getApplicationContext(), serviceType,
                (hostAddress, port) -> {
                    if (hostAddress != null && port > 0
                            && (hostAddress.isLoopbackAddress()
                            || local.contains(hostAddress.getHostAddress()))) {
                        foundPort.set(port);
                        latch.countDown();
                    }
                });
        WifiManager.MulticastLock lock = null;
        try {
            WifiManager wifi = (WifiManager) context.getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            if (wifi != null) {
                lock = wifi.createMulticastLock("quhongyi-adb-mdns");
                lock.setReferenceCounted(false);
                lock.acquire();
            }
        } catch (Throwable ignored) {
        }
        try {
            mdns.start();
            latch.await(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (Throwable ignored) {
        } finally {
            try { mdns.stop(); } catch (Throwable ignored) {}
            try { if (lock != null && lock.isHeld()) lock.release(); }
            catch (Throwable ignored) {}
        }
        return foundPort.get();
    }

    private static Set<String> localAddresses() {
        Set<String> result = new HashSet<>();
        result.add("127.0.0.1");
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                for (InetAddress addr : Collections.list(ni.getInetAddresses())) {
                    result.add(addr.getHostAddress());
                }
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    // ---------- 密钥与自签名证书（应用私有目录） ----------

    private static PrivateKey readPrivateKey(File file) {
        try {
            if (!file.exists()) return null;
            byte[] bytes = readFile(file);
            return KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(bytes));
        } catch (Throwable t) {
            return null;
        }
    }

    private static Certificate readCertificate(File file) {
        try {
            if (!file.exists()) return null;
            try (InputStream in = new FileInputStream(file)) {
                return CertificateFactory.getInstance("X.509").generateCertificate(in);
            }
        } catch (Throwable t) {
            return null;
        }
    }

    private static Certificate selfSignedCertificate(KeyPair pair) throws Exception {
        BouncyCastleProvider bc = new BouncyCastleProvider();
        X500Name subject = new X500Name("CN=quhongyi");
        long now = System.currentTimeMillis();
        Date notBefore = new Date(now - 86400000L);
        Date notAfter = new Date(now + 10L * 365 * 86400000L);
        SubjectPublicKeyInfo pubInfo = SubjectPublicKeyInfo.getInstance(
                pair.getPublic().getEncoded());
        X509v3CertificateBuilder builder = new X509v3CertificateBuilder(
                subject,
                BigInteger.valueOf(new SecureRandom().nextInt() & Integer.MAX_VALUE),
                notBefore, notAfter, subject, pubInfo);
        ContentSigner signer = new JcaContentSignerBuilder("SHA256withRSA")
                .setProvider(bc).build(pair.getPrivate());
        X509CertificateHolder holder = builder.build(signer);
        return new JcaX509CertificateConverter().setProvider(bc).getCertificate(holder);
    }

    private static byte[] readFile(File file) throws Exception {
        try (InputStream in = new FileInputStream(file);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    private static void writeFile(File file, byte[] bytes) throws Exception {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(bytes);
        }
    }
}

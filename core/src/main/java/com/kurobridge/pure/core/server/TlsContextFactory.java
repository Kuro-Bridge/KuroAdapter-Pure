// 原生 TLS 上下文加载器：支持 Keystore（PKCS12/JKS）与 PEM（X.509 证书链 + PKCS#8 私钥），零第三方加密依赖
package com.kurobridge.pure.core.server;

import com.kurobridge.pure.core.business.ConfigException;
import com.kurobridge.pure.core.business.PureConfig;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;
import java.util.Collection;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

/**
 * 基于 {@link PureConfig.WsTlsConfig} 构建 JDK {@link SSLContext}（供 {@link PureWsServer} 启用
 * {@code DefaultSSLWebSocketServerFactory}）。
 *
 * <p>未启用时返回 {@code null}；启用但配置非法、证书缺失、密码错误或格式不受支持时立即抛出
 * {@link ConfigException}（fail-fast 指路）。
 */
public final class TlsContextFactory {

    private static final String PEM_PRIVATE_KEY_HEADER = "-----BEGIN PRIVATE KEY-----";
    private static final String PEM_PRIVATE_KEY_FOOTER = "-----END PRIVATE KEY-----";
    private static final String PEM_RSA_PRIVATE_KEY_HEADER = "-----BEGIN RSA PRIVATE KEY-----";
    private static final String PEM_EC_PRIVATE_KEY_HEADER = "-----BEGIN EC PRIVATE KEY-----";
    private static final String[] KEY_ALGORITHMS = {"RSA", "EC", "DSA"};

    private TlsContextFactory() {}

    /**
     * 按配置创建 SSLContext；未启用返回 {@code null}。
     *
     * @param tls TLS 配置段（允许 null，视作未启用）
     * @param baseDir 相对路径解析基准目录（通常为插件数据目录；允许 null，使用当前工作目录）
     */
    public static SSLContext create(PureConfig.WsTlsConfig tls, Path baseDir) {
        if (tls == null || !tls.enabled()) {
            return null;
        }
        if (tls.isPemMode()) {
            return createFromPem(tls, baseDir);
        }
        return createFromKeystore(tls, baseDir);
    }

    private static SSLContext createFromKeystore(PureConfig.WsTlsConfig tls, Path baseDir) {
        if (tls.keystorePath() == null || tls.keystorePath().isEmpty()) {
            throw new ConfigException("TLS 已启用但缺少 ws.tls.keystorePath（或改用 certPath+keyPath PEM 模式）");
        }
        if (tls.keystorePassword() == null) {
            throw new ConfigException("TLS 已启用（keystore 模式）但缺少 ws.tls.keystorePassword");
        }
        Path keystoreFile = resolvePath(baseDir, tls.keystorePath());
        if (!Files.isRegularFile(keystoreFile)) {
            throw new ConfigException(
                    String.format("TLS 证书库文件不存在：%s——请检查 ws.tls.keystorePath 配置并确保文件可读", keystoreFile));
        }

        char[] storePass = tls.keystorePassword().toCharArray();
        char[] keyPass = tls.keyPassword() != null ? tls.keyPassword().toCharArray() : storePass;
        String storeType = tls.keystoreType();
        try {
            KeyStore keyStore = KeyStore.getInstance(storeType);
            try (InputStream in = Files.newInputStream(keystoreFile)) {
                keyStore.load(in, storePass);
            }
            return buildSslContext(keyStore, keyPass);
        } catch (IOException | GeneralSecurityException failure) {
            throw new ConfigException(
                    String.format(
                            "TLS 证书库加载失败（%s，类型=%s）：%s——请核对证书路径、keystoreType 与 keystorePassword/keyPassword",
                            keystoreFile, storeType, failure.getMessage()),
                    failure);
        }
    }

    private static SSLContext createFromPem(PureConfig.WsTlsConfig tls, Path baseDir) {
        if (tls.certPath() == null
                || tls.certPath().isEmpty()
                || tls.keyPath() == null
                || tls.keyPath().isEmpty()) {
            throw new ConfigException("TLS 已启用（PEM 模式）但缺少 ws.tls.certPath 或 ws.tls.keyPath");
        }
        Path certFile = resolvePath(baseDir, tls.certPath());
        Path keyFile = resolvePath(baseDir, tls.keyPath());
        if (!Files.isRegularFile(certFile)) {
            throw new ConfigException(String.format("TLS PEM 证书文件不存在：%s——请检查 ws.tls.certPath", certFile));
        }
        if (!Files.isRegularFile(keyFile)) {
            throw new ConfigException(String.format("TLS PEM 私钥文件不存在：%s——请检查 ws.tls.keyPath", keyFile));
        }

        try {
            byte[] certBytes = Files.readAllBytes(certFile);
            CertificateFactory certFactory = CertificateFactory.getInstance("X.509");
            Collection<? extends Certificate> certs;
            try (InputStream in = new ByteArrayInputStream(certBytes)) {
                certs = certFactory.generateCertificates(in);
            }
            if (certs.isEmpty()) {
                throw new ConfigException(String.format("TLS PEM 证书文件未包含任何有效 X.509 证书：%s", certFile));
            }

            String keyPem = new String(Files.readAllBytes(keyFile), StandardCharsets.UTF_8);
            PrivateKey privateKey = parsePkcs8PrivateKey(keyPem, keyFile);

            KeyStore keyStore = KeyStore.getInstance(PureConfig.WsTlsConfig.DEFAULT_KEYSTORE_TYPE);
            char[] ephemeralPass = new char[0];
            keyStore.load(null, ephemeralPass);
            keyStore.setKeyEntry("server", privateKey, ephemeralPass, certs.toArray(new Certificate[0]));
            return buildSslContext(keyStore, ephemeralPass);
        } catch (ConfigException configFailure) {
            throw configFailure;
        } catch (IOException | GeneralSecurityException failure) {
            throw new ConfigException(
                    String.format("TLS PEM 证书/私钥加载失败（cert=%s, key=%s）：%s", certFile, keyFile, failure.getMessage()),
                    failure);
        }
    }

    private static PrivateKey parsePkcs8PrivateKey(String pem, Path keyFile) {
        if (pem.contains(PEM_RSA_PRIVATE_KEY_HEADER) || pem.contains(PEM_EC_PRIVATE_KEY_HEADER)) {
            throw new ConfigException(String.format(
                    "TLS PEM 私钥格式不受支持（%s）：检测到传统 PKCS#1/SEC1 私钥，请先转换为 PKCS#8 无加密格式"
                            + "（openssl pkcs8 -topk8 -nocrypt -in key.pem -out key-pkcs8.pem）或改用 PKCS12 证书库",
                    keyFile));
        }
        int begin = pem.indexOf(PEM_PRIVATE_KEY_HEADER);
        int end = pem.indexOf(PEM_PRIVATE_KEY_FOOTER);
        if (begin < 0 || end < 0 || end <= begin) {
            throw new ConfigException(
                    String.format("TLS PEM 私钥文件缺少合法的 PKCS#8 头尾标记（-----BEGIN PRIVATE KEY-----）：%s", keyFile));
        }
        String base64Body =
                pem.substring(begin + PEM_PRIVATE_KEY_HEADER.length(), end).replaceAll("\\s+", "");
        byte[] der;
        try {
            der = Base64.getMimeDecoder().decode(base64Body);
        } catch (IllegalArgumentException invalidBase64) {
            throw new ConfigException(String.format("TLS PEM 私钥 Base64 解码失败：%s", keyFile), invalidBase64);
        }
        PKCS8EncodedKeySpec keySpec = new PKCS8EncodedKeySpec(der);
        GeneralSecurityException lastFailure = null;
        for (String algorithm : KEY_ALGORITHMS) {
            try {
                return KeyFactory.getInstance(algorithm).generatePrivate(keySpec);
            } catch (GeneralSecurityException mismatch) {
                lastFailure = mismatch;
            }
        }
        throw new ConfigException(String.format("TLS PEM 私钥无法解析为 RSA/EC/DSA PKCS#8 密钥：%s", keyFile), lastFailure);
    }

    private static SSLContext buildSslContext(KeyStore keyStore, char[] keyPass) throws GeneralSecurityException {
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(keyStore, keyPass);
        SSLContext sslContext = SSLContext.getInstance("TLS");
        sslContext.init(kmf.getKeyManagers(), null, null);
        return sslContext;
    }

    private static Path resolvePath(Path baseDir, String rawPath) {
        Path path = Paths.get(rawPath);
        return baseDir != null ? baseDir.resolve(path) : path;
    }
}

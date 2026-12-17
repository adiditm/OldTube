package com.oldtube.app.net;

import android.content.Context;
import android.util.Log;

import com.oldtube.app.R;

import org.conscrypt.Conscrypt;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.InputStream;
import java.security.KeyStore;
import java.security.Provider;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

import okhttp3.Cache;
import okhttp3.CipherSuite;
import okhttp3.ConnectionSpec;
import okhttp3.OkHttpClient;
import okhttp3.TlsVersion;

/**
 * Provides an OkHttp 3.12.13 client configured with Conscrypt TLS 1.2/1.3
 * and bundled modern Root CAs so HTTPS works reliably on Android 4.4 KitKat.
 */
public final class NetworkClient {

    private static final String TAG = "NetworkClient";
    private static volatile OkHttpClient client;

    private NetworkClient() {}

    public static void init(Context context) {
        if (client != null) {
            return;
        }
        synchronized (NetworkClient.class) {
            if (client != null) {
                return;
            }
            client = buildClient(context.getApplicationContext());
        }
    }

    public static OkHttpClient getClient() {
        if (client == null) {
            throw new IllegalStateException("NetworkClient.init(context) must be called first");
        }
        return client;
    }

    private static OkHttpClient buildClient(Context context) {
        File cacheDir = new File(context.getCacheDir(), "http_cache");
        OkHttpClient.Builder builder = new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .cache(new Cache(cacheDir, 10L * 1024L * 1024L));

        try {
            X509TrustManager compositeTrustManager = buildCompositeTrustManager(context);
            Provider conscryptProvider = Conscrypt.newProvider();
            SSLContext sslContext = SSLContext.getInstance("TLS", conscryptProvider);
            sslContext.init(null, new TrustManager[]{compositeTrustManager}, null);
            SSLSocketFactory sslSocketFactory = sslContext.getSocketFactory();

            builder.sslSocketFactory(sslSocketFactory, compositeTrustManager);

            ConnectionSpec modernTls = new ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
                    .tlsVersions(TlsVersion.TLS_1_3, TlsVersion.TLS_1_2)
                    .cipherSuites(
                            CipherSuite.TLS_AES_128_GCM_SHA256,
                            CipherSuite.TLS_AES_256_GCM_SHA384,
                            CipherSuite.TLS_CHACHA20_POLY1305_SHA256,
                            CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256,
                            CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256,
                            CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_256_GCM_SHA384,
                            CipherSuite.TLS_ECDHE_RSA_WITH_AES_256_GCM_SHA384,
                            CipherSuite.TLS_ECDHE_ECDSA_WITH_CHACHA20_POLY1305_SHA256,
                            CipherSuite.TLS_ECDHE_RSA_WITH_CHACHA20_POLY1305_SHA256,
                            CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_CBC_SHA,
                            CipherSuite.TLS_ECDHE_RSA_WITH_AES_256_CBC_SHA
                    )
                    .build();

            builder.connectionSpecs(Arrays.asList(
                    modernTls,
                    ConnectionSpec.COMPATIBLE_TLS,
                    ConnectionSpec.CLEARTEXT
            ));
        } catch (Throwable t) {
            Log.e(TAG, "Failed to configure Conscrypt TLS, falling back to default", t);
        }

        return builder.build();
    }

    private static X509TrustManager buildCompositeTrustManager(Context context) throws Exception {
        List<X509TrustManager> managers = new ArrayList<>();

        // 1. Bundled modern Root CAs (GTS Root R1-R4, ISRG Root X1)
        try (InputStream raw = new BufferedInputStream(context.getResources().openRawResource(R.raw.modern_roots))) {
            CertificateFactory cf = CertificateFactory.getInstance("X.509");
            KeyStore customKeyStore = KeyStore.getInstance(KeyStore.getDefaultType());
            customKeyStore.load(null, null);

            int index = 0;
            for (Certificate cert : cf.generateCertificates(raw)) {
                customKeyStore.setCertificateEntry("modern_root_" + (index++), cert);
            }

            TrustManagerFactory customTmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            customTmf.init(customKeyStore);
            for (TrustManager tm : customTmf.getTrustManagers()) {
                if (tm instanceof X509TrustManager) {
                    managers.add((X509TrustManager) tm);
                }
            }
        }

        // 2. Android system Root CAs
        TrustManagerFactory systemTmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        systemTmf.init((KeyStore) null);
        for (TrustManager tm : systemTmf.getTrustManagers()) {
            if (tm instanceof X509TrustManager) {
                managers.add((X509TrustManager) tm);
            }
        }

        return new CompositeX509TrustManager(managers);
    }

    /**
     * Delegates trust checks to a list of X509TrustManagers, succeeding if any accepts the chain.
     */
    private static final class CompositeX509TrustManager implements X509TrustManager {
        private final List<X509TrustManager> trustManagers;

        CompositeX509TrustManager(List<X509TrustManager> trustManagers) {
            this.trustManagers = trustManagers;
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            CertificateException last = null;
            for (X509TrustManager tm : trustManagers) {
                try {
                    tm.checkClientTrusted(chain, authType);
                    return;
                } catch (CertificateException e) {
                    last = e;
                }
            }
            if (last != null) throw last;
            throw new CertificateException("No trust managers available");
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            CertificateException last = null;
            for (X509TrustManager tm : trustManagers) {
                try {
                    tm.checkServerTrusted(chain, authType);
                    return;
                } catch (CertificateException e) {
                    last = e;
                }
            }
            if (last != null) throw last;
            throw new CertificateException("No trust managers available");
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            List<X509Certificate> certs = new ArrayList<>();
            for (X509TrustManager tm : trustManagers) {
                Collections.addAll(certs, tm.getAcceptedIssuers());
            }
            return certs.toArray(new X509Certificate[0]);
        }
    }
}

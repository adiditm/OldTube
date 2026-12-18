package com.oldtube.app;

import android.content.Context;
import android.util.Log;

import androidx.multidex.MultiDex;
import androidx.multidex.MultiDexApplication;

import com.bumptech.glide.Glide;
import com.bumptech.glide.integration.okhttp3.OkHttpUrlLoader;
import com.bumptech.glide.load.model.GlideUrl;
import com.oldtube.app.audio.SevenBandEqAudioProcessor;
import com.oldtube.app.net.NetworkClient;
import com.oldtube.app.net.OkHttpDownloader;

import org.conscrypt.Conscrypt;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.localization.ContentCountry;
import org.schabi.newpipe.extractor.localization.Localization;

import java.io.InputStream;
import java.security.Security;
import java.util.Locale;

/**
 * Application entry point optimized for Android 4.4 KitKat (API 19).
 * Installs Conscrypt TLS 1.2/1.3 provider, modern root CAs, and initializes NewPipeExtractor.
 */
public class OldTubeApp extends MultiDexApplication {

    private static final String TAG = "OldTubeApp";
    private static OldTubeApp instance;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        MultiDex.install(this);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;

        try {
            Security.insertProviderAt(Conscrypt.newProvider(), 1);
        } catch (Throwable t) {
            Log.w(TAG, "Failed to install Conscrypt provider", t);
        }

        NetworkClient.init(this);
        SevenBandEqAudioProcessor.getInstance().loadFromPrefs(this);

        // Route Glide image loading through our Conscrypt + modern-CA OkHttp client
        try {
            Glide.get(this).getRegistry().replace(
                    GlideUrl.class,
                    InputStream.class,
                    new OkHttpUrlLoader.Factory(NetworkClient.getClient())
            );
        } catch (Throwable t) {
            Log.w(TAG, "Failed to register Glide OkHttp loader", t);
        }

        Locale sysLoc = Locale.getDefault();
        String country = (sysLoc.getCountry() != null && !sysLoc.getCountry().isEmpty())
                ? sysLoc.getCountry()
                : "US";
        NewPipe.init(
                new OkHttpDownloader(NetworkClient.getClient()),
                new Localization("en", country),
                new ContentCountry(country)
        );
    }

    public static OldTubeApp getInstance() {
        return instance;
    }

    public static String str(int resId) {
        return instance != null ? instance.getString(resId) : "";
    }

    public static String str(int resId, Object... args) {
        return instance != null ? instance.getString(resId, args) : "";
    }
}

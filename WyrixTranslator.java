package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.LruCache;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.tgnet.TLRPC;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import app.nekogram.translator.AndroidTranslatorConfig;
import app.nekogram.translator.BaseTranslator;
import app.nekogram.translator.GoogleAppTranslator;
import app.nekogram.translator.MicrosoftTranslator;
import app.nekogram.translator.YandexTranslator;
import app.nekogram.translator.exception.Http429Exception;
import okhttp3.OkHttpClient;

/**
 * WXGRAM translation services. Messages are translated in parallel, like Nekogram does.
 * Google, Yandex and Microsoft come from Nekogram's translator library and need no key.
 * If the chosen service fails, text is NOT sent to a different one.
 */
public class WyrixTranslator {

    public static final int GOOGLE = 0;
    public static final int DEEPL = 1;
    public static final int MICROSOFT = 2;
    public static final int LIBRE = 3;
    public static final int LINGVA = 4;
    public static final int YANDEX = 5;
    public static final String[] NAMES = {"Google", "DeepL", "Microsoft", "LibreTranslate", "Lingva", "Yandex"};

    private static final ExecutorService pool = Executors.newFixedThreadPool(8);
    private static final LruCache<String, TLRPC.TL_textWithEntities> cache = new LruCache<>(1000);
    private static boolean libraryReady;

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("wyrix", Context.MODE_PRIVATE);
    }

    public static boolean needsSetup(int provider) {
        return provider == DEEPL || provider == LIBRE || provider == LINGVA;
    }

    public static int provider() {
        int p = prefs().getInt("translate_provider", GOOGLE);
        return p >= 0 && p < NAMES.length ? p : GOOGLE;
    }

    public static void setProvider(int provider) {
        prefs().edit().putInt("translate_provider", provider).apply();
    }

    public static String get(int provider, String field) {
        return prefs().getString("translate_" + provider + "_" + field, "").trim();
    }

    public static void set(int provider, String field, String value) {
        prefs().edit().putString("translate_" + provider + "_" + field, value.trim()).apply();
    }

    /** done runs on the UI thread with (translation or null, rate limited). */
    public static void translate(TLRPC.TL_textWithEntities source, String toLng, Utilities.Callback2<TLRPC.TL_textWithEntities, Boolean> done) {
        final int provider = provider();
        final String cacheKey = provider + "|" + toLng + "|" + source.text + "|" + (source.entities == null ? 0 : source.entities.hashCode());
        final TLRPC.TL_textWithEntities cached = cache.get(cacheKey);
        if (cached != null) {
            AndroidUtilities.runOnUIThread(() -> done.run(cached, false));
            return;
        }
        pool.execute(() -> {
            TLRPC.TL_textWithEntities result = null;
            boolean rateLimit = false;
            for (int attempt = 0; attempt < 2 && result == null; attempt++) {
                try {
                    if (attempt > 0) Thread.sleep(3000);
                    result = run(provider, source, toLng);
                    rateLimit = false;
                } catch (RateLimit | Http429Exception e) {
                    rateLimit = true;
                } catch (Exception e) {
                    FileLog.e(e);
                    break;
                }
            }
            if (result != null) cache.put(cacheKey, result);
            final TLRPC.TL_textWithEntities finalResult = result;
            final boolean finalRateLimit = rateLimit;
            AndroidUtilities.runOnUIThread(() -> done.run(finalResult, finalRateLimit));
        });
    }

    private static TLRPC.TL_textWithEntities run(int provider, TLRPC.TL_textWithEntities source, String lang) throws Exception {
        if (provider == GOOGLE || provider == MICROSOFT || provider == YANDEX) {
            return withLibrary(provider, source, lang);
        }
        // these services get plain text, so bold and links are not kept
        TLRPC.TL_textWithEntities result = new TLRPC.TL_textWithEntities();
        result.text = request(provider, source.text, lang);
        return result;
    }

    private static TLRPC.TL_textWithEntities withLibrary(int provider, TLRPC.TL_textWithEntities source, String lang) throws Exception {
        synchronized (WyrixTranslator.class) {
            if (!libraryReady) {
                AndroidTranslatorConfig.setOkhttpClient(new OkHttpClient.Builder()
                        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build());
                libraryReady = true;
            }
        }
        BaseTranslator translator = provider == MICROSOFT ? MicrosoftTranslator.INSTANCE
                : provider == YANDEX ? YandexTranslator.INSTANCE : GoogleAppTranslator.INSTANCE;
        String target = lang.replace('_', '-');
        if (!translator.supportLanguage(target)) target = target.split("-")[0];
        if (target.equals("nb")) target = "no";
        if (target.equals("zh")) target = "zh-CN";

        TranslationEntities.Format format = provider == GOOGLE ? TranslationEntities.Format.BARE : TranslationEntities.Format.ID;
        ArrayList<TLRPC.TL_textWithEntities> parts = TranslationEntities.split(source, 4000);
        TLRPC.TL_textWithEntities[] translated = new TLRPC.TL_textWithEntities[parts.size()];
        for (int i = 0; i < translated.length; i++) {
            String encoded = TranslationEntities.encode(parts.get(i), format);
            String answer = translator.translateSync(encoded, null, target).getTranslation();
            translated[i] = TranslationEntities.decode(parts.get(i), answer, format);
        }
        return TranslationEntities.join(translated);
    }

    private static class RateLimit extends Exception {
    }

    private static String request(int provider, String text, String lang) throws Exception {
        final String key = get(provider, "key");
        final String base = lang.toLowerCase(Locale.US).split("[-_]")[0];
        if (provider == DEEPL) {
            if (key.isEmpty()) throw new IllegalStateException("DeepL key missing");
            String target = base.toUpperCase(Locale.US);
            if (base.equals("en")) target = "EN-US";
            if (base.equals("pt")) target = "PT-BR";
            if (base.equals("no")) target = "NB";
            // keys of the free plan end in ":fx" and use another host
            String host = key.endsWith(":fx") ? "https://api-free.deepl.com" : "https://api.deepl.com";
            JSONObject body = new JSONObject().put("text", new JSONArray().put(text)).put("target_lang", target);
            String response = http(host + "/v2/translate", body.toString(), "Authorization", "DeepL-Auth-Key " + key);
            return new JSONObject(response).getJSONArray("translations").getJSONObject(0).getString("text");
        }
        String server = get(provider, "url");
        while (server.endsWith("/")) server = server.substring(0, server.length() - 1);
        if (!server.startsWith("https://")) throw new IllegalStateException("Server address must start with https://");
        if (provider == LIBRE) {
            JSONObject body = new JSONObject().put("q", text).put("source", "auto").put("target", base).put("format", "text");
            if (!key.isEmpty()) body.put("api_key", key);
            return new JSONObject(http(server + "/translate", body.toString())).getString("translatedText");
        }
        return new JSONObject(http(server + "/api/v1/auto/" + base + "/" + Uri.encode(text), null)).getString("translation");
    }

    private static String http(String url, String body, String... headers) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(10000);
            c.setReadTimeout(20000);
            // never follow redirects: they could carry the API key or message elsewhere
            c.setInstanceFollowRedirects(false);
            for (int i = 0; i + 1 < headers.length; i += 2) {
                if (!headers[i + 1].isEmpty()) c.setRequestProperty(headers[i], headers[i + 1]);
            }
            if (body != null) {
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                try (OutputStream out = c.getOutputStream()) {
                    out.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }
            int code = c.getResponseCode();
            if (code == 429) throw new RateLimit();
            if (code != 200) throw new IllegalStateException("Translation service returned HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                for (int n; (n = in.read(buffer)) != -1; ) bytes.write(buffer, 0, n);
                return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            c.disconnect();
        }
    }
}

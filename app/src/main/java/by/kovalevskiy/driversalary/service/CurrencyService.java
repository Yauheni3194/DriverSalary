package by.kovalevskiy.driversalary.service;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CurrencyService {

    public interface OnRatesUpdatedListener {
        void onSuccess(double eur, double usd, double rubPer100);
        void onError(String message);
    }

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static void fetchNbrbRates(SettingsManager settings, OnRatesUpdatedListener listener) {
        executor.execute(() -> {
            try {
                double eur = fetchSingleRate("https://api.nbrb.by/exrates/rates/EUR?parammode=2");
                double usd = fetchSingleRate("https://api.nbrb.by/exrates/rates/USD?parammode=2");
                double rub100 = fetchSingleRate("https://api.nbrb.by/exrates/rates/RUB?parammode=2");

                settings.setRateToByn("EUR", eur);
                settings.setRateToByn("USD", usd);
                settings.setRateToByn("RUB", rub100 / 100.0);
                settings.setRatesLastUpdated("НБРБ от " + LocalDate.now());

                mainHandler.post(() -> listener.onSuccess(eur, usd, rub100));
            } catch (Exception e) {
                mainHandler.post(() -> listener.onError("Не удалось загрузить курсы (проверьте интернет)"));
            }
        });
    }

    private static double fetchSingleRate(String urlStr) throws Exception {
        URL url = new URL(urlStr);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setConnectTimeout(7000);
        conn.setReadTimeout(7000);
        conn.setRequestMethod("GET");

        if (conn.getResponseCode() != 200) {
            throw new RuntimeException("HTTP " + conn.getResponseCode());
        }

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
            JSONObject json = new JSONObject(sb.toString());
            return json.getDouble("Cur_OfficialRate");
        } finally {
            conn.disconnect();
        }
    }
}
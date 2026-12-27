package by.kovalevskiy.driversalary.service;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

import java.util.concurrent.TimeUnit;

public class LicenseManager {

    private static final String PREFS_NAME = "driver_license_prefs";
    private static final String KEY_ACTIVATED_GEN = "activated_generation";
    private static final String KEY_TRIAL_START_PREFIX = "trial_start_gen_";
    private static final String KEY_MAX_TIME_SEEN = "max_time_seen";

    // ПОКОЛЕНИЕ ВЕРСИИ:
    // Сейчас = 1. Когда в будущем выпустишь крупное платное обновление (v2.0),
    // просто поменяй эту цифру на 2 — у всех заново пойдут 45 дней теста.
    public static final int CURRENT_GENERATION = 1;

    private static final int TRIAL_DAYS = 45;
    private static final long SECRET_MULTIPLIER = 73915L;

    private final Context context;
    private final SharedPreferences prefs;

    public LicenseManager(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = this.context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    // Куплена ли текущая версия навсегда
    public boolean isActivated() {
        return prefs.getInt(KEY_ACTIVATED_GEN, 0) >= CURRENT_GENERATION;
    }

    // Можно ли пользоваться приложением (либо куплено, либо идут 45 дней триала)
    public boolean hasAccess() {
        if (isActivated()) return true;
        return getRemainingTrialDays() > 0;
    }

    // Сколько бесплатных дней осталось (от 0 до 45)
    public int getRemainingTrialDays() {
        if (isActivated()) return 999;

        long now = System.currentTimeMillis();
        long maxTimeSeen = prefs.getLong(KEY_MAX_TIME_SEEN, 0L);

        // Защита от хитрецов: если время на телефоне перевели назад больше чем на сутки — блокируем
        if (maxTimeSeen > 0 && now < maxTimeSeen - TimeUnit.DAYS.toMillis(1)) {
            return 0;
        }
        if (now > maxTimeSeen) {
            prefs.edit().putLong(KEY_MAX_TIME_SEEN, now).apply();
        }

        String startKey = KEY_TRIAL_START_PREFIX + CURRENT_GENERATION;
        long startTime = prefs.getLong(startKey, 0L);

        if (startTime == 0L) {
            startTime = now;
            prefs.edit().putLong(startKey, startTime).apply();
        }

        long elapsedMillis = Math.max(0L, now - startTime);
        int elapsedDays = (int) TimeUnit.MILLISECONDS.toDays(elapsedMillis);
        return Math.max(0, TRIAL_DAYS - elapsedDays);
    }

    // 6-значный код телефона водителя
    @SuppressLint("HardwareIds")
    public String getDeviceCode() {
        String androidId = Settings.Secure.getString(
                context.getContentResolver(),
                Settings.Secure.ANDROID_ID
        );
        if (androidId == null) androidId = "123456";

        int hash = Math.abs(androidId.hashCode());
        int sixDigits = 100000 + (hash % 900000);
        return String.valueOf(sixDigits);
    }

    // Проверка введенного пароля
    public boolean tryActivate(String inputPassword) {
        if (inputPassword == null) return false;
        String expected = generatePassword(getDeviceCode(), CURRENT_GENERATION);

        if (expected.equals(inputPassword.trim())) {
            prefs.edit().putInt(KEY_ACTIVATED_GEN, CURRENT_GENERATION).apply();
            return true;
        }
        return false;
    }

    // Формула генерации 6-значного пароля с учетом поколения версии
    public static String generatePassword(String deviceCode, int generation) {
        try {
            long code = Long.parseLong(deviceCode.trim());
            long genFactor = generation * 1337L;
            long result = Math.abs((code * SECRET_MULTIPLIER + genFactor + 19843L) % 900000L) + 100000L;
            return String.valueOf(result);
        } catch (NumberFormatException e) {
            return "";
        }
    }
}

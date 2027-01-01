package by.kovalevskiy.driversalary.service;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public class SettingsManager {

    private static final String PREFS_NAME = "driver_salary_settings_v2";

    public static class CountryRate {
        public String country;
        public String currency;      // BYN, EUR, USD, RUB
        public long dailyKopecks;    // Ставка за 1 день в копейках/центах этой валюты

        public CountryRate(String country, String currency, long dailyKopecks) {
            this.country = country;
            this.currency = currency;
            this.dailyKopecks = dailyKopecks;
        }
    }

    public static class CustomFormulaRule {
        public String id;
        public String name;
        public String type;          // "PER_TRIP", "FIXED_MONTH", "PERCENT"
        public boolean isAddition;   // true = +, false = -
        public double value;         // Сумма в валюте правила ИЛИ процент
        public String currency;      // BYN, EUR, USD, RUB
        public String percentBase;   // "ALL_NO_RECEIPTS", "DISTANCE", "DAILY", "IDLE", или "RULE:<id>"
        public boolean isEnabled;    // Включён ли пункт в расчёт (чекбокс)

        public CustomFormulaRule(String id, String name, String type, boolean isAddition, double value, String currency) {
            this(id, name, type, isAddition, value, currency, "ALL_NO_RECEIPTS", true);
        }

        public CustomFormulaRule(String id, String name, String type, boolean isAddition, double value, String currency, String percentBase, boolean isEnabled) {
            this.id = id;
            this.name = name;
            this.type = type;
            this.isAddition = isAddition;
            this.value = value;
            this.currency = (currency == null || currency.trim().isEmpty()) ? "BYN" : currency.trim().toUpperCase(Locale.US);
            this.percentBase = (percentBase == null || percentBase.trim().isEmpty()) ? "ALL_NO_RECEIPTS" : percentBase.trim();
            this.isEnabled = isEnabled;
        }
    }

    public static class CalculationRulesSnapshot {
        public long tariffKmKopecks;
        public String tariffKmCurrency;
        public boolean distanceEnabled;
        public long idleRateKopecks;
        public String idleRateCurrency;
        public int freeIdleDays;
        public boolean idleEnabled;
        public List<CustomFormulaRule> customRules = new ArrayList<CustomFormulaRule>();
        public List<CountryRate> countryRates = new ArrayList<CountryRate>();
        public double rateEur;
        public double rateUsd;
        public double rateRub;

        public long getCountryDailyRate(String country, String currency) {
            if (country == null) return 0L;
            String cleanCountry = country.trim();
            String cleanCurrency = (currency == null) ? "BYN" : currency.trim().toUpperCase(Locale.US);
            for (CountryRate r : countryRates) {
                if (r.country.equalsIgnoreCase(cleanCountry) && r.currency.equalsIgnoreCase(cleanCurrency)) {
                    return r.dailyKopecks;
                }
            }
            return 0L;
        }

        public double getRateToByn(String currency) {
            if (currency == null || currency.equalsIgnoreCase("BYN")) return 1.0;
            switch (currency.toUpperCase(Locale.US)) {
                case "EUR":
                    return rateEur > 0 ? rateEur : 3.50;
                case "USD":
                    return rateUsd > 0 ? rateUsd : 3.25;
                case "RUB":
                    return rateRub > 0 ? rateRub : 0.035;
                default:
                    return 1.0;
            }
        }

        public long convertKopecks(long amountKopecks, String fromCurrency, String toCurrency) {
            if (amountKopecks == 0) return 0L;
            String from = (fromCurrency == null || fromCurrency.isEmpty()) ? "BYN" : fromCurrency.toUpperCase(Locale.US);
            String to = (toCurrency == null || toCurrency.isEmpty()) ? "BYN" : toCurrency.toUpperCase(Locale.US);
            if (from.equals(to)) return amountKopecks;
            double inByn = amountKopecks * getRateToByn(from);
            double targetRate = getRateToByn(to);
            if (targetRate <= 0) targetRate = 1.0;
            return Math.round(inByn / targetRate);
        }
    }

    private final SharedPreferences prefs;

    public SettingsManager(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        migrateOldRatesIfNeeded(context.getApplicationContext());
        migrateFixedSalaryToRuleIfNeeded();
    }

    private void migrateOldRatesIfNeeded(Context context) {
        if (prefs.getBoolean("migrated_v1", false)) return;
        SharedPreferences old = context.getSharedPreferences("driver_salary_rates", Context.MODE_PRIVATE);
        String oldKm = old.getString("tariff_km", "");
        String oldRb = old.getString("daily_rb", "");
        String oldRf = old.getString("daily_rf", "");
        String oldIdle = old.getString("idle_rate", "");

        if (!oldKm.isEmpty()) setTariffPerKmKopecks(parseToKopecks(oldKm));
        if (!oldIdle.isEmpty()) setIdleRateKopecks(parseToKopecks(oldIdle));
        if (!oldRb.isEmpty()) setCountryDailyRate("Беларусь", "BYN", parseToKopecks(oldRb));
        if (!oldRf.isEmpty()) setCountryDailyRate("Россия", "RUB", parseToKopecks(oldRf));

        prefs.edit().putBoolean("migrated_v1", true).apply();
    }

    private void migrateFixedSalaryToRuleIfNeeded() {
        if (prefs.getBoolean("migrated_fixed_to_rule_v3", false)) return;
        if (isFixedSalaryEnabled() && getFixedSalaryKopecks() > 0) {
            List<CustomFormulaRule> rules = getCustomFormulaRules();
            rules.add(0, new CustomFormulaRule(
                    UUID.randomUUID().toString(),
                    "Фиксированный оклад",
                    "FIXED_MONTH",
                    true,
                    getFixedSalaryKopecks() / 100.0,
                    "BYN"
            ));
            saveCustomFormulaRules(rules);
            setFixedSalaryEnabled(false);
        }
        prefs.edit().putBoolean("migrated_fixed_to_rule_v3", true).apply();
    }

    private long parseToKopecks(String s) {
        try {
            return Math.round(Double.parseDouble(s.trim().replace(",", ".")) * 100);
        } catch (Exception e) {
            return 0;
        }
    }

    // --- Базовые ставки и их валюты ---
    public long getTariffPerKmKopecks() {
        return prefs.getLong("tariff_km_kopecks", 0L);
    }

    public void setTariffPerKmKopecks(long kopecks) {
        prefs.edit().putLong("tariff_km_kopecks", Math.max(0, kopecks)).apply();
    }

    public String getTariffPerKmCurrency() {
        return prefs.getString("tariff_km_currency", "BYN");
    }

    public void setTariffPerKmCurrency(String currency) {
        String c = (currency == null || currency.trim().isEmpty()) ? "BYN" : currency.trim().toUpperCase(Locale.US);
        prefs.edit().putString("tariff_km_currency", c).apply();
    }

    public long getIdleRateKopecks() {
        return prefs.getLong("idle_rate_kopecks", 0L);
    }

    public void setIdleRateKopecks(long kopecks) {
        prefs.edit().putLong("idle_rate_kopecks", Math.max(0, kopecks)).apply();
    }

    public String getIdleRateCurrency() {
        return prefs.getString("idle_rate_currency", "BYN");
    }

    public void setIdleRateCurrency(String currency) {
        String c = (currency == null || currency.trim().isEmpty()) ? "BYN" : currency.trim().toUpperCase(Locale.US);
        prefs.edit().putString("idle_rate_currency", c).apply();
    }

    // Бесплатные дни простоя (0 по умолчанию = оплата с 1-го дня)
    public int getFreeIdleDays() {
        return prefs.getInt("free_idle_days", 0);
    }

    public void setFreeIdleDays(int days) {
        prefs.edit().putInt("free_idle_days", Math.max(0, days)).apply();
    }
    public boolean isIdleEnabled() {
        return prefs.getBoolean("formula_idle_enabled", true);
    }

    public void setIdleEnabled(boolean enabled) {
        prefs.edit().putBoolean("formula_idle_enabled", enabled).apply();
    }

    // Валюта расчёта зарплаты по умолчанию
    public String getSelectedSalaryCurrency() {
        return prefs.getString("selected_salary_currency", "BYN");
    }

    public void setSelectedSalaryCurrency(String currency) {
        prefs.edit().putString("selected_salary_currency", currency).apply();
    }

    // --- Конструктор формулы ---
    public boolean isDistanceEnabled() {
        return prefs.getBoolean("formula_distance_enabled", true);
    }

    public void setDistanceEnabled(boolean enabled) {
        prefs.edit().putBoolean("formula_distance_enabled", enabled).apply();
    }

    public boolean isFixedSalaryEnabled() {
        return prefs.getBoolean("formula_fixed_enabled", false);
    }

    public void setFixedSalaryEnabled(boolean enabled) {
        prefs.edit().putBoolean("formula_fixed_enabled", enabled).apply();
    }

    public long getFixedSalaryKopecks() {
        return prefs.getLong("formula_fixed_kopecks", 0L);
    }

    public void setFixedSalaryKopecks(long kopecks) {
        prefs.edit().putLong("formula_fixed_kopecks", Math.max(0, kopecks)).apply();
    }

    public boolean isTaxEnabled() {
        return prefs.getBoolean("formula_tax_enabled", false);
    }

    public void setTaxEnabled(boolean enabled) {
        prefs.edit().putBoolean("formula_tax_enabled", enabled).apply();
    }

    public double getTaxPercent() {
        return Double.longBitsToDouble(prefs.getLong("formula_tax_percent", Double.doubleToLongBits(13.0)));
    }

    public void setTaxPercent(double percent) {
        prefs.edit().putLong("formula_tax_percent", Double.doubleToLongBits(Math.max(0, percent))).apply();
    }

    public List<CustomFormulaRule> getCustomFormulaRules() {
        List<CustomFormulaRule> list = new ArrayList<>();
        String json = prefs.getString("custom_formula_rules", "[]");
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String type = o.optString("type", "FIXED_MONTH");
                list.add(new CustomFormulaRule(
                        o.optString("id", String.valueOf(System.currentTimeMillis() + i)),
                        o.optString("name", ""),
                        type,
                        o.optBoolean("isAddition", true),
                        o.optDouble("value", 0.0),
                        o.optString("currency", "BYN"),
                        o.optString("percentBase", "ALL_NO_RECEIPTS"),
                        o.optBoolean("isEnabled", true)
                ));
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    public void saveCustomFormulaRules(List<CustomFormulaRule> rules) {
        JSONArray arr = new JSONArray();
        for (CustomFormulaRule r : rules) {
            try {
                JSONObject o = new JSONObject();
                o.put("id", r.id);
                o.put("name", r.name);
                o.put("type", r.type);
                o.put("isAddition", r.isAddition);
                o.put("value", r.value);
                o.put("currency", r.currency);
                o.put("percentBase", r.percentBase);
                o.put("isEnabled", r.isEnabled);
                arr.put(o);
            } catch (Exception ignored) {
            }
        }
        prefs.edit().putString("custom_formula_rules", arr.toString()).apply();
    }

    // --- Категории чеков ---
    public List<String> getReceiptCategories() {
        List<String> defaults = Arrays.asList(
                "Топливо", "AdBlue", "Платная дорога", "Мойка", "Стоянка", "Шиномонтаж"
        );
        String json = prefs.getString("receipt_categories_json", "");
        if (json.isEmpty()) {
            return new ArrayList<>(defaults);
        }
        List<String> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                String item = arr.optString(i, "").trim();
                if (!item.isEmpty()) list.add(item);
            }
        } catch (Exception ignored) {
        }
        if (list.isEmpty()) return new ArrayList<>(defaults);
        return list;
    }

    public void saveReceiptCategories(List<String> categories) {
        JSONArray arr = new JSONArray();
        for (String c : categories) {
            if (c != null && !c.trim().isEmpty()) {
                arr.put(c.trim());
            }
        }
        prefs.edit().putString("receipt_categories_json", arr.toString()).apply();
    }

    public void addReceiptCategory(String category) {
        if (category == null || category.trim().isEmpty()) return;
        String clean = category.trim();
        List<String> list = getReceiptCategories();
        for (String existing : list) {
            if (existing.equalsIgnoreCase(clean)) return;
        }
        list.add(clean);
        saveReceiptCategories(list);
    }
    public void removeReceiptCategory(String category) {
        if (category == null) return;
        List<String> list = getReceiptCategories();
        list.removeIf(c -> c.equalsIgnoreCase(category.trim()));
        saveReceiptCategories(list);
    }
    // --- Категории разовых доплат и удержаний ---
    public List<String> getOperationCategories() {
        List<String> defaults = Arrays.asList(
                "Штраф", "Перерасход топлива", "Разовая премия", "Погрузка / разгрузка", "Бой / недостача"
        );
        String json = prefs.getString("operation_categories_json", "");
        if (json.isEmpty()) {
            return new ArrayList<>(defaults);
        }
        List<String> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                String item = arr.optString(i, "").trim();
                if (!item.isEmpty()) list.add(item);
            }
        } catch (Exception ignored) {
        }
        if (list.isEmpty()) return new ArrayList<>(defaults);
        return list;
    }

    public void saveOperationCategories(List<String> categories) {
        JSONArray arr = new JSONArray();
        for (String c : categories) {
            if (c != null && !c.trim().isEmpty()) {
                arr.put(c.trim());
            }
        }
        prefs.edit().putString("operation_categories_json", arr.toString()).apply();
    }

    public void addOperationCategory(String category) {
        if (category == null || category.trim().isEmpty()) return;
        String clean = category.trim();
        List<String> list = getOperationCategories();
        for (String existing : list) {
            if (existing.equalsIgnoreCase(clean)) return;
        }
        list.add(clean);
        saveOperationCategories(list);
    }

    public void removeOperationCategory(String category) {
        if (category == null) return;
        List<String> list = getOperationCategories();
        list.removeIf(c -> c.equalsIgnoreCase(category.trim()));
        saveOperationCategories(list);
    }

    // --- Категории выплат от бухгалтера ---
    public List<String> getPaymentCategories() {
        List<String> defaults = Arrays.asList(
                "Аванс на карту", "Зарплата / расчёт", "Суточные на карту", "Наличными", "Премия"
        );
        String json = prefs.getString("payment_categories_json", "");
        if (json.isEmpty()) {
            return new ArrayList<>(defaults);
        }
        List<String> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                String item = arr.optString(i, "").trim();
                if (!item.isEmpty()) list.add(item);
            }
        } catch (Exception ignored) {
        }
        if (list.isEmpty()) return new ArrayList<>(defaults);
        return list;
    }

    public void savePaymentCategories(List<String> categories) {
        JSONArray arr = new JSONArray();
        for (String c : categories) {
            if (c != null && !c.trim().isEmpty()) {
                arr.put(c.trim());
            }
        }
        prefs.edit().putString("payment_categories_json", arr.toString()).apply();
    }

    public void addPaymentCategory(String category) {
        if (category == null || category.trim().isEmpty()) return;
        String clean = category.trim();
        List<String> list = getPaymentCategories();
        for (String existing : list) {
            if (existing.equalsIgnoreCase(clean)) return;
        }
        list.add(clean);
        savePaymentCategories(list);
    }

    public void removePaymentCategory(String category) {
        if (category == null) return;
        List<String> list = getPaymentCategories();
        list.removeIf(c -> c.equalsIgnoreCase(category.trim()));
        savePaymentCategories(list);
    }

    // --- Страны и их ставки суточных ---
    public List<CountryRate> getAllCountryRates() {
        List list = new ArrayList<>();
        String json = prefs.getString("country_rates_json", "[]");
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                list.add(new CountryRate(
                        o.getString("country"),
                        o.getString("currency"),
                        o.optLong("dailyKopecks", 0L)
                ));
            }
        } catch (Exception ignored) {
        }
        return list;
    }
    public void saveAllCountryRates(List<CountryRate> rates) {
        JSONArray arr = new JSONArray();
        for (CountryRate r : rates) {
            try {
                JSONObject o = new JSONObject();
                o.put("country", r.country.trim());
                o.put("currency", r.currency.trim().toUpperCase(Locale.US));
                o.put("dailyKopecks", r.dailyKopecks);
                arr.put(o);
            } catch (Exception ignored) {
            }
        }
        prefs.edit().putString("country_rates_json", arr.toString()).apply();
    }
    public void registerCountryIfMissing(String country, String currency) {
        if (country == null || country.trim().isEmpty()) return;
        String cleanCountry = country.trim();
        String cleanCurrency = (currency == null || currency.trim().isEmpty()) ? "BYN" : currency.trim().toUpperCase(Locale.US);
        List<CountryRate> all = getAllCountryRates();
        for (CountryRate r : all) {
            if (r.country.equalsIgnoreCase(cleanCountry) && r.currency.equalsIgnoreCase(cleanCurrency)) {
                return;
            }
        }
        all.add(new CountryRate(cleanCountry, cleanCurrency, 0L));
        saveAllCountryRates(all);
    }
    public void setCountryDailyRate(String country, String currency, long dailyKopecks) {
        String cleanCountry = country.trim();
        String cleanCurrency = currency.trim().toUpperCase(Locale.US);
        List<CountryRate> all = getAllCountryRates();
        boolean updated = false;
        for (CountryRate r : all) {
            if (r.country.equalsIgnoreCase(cleanCountry) && r.currency.equalsIgnoreCase(cleanCurrency)) {
                r.dailyKopecks = Math.max(0, dailyKopecks);
                updated = true;
                break;
            }
        }
        if (!updated) {
            all.add(new CountryRate(cleanCountry, cleanCurrency, Math.max(0, dailyKopecks)));
        }
        saveAllCountryRates(all);
    }
    public long getCountryDailyRate(String country, String currency) {
        if (country == null) return 0L;
        String cleanCountry = country.trim();
        String cleanCurrency = (currency == null) ? "BYN" : currency.trim().toUpperCase(Locale.US);
        for (CountryRate r : getAllCountryRates()) {
            if (r.country.equalsIgnoreCase(cleanCountry) && r.currency.equalsIgnoreCase(cleanCurrency)) {
                return r.dailyKopecks;
            }
        }
        return 0L;
    }
    public void removeCountryRate(String country, String currency) {
        List<CountryRate> all = getAllCountryRates();
        all.removeIf(r -> r.country.equalsIgnoreCase(country) && r.currency.equalsIgnoreCase(currency));
        saveAllCountryRates(all);
    }
    public List getSavedCountryNames() {
        Set names = new LinkedHashSet<>();
        for (CountryRate r : getAllCountryRates()) {
            names.add(r.country);
        }
        return new ArrayList<>(names);
    }
    // --- Курсы валют к 1 BYN (сколько BYN стоит 1 единица валюты) ---
    public double getRateToByn(String currency) {
        if (currency == null || currency.equalsIgnoreCase("BYN")) return 1.0;
        String key = "rate_to_byn_" + currency.toUpperCase(Locale.US);
        double defaultRate;
        switch (currency.toUpperCase(Locale.US)) {
            case "EUR":
                defaultRate = 3.50;
                break;
            case "USD":
                defaultRate = 3.25;
                break;
            case "RUB":
                defaultRate = 0.035; // 3.50 BYN за 100 RUB
                break;
            default:
                defaultRate = 1.0;
        }
        return Double.longBitsToDouble(prefs.getLong(key, Double.doubleToLongBits(defaultRate)));
    }
    public void setRateToByn(String currency, double rateToByn) {
        if (currency == null || currency.equalsIgnoreCase("BYN") || rateToByn <= 0) return;
        String key = "rate_to_byn_" + currency.toUpperCase(Locale.US);
        prefs.edit().putLong(key, Double.doubleToLongBits(rateToByn)).apply();
    }
    public String getRatesLastUpdated() {
        return prefs.getString("rates_last_updated", "По умолчанию (не обновлялись)");
    }

    public void setRatesLastUpdated(String label) {
        boolean isManual = (label != null && label.startsWith("Вручную"));
        SharedPreferences.Editor editor = prefs.edit()
                .putString("rates_last_updated", label)
                .putString("rates_last_updated_iso", java.time.LocalDate.now().toString());
        if (isManual) {
            editor.putBoolean("auto_update_rates_enabled", false);
        }
        editor.apply();
    }

    public String getRatesLastUpdatedIso() {
        return prefs.getString("rates_last_updated_iso", "");
    }

    // Конвертация копеек из одной валюты в другую
    public long convertKopecks(long amountKopecks, String fromCurrency, String toCurrency) {
        if (amountKopecks == 0) return 0L;
        String from = (fromCurrency == null || fromCurrency.isEmpty()) ? "BYN" : fromCurrency.toUpperCase(Locale.US);
        String to = (toCurrency == null || toCurrency.isEmpty()) ? "BYN" : toCurrency.toUpperCase(Locale.US);
        if (from.equals(to)) return amountKopecks;
        double inByn = amountKopecks * getRateToByn(from);
        double targetRate = getRateToByn(to);
        if (targetRate <= 0) targetRate = 1.0;
        return Math.round(inByn / targetRate);
    }

    public boolean isAutoUpdateRatesEnabled() {
        return prefs.getBoolean("auto_update_rates_enabled", true);
    }

    public void setAutoUpdateRatesEnabled(boolean enabled) {
        prefs.edit().putBoolean("auto_update_rates_enabled", enabled).apply();
    }

    // --- Экспорт/импорт настроек для JSON-бэкапа ---
    public JSONObject exportSettingsToJson() throws Exception {
        JSONObject obj = new JSONObject();
        obj.put("tariffKmKopecks", getTariffPerKmKopecks());
        obj.put("tariffKmCurrency", getTariffPerKmCurrency());
        obj.put("idleRateKopecks", getIdleRateKopecks());
        obj.put("idleRateCurrency", getIdleRateCurrency());
        obj.put("freeIdleDays", getFreeIdleDays());
        obj.put("selectedSalaryCurrency", getSelectedSalaryCurrency());
        obj.put("distanceEnabled", isDistanceEnabled());
        obj.put("customFormulaRules", new JSONArray(prefs.getString("custom_formula_rules", "[]")));
        obj.put("countryRates", new JSONArray(prefs.getString("country_rates_json", "[]")));
        obj.put("receiptCategories", new JSONArray(getReceiptCategories()));
        obj.put("paymentCategories", new JSONArray(getPaymentCategories()));
        obj.put("rateEUR", getRateToByn("EUR"));
        obj.put("rateUSD", getRateToByn("USD"));
        obj.put("rateRUB", getRateToByn("RUB"));
        obj.put("ratesLastUpdated", getRatesLastUpdated());
        obj.put("operationCategories", new JSONArray(getOperationCategories()));
        obj.put("idleEnabled", isIdleEnabled());
        obj.put("auto_update_rates_enabled", isAutoUpdateRatesEnabled());
        return obj;
    }

    public void importSettingsFromJson(JSONObject obj) {
        if (obj == null) return;
        setTariffPerKmKopecks(obj.optLong("tariffKmKopecks", 0L));
        setTariffPerKmCurrency(obj.optString("tariffKmCurrency", "BYN"));
        setIdleRateKopecks(obj.optLong("idleRateKopecks", 0L));
        setIdleRateCurrency(obj.optString("idleRateCurrency", "BYN"));
        setFreeIdleDays(obj.optInt("freeIdleDays", 0));
        setSelectedSalaryCurrency(obj.optString("selectedSalaryCurrency", "BYN"));
        setDistanceEnabled(obj.optBoolean("distanceEnabled", true));
        setIdleEnabled(obj.optBoolean("idleEnabled", true));

        JSONArray rulesArr = obj.optJSONArray("customFormulaRules");
        if (rulesArr != null) {
            prefs.edit().putString("custom_formula_rules", rulesArr.toString()).apply();
        }

        JSONArray countriesArr = obj.optJSONArray("countryRates");
        if (countriesArr != null) {
            prefs.edit().putString("country_rates_json", countriesArr.toString()).apply();
        }

        JSONArray catArr = obj.optJSONArray("receiptCategories");
        if (catArr != null) {
            List<String> cats = new ArrayList<String>();
            for (int i = 0; i < catArr.length(); i++) {
                cats.add(catArr.optString(i));
            }
            saveReceiptCategories(cats);
        }

        JSONArray payCatArr = obj.optJSONArray("paymentCategories");
        if (payCatArr != null) {
            List<String> payCats = new ArrayList<String>();
            for (int i = 0; i < payCatArr.length(); i++) {
                payCats.add(payCatArr.optString(i));
            }
            savePaymentCategories(payCats);
        }

        JSONArray opCatArr = obj.optJSONArray("operationCategories");
        if (opCatArr != null) {
            List<String> opCats = new ArrayList<String>();
            for (int i = 0; i < opCatArr.length(); i++) {
                opCats.add(opCatArr.optString(i));
            }
            saveOperationCategories(opCats);
        }

        if (obj.has("rateEUR")) setRateToByn("EUR", obj.optDouble("rateEUR", 3.50));
        if (obj.has("rateUSD")) setRateToByn("USD", obj.optDouble("rateUSD", 3.25));
        if (obj.has("rateRUB")) setRateToByn("RUB", obj.optDouble("rateRUB", 0.035));
        if (obj.has("ratesLastUpdated")) setRatesLastUpdated(obj.optString("ratesLastUpdated", ""));
        if (obj.has("auto_update_rates_enabled")) {
            setAutoUpdateRatesEnabled(obj.optBoolean("auto_update_rates_enabled", true));
        }
    }

    public void clearAllUserSettings() {
        prefs.edit().clear().putBoolean("migrated_v1", true).putBoolean("migrated_fixed_to_rule_v3", true).apply();
    }

    // --- Снимки правил расчёта для конкретных месяцев ---
    public String exportCalculationRulesSnapshotJson() {
        try {
            JSONObject obj = new JSONObject();
            obj.put("tariffKmKopecks", getTariffPerKmKopecks());
            obj.put("tariffKmCurrency", getTariffPerKmCurrency());
            obj.put("distanceEnabled", isDistanceEnabled());
            obj.put("idleRateKopecks", getIdleRateKopecks());
            obj.put("idleRateCurrency", getIdleRateCurrency());
            obj.put("freeIdleDays", getFreeIdleDays());
            obj.put("idleEnabled", isIdleEnabled());
            obj.put("customFormulaRules", new JSONArray(prefs.getString("custom_formula_rules", "[]")));
            obj.put("countryRates", new JSONArray(prefs.getString("country_rates_json", "[]")));
            obj.put("rateEUR", getRateToByn("EUR"));
            obj.put("rateUSD", getRateToByn("USD"));
            obj.put("rateRUB", getRateToByn("RUB"));
            return obj.toString();
        } catch (Exception e) {
            return "";
        }
    }

    public CalculationRulesSnapshot getCurrentRulesSnapshot() {
        return parseRulesSnapshot(exportCalculationRulesSnapshotJson());
    }

    public CalculationRulesSnapshot parseRulesSnapshot(String json) {
        if (json == null || json.trim().isEmpty()) {
            CalculationRulesSnapshot cur = new CalculationRulesSnapshot();
            cur.tariffKmKopecks = getTariffPerKmKopecks();
            cur.tariffKmCurrency = getTariffPerKmCurrency();
            cur.distanceEnabled = isDistanceEnabled();
            cur.idleRateKopecks = getIdleRateKopecks();
            cur.idleRateCurrency = getIdleRateCurrency();
            cur.freeIdleDays = getFreeIdleDays();
            cur.idleEnabled = isIdleEnabled();
            cur.customRules = getCustomFormulaRules();
            cur.countryRates = getAllCountryRates();
            cur.rateEur = getRateToByn("EUR");
            cur.rateUsd = getRateToByn("USD");
            cur.rateRub = getRateToByn("RUB");
            return cur;
        }
        try {
            JSONObject obj = new JSONObject(json);
            CalculationRulesSnapshot snap = new CalculationRulesSnapshot();
            snap.tariffKmKopecks = obj.optLong("tariffKmKopecks", 0L);
            snap.tariffKmCurrency = obj.optString("tariffKmCurrency", "BYN");
            snap.distanceEnabled = obj.optBoolean("distanceEnabled", true);
            snap.idleRateKopecks = obj.optLong("idleRateKopecks", 0L);
            snap.idleRateCurrency = obj.optString("idleRateCurrency", "BYN");
            snap.freeIdleDays = obj.optInt("freeIdleDays", 0);
            snap.idleEnabled = obj.optBoolean("idleEnabled", true);
            snap.rateEur = obj.optDouble("rateEUR", getRateToByn("EUR"));
            snap.rateUsd = obj.optDouble("rateUSD", getRateToByn("USD"));
            snap.rateRub = obj.optDouble("rateRUB", getRateToByn("RUB"));

            JSONArray rulesArr = obj.optJSONArray("customFormulaRules");
            if (rulesArr != null) {
                for (int i = 0; i < rulesArr.length(); i++) {
                    JSONObject rObj = rulesArr.getJSONObject(i);
                    snap.customRules.add(new CustomFormulaRule(
                            rObj.optString("id", String.valueOf(i)),
                            rObj.optString("name", ""),
                            rObj.optString("type", "FIXED_MONTH"),
                            rObj.optBoolean("isAddition", true),
                            rObj.optDouble("value", 0.0),
                            rObj.optString("currency", "BYN"),
                            rObj.optString("percentBase", "ALL_NO_RECEIPTS"),
                            rObj.optBoolean("isEnabled", true)
                    ));
                }
            }

            JSONArray countriesArr = obj.optJSONArray("countryRates");
            if (countriesArr != null) {
                for (int i = 0; i < countriesArr.length(); i++) {
                    JSONObject cObj = countriesArr.getJSONObject(i);
                    snap.countryRates.add(new CountryRate(
                            cObj.optString("country", ""),
                            cObj.optString("currency", "BYN"),
                            cObj.optLong("dailyKopecks", 0L)
                    ));
                }
            }
            return snap;
        } catch (Exception e) {
            return parseRulesSnapshot(null);
        }
    }

    public boolean isSnapshotDifferentFromCurrent(String snapshotJson) {
        if (snapshotJson == null || snapshotJson.trim().isEmpty()) return false;
        String currentJson = exportCalculationRulesSnapshotJson();
        return !snapshotJson.trim().equals(currentJson.trim());
    }

    // --- Уведомления о закрытых месяцах, которые открылись из-за правок ---
    public List<String> getReopenedClosedMonths() {
        List<String> list = new ArrayList<String>();
        String json = prefs.getString("reopened_closed_months", "[]");
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                String ym = arr.optString(i, "").trim();
                if (!ym.isEmpty() && !list.contains(ym)) {
                    list.add(ym);
                }
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    public void markMonthAsReopened(String yearMonth) {
        if (yearMonth == null || yearMonth.trim().isEmpty()) return;
        String clean = yearMonth.trim();
        List<String> list = getReopenedClosedMonths();
        if (!list.contains(clean)) {
            list.add(clean);
            saveReopenedMonths(list);
        }
    }

    public void clearReopenedMonth(String yearMonth) {
        if (yearMonth == null || yearMonth.trim().isEmpty()) return;
        String clean = yearMonth.trim();
        List<String> list = getReopenedClosedMonths();
        if (list.remove(clean)) {
            saveReopenedMonths(list);
        }
    }

    public void clearAllReopenedMonths() {
        saveReopenedMonths(new ArrayList<String>());
    }

    // --- Сохранение последних фильтров в Истории зарплат ---
    public String getHistoryYearFilter(String defaultYear) {
        return prefs.getString("history_year_filter", defaultYear);
    }

    public void setHistoryYearFilter(String yearFilter) {
        prefs.edit().putString("history_year_filter", yearFilter).apply();
    }

    public String getHistoryStatusFilter() {
        return prefs.getString("history_status_filter", "ALL");
    }

    public void setHistoryStatusFilter(String statusFilter) {
        prefs.edit().putString("history_status_filter", statusFilter).apply();
    }

    private void saveReopenedMonths(List<String> list) {
        JSONArray arr = new JSONArray();
        for (String ym : list) {
            arr.put(ym);
        }
        prefs.edit().putString("reopened_closed_months", arr.toString()).apply();
    }
}
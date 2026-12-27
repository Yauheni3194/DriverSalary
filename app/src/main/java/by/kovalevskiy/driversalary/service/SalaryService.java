package by.kovalevskiy.driversalary.service;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import by.kovalevskiy.driversalary.data.dao.AppDao;
import by.kovalevskiy.driversalary.data.entity.Receipt;
import by.kovalevskiy.driversalary.data.entity.Salary;
import by.kovalevskiy.driversalary.data.entity.Trip;
import by.kovalevskiy.driversalary.ui.SalaryHistoryFragment;

public class SalaryService {

    public static class TripLeg {
        public String role;
        public String country;
        public int days;
        public String currency;

        public TripLeg(String role, String country, int days, String currency) {
            this.role = role;
            this.country = country;
            this.days = days;
            this.currency = currency;
        }
    }

    public static class BreakdownItem {
        public final String title;
        public final String subtitle;
        public final long amountKopecks;
        public final boolean isDeduction;
        public final boolean isReceiptsItem;
        public final boolean isBonus;

        public BreakdownItem(String title, String subtitle, long amountKopecks, boolean isDeduction) {
            this(title, subtitle, amountKopecks, isDeduction, false, false);
        }

        public BreakdownItem(String title, String subtitle, long amountKopecks, boolean isDeduction, boolean isReceiptsItem) {
            this(title, subtitle, amountKopecks, isDeduction, isReceiptsItem, false);
        }

        public BreakdownItem(String title, String subtitle, long amountKopecks, boolean isDeduction, boolean isReceiptsItem, boolean isBonus) {
            this.title = title;
            this.subtitle = subtitle;
            this.amountKopecks = amountKopecks;
            this.isDeduction = isDeduction;
            this.isReceiptsItem = isReceiptsItem;
            this.isBonus = isBonus;
        }
    }

    public static class TripReportItem {
        public long tripId;
        public String tripDisplayNumber;
        public String periodText;
        public String routeSummary;
        public int distance;
        public long totalDays;
        public int idleDays;
        public long distancePayKopecks;
        public long dailyPayKopecks;
        public long idlePayKopecks;
        public long receiptsPayKopecks;
        public long tripNetKopecks;
    }

    public static class SalaryBreakdown {
        public String periodTitle;
        public String monthKey;
        public String targetCurrency;
        public int tripsCount;
        public int totalDistance;
        public long totalTripDays;
        public long paidIdleDays;

        public long distancePayKopecks;
        public long dailyPayKopecks;
        public long idlePayKopecks;
        public long receiptsPayKopecks;
        public long totalKopecks;
        public String detailsText;

        public final List<BreakdownItem> items = new ArrayList<>();
        public final List<TripReportItem> tripReports = new ArrayList<>();
    }

    private final AppDao dao;
    private final SettingsManager settings;

    public SalaryService(AppDao dao, SettingsManager settings) {
        this.dao = dao;
        this.settings = settings;
    }

    public static List<TripLeg> parseTripLegs(Trip trip) {
        List<TripLeg> legs = new ArrayList<>();
        if (trip.countriesJson != null && !trip.countriesJson.trim().isEmpty()) {
            try {
                JSONArray arr = new JSONArray(trip.countriesJson);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    legs.add(new TripLeg(
                            o.optString("role", "mid"),
                            o.optString("country", ""),
                            o.optInt("days", 0),
                            o.optString("currency", "BYN")
                    ));
                }
                return legs;
            } catch (Exception ignored) {
            }
        }

        if (trip.isCompleted && trip.startDate != null && trip.endDate != null && !trip.endDate.isEmpty()) {
            long totalDays = calculateTotalDays(trip.startDate, trip.endDate);
            int rf = Math.max(0, Math.min((int) totalDays, trip.russiaDays));
            int rb = Math.max(0, (int) totalDays - rf);
            if (rb > 0) legs.add(new TripLeg("start", "Беларусь", rb, "BYN"));
            if (rf > 0) legs.add(new TripLeg("mid", "Россия", rf, "RUB"));
        }
        return legs;
    }

    public static String serializeTripLegs(List<TripLeg> legs) {
        JSONArray arr = new JSONArray();
        for (TripLeg leg : legs) {
            try {
                JSONObject o = new JSONObject();
                o.put("role", leg.role);
                o.put("country", leg.country.trim());
                o.put("days", leg.days);
                o.put("currency", leg.currency.trim().toUpperCase(Locale.US));
                arr.put(o);
            } catch (Exception ignored) {
            }
        }
        return arr.toString();
    }

    public SalaryBreakdown calculateForMonth(String yearMonth, String targetCurrency) throws IllegalStateException {
        Trip activeTrip = dao.getActiveTrip();
        if (activeTrip != null && activeTrip.startDate != null && activeTrip.startDate.length() >= 7) {
            YearMonth activeStartMonth = YearMonth.parse(activeTrip.startDate.substring(0, 7));
            YearMonth targetMonth = YearMonth.parse(yearMonth);

            if (!targetMonth.isBefore(activeStartMonth)) {
                throw new IllegalStateException(
                        "Невозможно рассчитать зарплату за " + yearMonth + ":\n" +
                                "у вас есть незавершённый рейс №" + activeTrip.getDisplayNumber() +
                                " (старт " + activeTrip.startDate + ").\n\n" +
                                "Сначала завершите его во вкладке «Рейсы»."
                );
            }
        }

        List<Trip> trips = dao.getCompletedTripsByMonth(yearMonth);
        List<Receipt> receipts = dao.getReceiptsByTripMonth(yearMonth);
        return calculateInternal(trips, receipts, yearMonth, yearMonth, targetCurrency, true);
    }

    public SalaryBreakdown calculateForSingleTrip(Trip trip, String targetCurrency) {
        List<Receipt> receipts = dao.getReceiptsByTripId(trip.id);
        return calculateInternal(
                Collections.singletonList(trip),
                receipts,
                "Рейс №" + trip.getDisplayNumber(),
                null,
                targetCurrency,
                false
        );
    }

    private SalaryBreakdown calculateInternal(
            List<Trip> trips,
            List<Receipt> receipts,
            String periodTitle,
            String monthKey,
            String targetCurrency,
            boolean isMonthlyCalc
    ) {
        String cur = (targetCurrency == null || targetCurrency.isEmpty()) ? "BYN" : targetCurrency.toUpperCase(Locale.US);

        SalaryBreakdown res = new SalaryBreakdown();
        res.periodTitle = periodTitle;
        res.monthKey = monthKey;
        res.targetCurrency = cur;
        res.tripsCount = trips.size();

        int freeIdleDays = settings.getFreeIdleDays();
        long tariffKmKopecks = settings.isDistanceEnabled() ? settings.getTariffPerKmKopecks() : 0L;
        String tariffKmCur = settings.getTariffPerKmCurrency();

        long idleRateKopecks = settings.isIdleEnabled() ? settings.getIdleRateKopecks() : 0L;
        String idleRateCur = settings.getIdleRateCurrency();

        Map<String, Integer> countryDaysMap = new LinkedHashMap<String, Integer>();
        Map<Long, String> tripNumberMap = new LinkedHashMap<Long, String>();

        for (Trip t : trips) {
            tripNumberMap.put(t.id, t.getDisplayNumber());

            int dist = t.isCompleted ? t.distance : Math.max(0, t.endOdometer - t.startOdometer);
            res.totalDistance += dist;

            long tDays = 0;
            if (t.startDate != null && t.endDate != null && !t.endDate.isEmpty()) {
                tDays = calculateTotalDays(t.startDate, t.endDate);
                res.totalTripDays += tDays;
            }

            int paidIdle = Math.max(0, t.idleDays - freeIdleDays);
            res.paidIdleDays += paidIdle;

            long tripDailyTarget = 0L;
            StringBuilder routeSb = new StringBuilder();
            List<TripLeg> legs = parseTripLegs(t);
            for (int i = 0; i < legs.size(); i++) {
                TripLeg leg = legs.get(i);
                if (leg.days <= 0 || leg.country.isEmpty()) continue;
                String legCur = leg.currency.trim().toUpperCase(Locale.US);
                String key = leg.country.trim() + "|" + legCur;
                countryDaysMap.put(key, countryDaysMap.getOrDefault(key, 0) + leg.days);

                long rateInLegCur = settings.getCountryDailyRate(leg.country, legCur);
                tripDailyTarget += settings.convertKopecks(leg.days * rateInLegCur, legCur, cur);

                if (routeSb.length() > 0) routeSb.append(" → ");
                routeSb.append(leg.country).append(" (").append(leg.days).append(" дн.)");
            }

            long tripDistTarget = tariffKmKopecks > 0
                    ? settings.convertKopecks(dist * tariffKmKopecks, tariffKmCur, cur)
                    : 0L;
            long tripIdleTarget = (paidIdle > 0 && idleRateKopecks > 0)
                    ? settings.convertKopecks(paidIdle * idleRateKopecks, idleRateCur, cur)
                    : 0L;

            long tripReceiptsTarget = 0L;
            long tripExtraOpsNetTarget = 0L;
            for (Receipt r : receipts) {
                if (r.tripId == t.id) {
                    String rCur = (r.currency == null || r.currency.isEmpty()) ? "BYN" : r.currency;
                    long conv = settings.convertKopecks(r.amount, rCur, cur);
                    if (r.entryType == Receipt.TYPE_BONUS) {
                        tripExtraOpsNetTarget += conv;
                    } else if (r.entryType == Receipt.TYPE_DEDUCTION) {
                        tripExtraOpsNetTarget -= conv;
                    } else {
                        tripReceiptsTarget += conv;
                    }
                }
            }

            TripReportItem tr = new TripReportItem();
            tr.tripId = t.id;
            tr.tripDisplayNumber = t.getDisplayNumber();
            tr.periodText = t.isCompleted ? (t.startDate + " — " + t.endDate) : ("с " + t.startDate + " (в пути)");
            tr.routeSummary = routeSb.length() > 0 ? routeSb.toString() : "Маршрут не указан";
            tr.distance = dist;
            tr.totalDays = tDays;
            tr.idleDays = t.idleDays;
            tr.distancePayKopecks = tripDistTarget;
            tr.dailyPayKopecks = tripDailyTarget;
            tr.idlePayKopecks = tripIdleTarget;
            tr.receiptsPayKopecks = tripReceiptsTarget;
            tr.tripNetKopecks = tripDistTarget + tripDailyTarget + tripIdleTarget + tripReceiptsTarget + tripExtraOpsNetTarget;
            res.tripReports.add(tr);
        }
        long runningTotalTarget = 0L;

        // 1. Пробег
        if (tariffKmKopecks > 0) {
            long distPayNative = res.totalDistance * tariffKmKopecks;
            res.distancePayKopecks = settings.convertKopecks(distPayNative, tariffKmCur, cur);
            runningTotalTarget += res.distancePayKopecks;
            String sub = String.format(Locale.US, "%d км × %.2f %s", res.totalDistance, tariffKmKopecks / 100.0, tariffKmCur);
            res.items.add(new BreakdownItem("Оплата за пробег", sub, res.distancePayKopecks, false));
        }

        // 2. Суточные по странам
        long totalDailyTarget = 0L;
        for (Map.Entry<String, Integer> entry : countryDaysMap.entrySet()) {
            String[] parts = entry.getKey().split("\\|");
            String country = parts[0];
            String legCur = parts[1];
            int days = entry.getValue();
            long rateInLegCur = settings.getCountryDailyRate(country, legCur);
            long sumInLegCur = days * rateInLegCur;
            long sumInTarget = settings.convertKopecks(sumInLegCur, legCur, cur);
            totalDailyTarget += sumInTarget;
            String sub = String.format(Locale.US, "%d дн. × %.2f %s", days, rateInLegCur / 100.0, legCur);
            res.items.add(new BreakdownItem("Суточные: " + country, sub, sumInTarget, false));
        }
        res.dailyPayKopecks = totalDailyTarget;
        runningTotalTarget += totalDailyTarget;

        // 3. Простой
        if (res.paidIdleDays > 0 && idleRateKopecks > 0) {
            long idlePayNative = res.paidIdleDays * idleRateKopecks;
            res.idlePayKopecks = settings.convertKopecks(idlePayNative, idleRateCur, cur);
            runningTotalTarget += res.idlePayKopecks;
            String sub = String.format(Locale.US, "%d опл. дн. × %.2f %s", res.paidIdleDays, idleRateKopecks / 100.0, idleRateCur);
            res.items.add(new BreakdownItem("Оплата простоя", sub, res.idlePayKopecks, false));
        }

        // 4A. Включённые фиксированные и рейсовые пункты конструктора
        List<SettingsManager.CustomFormulaRule> allRules = settings.getCustomFormulaRules();
        Map<String, Long> ruleSignedKopecksMap = new LinkedHashMap<String, Long>();
        Map<String, String> ruleNameMap = new LinkedHashMap<String, String>();

        for (SettingsManager.CustomFormulaRule rule : allRules) {
            ruleNameMap.put(rule.id, rule.name);
            if (!rule.isEnabled || rule.value == 0 || "PERCENT".equals(rule.type)) continue;

            long ruleNativeKopecks = 0L;
            String sub;
            if ("PER_TRIP".equals(rule.type)) {
                if (res.tripsCount == 0) continue;
                ruleNativeKopecks = Math.round(rule.value * 100) * res.tripsCount;
                sub = String.format(Locale.US, "%d рейс(ов) × %.2f %s", res.tripsCount, rule.value, rule.currency);
            } else if ("FIXED_MONTH".equals(rule.type)) {
                if (!isMonthlyCalc) continue;
                ruleNativeKopecks = Math.round(rule.value * 100);
                sub = String.format(Locale.US, "Фиксированно в месяц (%.2f %s)", rule.value, rule.currency);
            } else {
                continue;
            }

            long convertedRule = settings.convertKopecks(ruleNativeKopecks, rule.currency, cur);
            if (rule.isAddition) {
                runningTotalTarget += convertedRule;
                ruleSignedKopecksMap.put(rule.id, convertedRule);
                res.items.add(new BreakdownItem(rule.name, sub, convertedRule, false));
            } else {
                runningTotalTarget -= convertedRule;
                ruleSignedKopecksMap.put(rule.id, -convertedRule);
                res.items.add(new BreakdownItem(rule.name, sub, convertedRule, true));
            }
        }

        // 4B. Включённые процентные пункты от выбранной базы (до чеков)
        long totalEarningsBeforePercent = runningTotalTarget;
        for (SettingsManager.CustomFormulaRule rule : allRules) {
            if (!rule.isEnabled || rule.value == 0 || !"PERCENT".equals(rule.type)) continue;

            long baseAmountKopecks = 0L;
            String baseLabel;
            String pBase = (rule.percentBase == null) ? "ALL_NO_RECEIPTS" : rule.percentBase;

            if ("DISTANCE".equals(pBase)) {
                baseAmountKopecks = res.distancePayKopecks;
                baseLabel = "от пробега";
            } else if ("DAILY".equals(pBase)) {
                baseAmountKopecks = res.dailyPayKopecks;
                baseLabel = "от суточных";
            } else if ("IDLE".equals(pBase)) {
                baseAmountKopecks = res.idlePayKopecks;
                baseLabel = "от простоя";
            } else if (pBase.startsWith("RULE:")) {
                String refId = pBase.substring(5);
                baseAmountKopecks = Math.max(0L, ruleSignedKopecksMap.getOrDefault(refId, 0L));
                String refName = ruleNameMap.getOrDefault(refId, "пункта");
                baseLabel = "от: " + refName;
            } else {
                baseAmountKopecks = Math.max(0L, totalEarningsBeforePercent);
                baseLabel = "от начислений без чеков";
            }

            if (baseAmountKopecks <= 0L) continue;

            long percentAmount = Math.round(baseAmountKopecks * (rule.value / 100.0));
            if (percentAmount <= 0L) continue;

            String sub = String.format(Locale.US, "%.2f%% %s (база %.2f %s)",
                    rule.value, baseLabel, baseAmountKopecks / 100.0, cur);

            if (rule.isAddition) {
                runningTotalTarget += percentAmount;
                res.items.add(new BreakdownItem(rule.name, sub, percentAmount, false));
            } else {
                runningTotalTarget -= percentAmount;
                res.items.add(new BreakdownItem(rule.name, sub, percentAmount, true));
            }
        }
        // 5. Обычные чеки к компенсации + разовые доплаты и удержания по рейсам
        long totalReceiptsTarget = 0L;
        int regularReceiptsCount = 0;
        List<Receipt> singleOperations = new ArrayList<Receipt>();

        for (Receipt r : receipts) {
            if (r.entryType == Receipt.TYPE_BONUS || r.entryType == Receipt.TYPE_DEDUCTION) {
                singleOperations.add(r);
            } else {
                regularReceiptsCount++;
                String rCur = (r.currency == null || r.currency.isEmpty()) ? "BYN" : r.currency;
                totalReceiptsTarget += settings.convertKopecks(r.amount, rCur, cur);
            }
        }

        res.receiptsPayKopecks = totalReceiptsTarget;
        if (regularReceiptsCount > 0 || totalReceiptsTarget > 0) {
            runningTotalTarget += totalReceiptsTarget;
            res.items.add(new BreakdownItem("Компенсация чеков", regularReceiptsCount + " шт.", totalReceiptsTarget, false, true));
        }

        for (Receipt op : singleOperations) {
            String rCur = (op.currency == null || op.currency.isEmpty()) ? "BYN" : op.currency;
            long convertedOp = settings.convertKopecks(op.amount, rCur, cur);
            boolean isDeduction = (op.entryType == Receipt.TYPE_DEDUCTION);

            String tripTag = "";
            if (isMonthlyCalc && op.tripId > 0) {
                String tNum = tripNumberMap.get(op.tripId);
                tripTag = "Рейс №" + (tNum != null ? tNum : op.tripId) + ", ";
            }
            String sub = String.format(Locale.US, "%s%s (%.2f %s)",
                    tripTag, op.date, op.amount / 100.0, rCur);

            if (isDeduction) {
                runningTotalTarget -= convertedOp;
                res.items.add(new BreakdownItem(op.itemName, sub, convertedOp, true, false, false));
            } else {
                runningTotalTarget += convertedOp;
                res.items.add(new BreakdownItem(op.itemName, sub, convertedOp, false, false, true));
            }
        }

        res.totalKopecks = runningTotalTarget;
        res.detailsText = buildPlainDetailsSummary(res);
        return res;
    }

        public static String buildPlainDetailsSummary(SalaryBreakdown res) {
        StringBuilder sb = new StringBuilder();
        for (BreakdownItem item : res.items) {
            String sign = item.isDeduction ? "-" : "+";
            sb.append(String.format(Locale.US, "• %s (%s): %s%.2f %s\n",
                    item.title, item.subtitle, sign, item.amountKopecks / 100.0, res.targetCurrency));
        }
        if (!res.tripReports.isEmpty()) {
            sb.append("\nДетализация по рейсам (").append(res.tripReports.size()).append("):\n");
            for (TripReportItem tr : res.tripReports) {
                sb.append(String.format(Locale.US, "— Рейс №%s (%s): %d км | %s → %.2f %s\n",
                        tr.tripDisplayNumber, tr.periodText, tr.distance, tr.routeSummary, tr.tripNetKopecks / 100.0, res.targetCurrency));
            }
        }
        return sb.toString().trim();
    }
    public static String buildShareableReportText(SalaryBreakdown res, String titleLabel) {
        String cur = res.targetCurrency;
        StringBuilder sb = new StringBuilder();
        sb.append("📊 ОТЧЁТ ПО ЗАРПЛАТЕ: ").append(titleLabel).append("\n");
        sb.append("Валюта ведомости: ").append(cur).append("\n");
        sb.append("Всего рейсов: ").append(res.tripsCount).append(" | Пробег: ").append(res.totalDistance).append(" км\n");
        sb.append("--------------------------------\n");
        sb.append("НАЧИСЛЕНИЯ И ВЫЧЕТЫ:\n");
        for (BreakdownItem item : res.items) {
            String sign = item.isDeduction ? "-" : "+";
            sb.append(String.format(Locale.US, "• %s (%s): %s%.2f %s\n",
                    item.title, item.subtitle, sign, item.amountKopecks / 100.0, cur));
        }
        sb.append("--------------------------------\n");
        sb.append(String.format(Locale.US, "💰 НАЧИСЛЕНО ЗА ПЕРИОД: %.2f %s\n", res.totalKopecks / 100.0, cur));
        if (!res.tripReports.isEmpty()) {
            sb.append("\n🚛 ОТЧЁТ ПО КАЖДОМУ РЕЙСУ:\n");
            for (TripReportItem tr : res.tripReports) {
                sb.append(String.format(Locale.US, "\nРейс №%s (%s)\n", tr.tripDisplayNumber, tr.periodText));
                sb.append("Маршрут: ").append(tr.routeSummary).append("\n");
                sb.append(String.format(Locale.US, "Пробег: %d км | Простой: %d дн.\n", tr.distance, tr.idleDays));
                if (tr.receiptsPayKopecks > 0) {
                    sb.append(String.format(Locale.US, "Чеки: +%.2f %s\n", tr.receiptsPayKopecks / 100.0, cur));
                }
                sb.append(String.format(Locale.US, "Итого за рейс: %.2f %s\n", tr.tripNetKopecks / 100.0, cur));
            }
        }
        return sb.toString();
    }
    public static String buildFullMonthShareableReport(
            String baseReportText,
            String currency,
            long accruedKopecks,
            List<SalaryHistoryFragment.PaymentRecord> payments,
            long paidKopecks,
            boolean isClosed
    ) {
        StringBuilder full = new StringBuilder(baseReportText.trim());
        full.append("\n--------------------------------\n");
        full.append(String.format(Locale.US, "ВЫПЛАЧЕНО БУХГАЛТЕРОМ: %.2f %s\n", paidKopecks / 100.0, currency));
        if (payments != null && !payments.isEmpty()) {
            for (SalaryHistoryFragment.PaymentRecord p : payments) {
                full.append(String.format(Locale.US, "• %s (%s): %.2f %s\n",
                        p.note, p.date, p.amountKopecks / 100.0, p.currency));
            }
        }
        full.append("--------------------------------\n");
        if (isClosed) {
            full.append("Статус: МЕСЯЦ ЗАКРЫТ ✓\n");
        } else {
            long remaining = accruedKopecks - paidKopecks;
            full.append(String.format(Locale.US, "ИТОГО ОСТАТОК К ВЫПЛАТЕ: %.2f %s\n", remaining / 100.0, currency));
        }
        return full.toString();
    }
    public static String buildSingleTripShareableText(Trip trip, SalaryBreakdown res) {
        String cur = res.targetCurrency;
        StringBuilder sb = new StringBuilder();
        sb.append("🚛 ОТЧЁТ ПО РЕЙСУ №").append(trip.getDisplayNumber()).append("\n");
        String periodText = trip.isCompleted
                ? (trip.startDate + " — " + trip.endDate)
                : ("с " + trip.startDate + " (в пути)");
        sb.append("Период: ").append(periodText).append("\n");
        if (!res.tripReports.isEmpty()) {
            sb.append("Маршрут: ").append(res.tripReports.get(0).routeSummary).append("\n");
        }
        if (trip.isCompleted) {
            sb.append(String.format(Locale.US, "Пробег: %d км (одометр: %d — %d) | Простой: %d дн.\n",
                    res.totalDistance, trip.startOdometer, trip.endOdometer, trip.idleDays));
        } else {
            sb.append(String.format(Locale.US, "Начальный одометр: %d км | Простой: %d дн.\n",
                    trip.startOdometer, trip.idleDays));
        }
        sb.append("Валюта расчёта: ").append(cur).append("\n");
        sb.append("--------------------------------\n");
        sb.append("НАЧИСЛЕНИЯ И ВЫЧЕТЫ:\n");
        if (res.items.isEmpty()) {
            sb.append("• Нет начислений\n");
        } else {
            for (BreakdownItem item : res.items) {
                String sign = item.isDeduction ? "-" : "+";
                sb.append(String.format(Locale.US, "• %s (%s): %s%.2f %s\n",
                        item.title, item.subtitle, sign, item.amountKopecks / 100.0, cur));
            }
        }
        sb.append("--------------------------------\n");
        sb.append(String.format(Locale.US, "💰 ИТОГО ЗА РЕЙС: %.2f %s", res.totalKopecks / 100.0, cur));
        return sb.toString();
    }
    public void saveBreakdownToHistory(SalaryBreakdown b) {
        if (b.monthKey == null) return;
        Salary existing = dao.getSalaryByMonth(b.monthKey);
        Salary salary = new Salary();
        salary.month = b.monthKey;
        salary.tripsCount = b.tripsCount;
        salary.totalDistance = b.totalDistance;
        salary.totalBelarusDays = b.totalTripDays;
        salary.totalRussiaDays = 0;
        salary.paidIdleDays = b.paidIdleDays;
        salary.distancePayKopecks = b.distancePayKopecks;
        salary.belarusPayKopecks = b.dailyPayKopecks;
        salary.russiaPayKopecks = 0;
        salary.idlePayKopecks = b.idlePayKopecks;
        salary.receiptsPayKopecks = b.receiptsPayKopecks;
        salary.totalAmount = b.totalKopecks;
        salary.currency = b.targetCurrency;
        salary.detailsText = b.detailsText;
        if (existing != null) {
            salary.paymentsJson = existing.paymentsJson;
            salary.isClosed = existing.isClosed;
        } else {
            salary.paymentsJson = "[]";
            salary.isClosed = false;
        }
        dao.saveSalary(salary);
    }
    public static long calculateTotalDays(String startStr, String endStr) {
        try {
            LocalDate start = LocalDate.parse(startStr);
            LocalDate end = LocalDate.parse(endStr);
            long days = ChronoUnit.DAYS.between(start, end) + 1;
            return Math.max(1, days);
        } catch (Exception e) {
            return 0;
        }
    }
}
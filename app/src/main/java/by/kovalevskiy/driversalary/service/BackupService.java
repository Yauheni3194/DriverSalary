package by.kovalevskiy.driversalary.service;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import by.kovalevskiy.driversalary.data.dao.AppDao;
import by.kovalevskiy.driversalary.data.entity.Receipt;
import by.kovalevskiy.driversalary.data.entity.Salary;
import by.kovalevskiy.driversalary.data.entity.Trip;

public class BackupService {

    private final AppDao dao;
    private final SettingsManager settings;

    public BackupService(AppDao dao, SettingsManager settings) {
        this.dao = dao;
        this.settings = settings;
    }

    public String exportToJson() throws Exception {
        JSONObject root = new JSONObject();
        root.put("version", 2);

        JSONArray tripsArray = new JSONArray();
        for (Trip t : dao.getAllTrips()) {
            JSONObject obj = new JSONObject();
            obj.put("id", t.id);
            obj.put("tripNumber", t.tripNumber != null ? t.tripNumber : "");
            obj.put("startDate", t.startDate != null ? t.startDate : "");
            obj.put("endDate", t.endDate != null ? t.endDate : "");
            obj.put("startOdometer", t.startOdometer);
            obj.put("endOdometer", t.endOdometer);
            obj.put("distance", t.distance);
            obj.put("russiaDays", t.russiaDays);
            obj.put("idleDays", t.idleDays);
            obj.put("isCompleted", t.isCompleted);
            obj.put("countriesJson", t.countriesJson != null ? t.countriesJson : "");
            tripsArray.put(obj);
        }
        root.put("trips", tripsArray);

        JSONArray receiptsArray = new JSONArray();
        for (Receipt r : dao.getAllReceipts()) {
            JSONObject obj = new JSONObject();
            obj.put("id", r.id);
            obj.put("tripId", r.tripId);
            obj.put("itemName", r.itemName != null ? r.itemName : "");
            obj.put("date", r.date != null ? r.date : "");
            obj.put("amount", r.amount);
            obj.put("currency", r.currency != null ? r.currency : "BYN");
            obj.put("entryType", r.entryType);
            receiptsArray.put(obj);
        }
        root.put("receipts", receiptsArray);

        JSONArray salariesArray = new JSONArray();
        for (Salary s : dao.getAllSalaries()) {
            JSONObject obj = new JSONObject();
            obj.put("month", s.month);
            obj.put("tripsCount", s.tripsCount);
            obj.put("totalDistance", s.totalDistance);
            obj.put("totalBelarusDays", s.totalBelarusDays);
            obj.put("totalRussiaDays", s.totalRussiaDays);
            obj.put("paidIdleDays", s.paidIdleDays);
            obj.put("distancePayKopecks", s.distancePayKopecks);
            obj.put("belarusPayKopecks", s.belarusPayKopecks);
            obj.put("russiaPayKopecks", s.russiaPayKopecks);
            obj.put("idlePayKopecks", s.idlePayKopecks);
            obj.put("receiptsPayKopecks", s.receiptsPayKopecks);
            obj.put("totalAmount", s.totalAmount);
            obj.put("currency", s.currency != null ? s.currency : "BYN");
            obj.put("detailsText", s.detailsText != null ? s.detailsText : "");
            obj.put("paymentsJson", s.paymentsJson != null ? s.paymentsJson : "[]");
            obj.put("isClosed", s.isClosed);
            obj.put("rulesSnapshotJson", s.rulesSnapshotJson != null ? s.rulesSnapshotJson : "");
            salariesArray.put(obj);
        }
        root.put("salaries", salariesArray);

        if (settings != null) {
            root.put("settings", settings.exportSettingsToJson());
        }

        return root.toString(2);
    }

    public String importFromJson(String jsonText) throws Exception {
        JSONObject root = new JSONObject(jsonText);

        JSONArray tripsArray = root.getJSONArray("trips");
        JSONArray receiptsArray = root.getJSONArray("receipts");
        JSONArray salariesArray = root.getJSONArray("salaries");

        List<Trip> parsedTrips = new ArrayList<>();
        for (int i = 0; i < tripsArray.length(); i++) {
            JSONObject obj = tripsArray.getJSONObject(i);
            Trip t = new Trip();
            t.id = obj.getLong("id");
            t.tripNumber = obj.optString("tripNumber", "");
            t.startDate = obj.optString("startDate", "");
            t.endDate = obj.optString("endDate", "");
            t.startOdometer = obj.optInt("startOdometer", 0);
            t.endOdometer = obj.optInt("endOdometer", 0);
            t.distance = obj.optInt("distance", 0);
            t.russiaDays = obj.optInt("russiaDays", 0);
            t.idleDays = obj.optInt("idleDays", 0);
            t.isCompleted = obj.optBoolean("isCompleted", false);
            t.countriesJson = obj.optString("countriesJson", "");
            parsedTrips.add(t);
        }

        List<Receipt> parsedReceipts = new ArrayList<>();
        for (int i = 0; i < receiptsArray.length(); i++) {
            JSONObject obj = receiptsArray.getJSONObject(i);
            Receipt r = new Receipt();
            r.id = obj.getLong("id");
            r.tripId = obj.getLong("tripId");
            r.itemName = obj.optString("itemName", "");
            r.date = obj.optString("date", "");
            r.amount = obj.optLong("amount", 0);
            r.currency = obj.optString("currency", "BYN");
            r.entryType = obj.optInt("entryType", Receipt.TYPE_RECEIPT);
            parsedReceipts.add(r);
        }

        List<Salary> parsedSalaries = new ArrayList<>();
        for (int i = 0; i < salariesArray.length(); i++) {
            JSONObject obj = salariesArray.getJSONObject(i);
            Salary s = new Salary();
            s.month = obj.getString("month");
            s.tripsCount = obj.optInt("tripsCount", 0);
            s.totalDistance = obj.optInt("totalDistance", 0);
            s.totalBelarusDays = obj.optLong("totalBelarusDays", 0);
            s.totalRussiaDays = obj.optLong("totalRussiaDays", 0);
            s.paidIdleDays = obj.optLong("paidIdleDays", 0);
            s.distancePayKopecks = obj.optLong("distancePayKopecks", 0);
            s.belarusPayKopecks = obj.optLong("belarusPayKopecks", 0);
            s.russiaPayKopecks = obj.optLong("russiaPayKopecks", 0);
            s.idlePayKopecks = obj.optLong("idlePayKopecks", 0);
            s.receiptsPayKopecks = obj.optLong("receiptsPayKopecks", 0);
            s.totalAmount = obj.optLong("totalAmount", 0);
            s.currency = obj.optString("currency", "BYN");
            s.detailsText = obj.optString("detailsText", "");
            s.paymentsJson = obj.optString("paymentsJson", "[]");
            s.isClosed = obj.optBoolean("isClosed", false);
            s.rulesSnapshotJson = obj.optString("rulesSnapshotJson", "");
            parsedSalaries.add(s);
        }

        dao.deleteAllReceipts();
        dao.deleteAllTrips();
        dao.deleteAllSalaries();

        for (Trip t : parsedTrips) dao.insertTripWithId(t);
        for (Receipt r : parsedReceipts) dao.insertReceiptWithId(r);
        for (Salary s : parsedSalaries) dao.saveSalary(s);

        if (settings != null && root.has("settings")) {
            settings.importSettingsFromJson(root.optJSONObject("settings"));
        }

        return "Восстановлено:\n• Рейсов: " + parsedTrips.size() +
                "\n• Чеков: " + parsedReceipts.size() +
                "\n• Ведомостей: " + parsedSalaries.size();
    }

    /**
     * Выборочное удаление данных.
     * @param periodPrefix null = за всё время; "2026" = за 2026 год; "2026-12" = за декабрь 2026
     */
    public String deleteSelective(
            String periodPrefix,
            boolean deleteTrips,
            boolean deleteReceipts,
            boolean deleteSalaries,
            boolean deleteSettings
    ) {
        int removedTrips = 0;
        int removedReceipts = 0;
        int removedSalaries = 0;

        if (periodPrefix == null) {
            // За всё время
            if (deleteTrips) {
                removedTrips = dao.getAllTrips().size();
                removedReceipts = dao.getAllReceipts().size();
                dao.deleteAllReceipts();
                dao.deleteAllTrips();
            } else if (deleteReceipts) {
                removedReceipts = dao.getAllReceipts().size();
                dao.deleteAllReceipts();
            }

            if (deleteSalaries) {
                removedSalaries = dao.getAllSalaries().size();
                dao.deleteAllSalaries();
            }

            if (deleteSettings && settings != null) {
                settings.clearAllUserSettings();
            }
        } else {
            // За конкретный год ("2026") или месяц ("2026-12")
            if (deleteTrips) {
                for (Trip t : dao.getAllTrips()) {
                    String refDate = (t.isCompleted && t.endDate != null && !t.endDate.isEmpty()) ? t.endDate : t.startDate;
                    if (refDate != null && refDate.startsWith(periodPrefix)) {
                        removedReceipts += dao.getReceiptsByTripId(t.id).size();
                        dao.deleteReceiptsByTripId(t.id);
                        dao.deleteTrip(t);
                        removedTrips++;
                    }
                }
            } else if (deleteReceipts) {
                for (Receipt r : dao.getAllReceipts()) {
                    if (r.date != null && r.date.startsWith(periodPrefix)) {
                        dao.deleteReceipt(r);
                        removedReceipts++;
                    }
                }
            }

            if (deleteSalaries) {
                for (Salary s : dao.getAllSalaries()) {
                    if (s.month != null && s.month.startsWith(periodPrefix)) {
                        dao.deleteSalary(s);
                        removedSalaries++;
                    }
                }
            }
        }
        return String.format("Удалено:\n• Рейсов: %d\n• Чеков: %d\n• Ведомостей: %d",
                removedTrips, removedReceipts, removedSalaries);
    }
}
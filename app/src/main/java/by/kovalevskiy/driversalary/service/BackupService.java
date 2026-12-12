package by.kovalevskiy.driversalary.service;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

import by.kovalevskiy.driversalary.data.dao.AppDao;
import by.kovalevskiy.driversalary.data.entity.Receipt;
import by.kovalevskiy.driversalary.data.entity.Salary;
import by.kovalevskiy.driversalary.data.entity.Trip;

public class BackupService {

    private final AppDao dao;

    public BackupService(AppDao dao) {
        this.dao = dao;
    }

    // Собирает всю базу данных (рейсы, чеки, зарплаты) в единый JSON-текст
    public String exportToJson() throws Exception {
        JSONObject root = new JSONObject();
        root.put("version", 1);

        // 1. Рейсы
        JSONArray tripsArray = new JSONArray();
        List<Trip> trips = dao.getAllTrips();
        for (Trip t : trips) {
            JSONObject obj = new JSONObject();
            obj.put("id", t.id);
            obj.put("startDate", t.startDate != null ? t.startDate : "");
            obj.put("endDate", t.endDate != null ? t.endDate : "");
            obj.put("startOdometer", t.startOdometer);
            obj.put("endOdometer", t.endOdometer);
            obj.put("distance", t.distance);
            obj.put("russiaDays", t.russiaDays);
            obj.put("idleDays", t.idleDays);
            obj.put("isCompleted", t.isCompleted);
            tripsArray.put(obj);
        }
        root.put("trips", tripsArray);

        // 2. Чеки
        JSONArray receiptsArray = new JSONArray();
        List<Receipt> receipts = dao.getAllReceipts();
        for (Receipt r : receipts) {
            JSONObject obj = new JSONObject();
            obj.put("id", r.id);
            obj.put("tripId", r.tripId);
            obj.put("itemName", r.itemName != null ? r.itemName : "");
            obj.put("date", r.date != null ? r.date : "");
            obj.put("amount", r.amount);
            receiptsArray.put(obj);
        }
        root.put("receipts", receiptsArray);

        // 3. Зарплаты
        JSONArray salariesArray = new JSONArray();
        List<Salary> salaries = dao.getAllSalaries();
        for (Salary s : salaries) {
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
            salariesArray.put(obj);
        }
        root.put("salaries", salariesArray);

        return root.toString(2);
    }

    // Восстанавливает все данные из JSON-файла (возвращает статистику восстановленных записей)
    public String importFromJson(String jsonText) throws Exception {
        JSONObject root = new JSONObject(jsonText);

        JSONArray tripsArray = root.getJSONArray("trips");
        JSONArray receiptsArray = root.getJSONArray("receipts");
        JSONArray salariesArray = root.getJSONArray("salaries");

        // Очищаем текущие таблицы перед восстановлением (сначала чеки, потом рейсы)
        dao.deleteAllReceipts();
        dao.deleteAllTrips();
        dao.deleteAllSalaries();

        for (int i = 0; i < tripsArray.length(); i++) {
            JSONObject obj = tripsArray.getJSONObject(i);
            Trip t = new Trip();
            t.id = obj.getLong("id");
            t.startDate = obj.optString("startDate", "");
            t.endDate = obj.optString("endDate", "");
            t.startOdometer = obj.optInt("startOdometer", 0);
            t.endOdometer = obj.optInt("endOdometer", 0);
            t.distance = obj.optInt("distance", 0);
            t.russiaDays = obj.optInt("russiaDays", 0);
            t.idleDays = obj.optInt("idleDays", 0);
            t.isCompleted = obj.optBoolean("isCompleted", false);
            dao.insertTripWithId(t);
        }

        for (int i = 0; i < receiptsArray.length(); i++) {
            JSONObject obj = receiptsArray.getJSONObject(i);
            Receipt r = new Receipt();
            r.id = obj.getLong("id");
            r.tripId = obj.getLong("tripId");
            r.itemName = obj.optString("itemName", "");
            r.date = obj.optString("date", "");
            r.amount = obj.optLong("amount", 0);
            dao.insertReceiptWithId(r);
        }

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
            dao.saveSalary(s);
        }

        return "Восстановлено:\n• Рейсов: " + tripsArray.length() +
                "\n• Чеков: " + receiptsArray.length() +
                "\n• Ведомостей: " + salariesArray.length();
    }
}

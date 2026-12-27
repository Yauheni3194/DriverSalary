package by.kovalevskiy.driversalary.data.entity;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "trips")
public class Trip {
    @PrimaryKey(autoGenerate = true)
    public long id;

    public String tripNumber;     // Необязательный номер путевого листа / рейса
    public String startDate;      // Дата начала ("2026-12-12")
    public String endDate;        // Дата окончания (null или "" пока в пути)
    public int startOdometer;     // Одометр на начало
    public int endOdometer;       // Одометр на конец (0 пока в пути)
    public int distance;          // Пройденный километраж
    public int russiaDays;        // Оставлено для обратной совместимости со старыми записями
    public int idleDays;          // Количество дней простоя
    public boolean isCompleted;   // true = Завершён, false = В пути

    // JSON-массив этапов маршрута: [{"role":"start","country":"Беларусь","days":2,"currency":"BYN"}, ...]
    public String countriesJson;
    public long advanceAmount;      // Оставлено для совместимости схемы БД
    public String advanceCurrency;  // Оставлено для совместимости схемы БД

    public String getDisplayNumber() {
        if (tripNumber != null && !tripNumber.trim().isEmpty()) {
            return tripNumber.trim();
        }
        return String.valueOf(id);
    }
}
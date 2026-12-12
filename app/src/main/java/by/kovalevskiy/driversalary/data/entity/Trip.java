package by.kovalevskiy.driversalary.data.entity;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "trips")
public class Trip {
    @PrimaryKey(autoGenerate = true)
    public long id;

    public String startDate;      // Дата начала ("2026-12-12")
    public String endDate;        // Дата окончания (null или "" пока в пути)
    public int startOdometer;     // Одометр на начало
    public int endOdometer;       // Одометр на конец (0 пока в пути)
    public int distance;          // Пройденный километраж
    public int russiaDays;        // Количество дней в России (РФ)
    public int idleDays;          // Количество дней простоя
    public boolean isCompleted;   // true = Завершён, false = В пути
}

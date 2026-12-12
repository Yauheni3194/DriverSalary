package by.kovalevskiy.driversalary.data.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "salaries")
public class Salary {
    @PrimaryKey
    @NonNull
    public String month = "";          // Формат "2026-12"

    public int tripsCount;             // Количество завершённых рейсов
    public int totalDistance;          // Общий пробег (км)
    public long totalBelarusDays;      // Дней в РБ
    public long totalRussiaDays;       // Дней в РФ
    public long paidIdleDays;          // Оплачиваемых дней простоя (с 3-го дня)

    public long distancePayKopecks;    // Сумма за пробег
    public long belarusPayKopecks;     // Сумма суточных РБ
    public long russiaPayKopecks;      // Сумма суточных РФ
    public long idlePayKopecks;        // Сумма за простой
    public long receiptsPayKopecks;    // Компенсация по чекам
    public long totalAmount;           // Итого к выплате (в копейках)
}
